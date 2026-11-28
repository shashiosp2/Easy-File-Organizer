package com.example.viewmodel

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FileOrganizerPreferences
import com.example.data.FileOrganizerRepository
import com.example.model.CategoryStats
import com.example.model.InboxCategory
import com.example.model.OrganizedFileItem
import com.example.model.OrganizerUiState
import com.example.model.OutboxFolder
import com.example.model.StoragePermissionState
import com.example.model.TextPreviewContent
import com.example.model.UndoableMove
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

sealed interface OrganizerUiEvent {
    data class ShowMessage(val message: String, val canUndo: Boolean = false) : OrganizerUiEvent
}

class OrganizerViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = FileOrganizerRepository(context = application.applicationContext)
    private val preferences = FileOrganizerPreferences(context = application.applicationContext)

    private val _uiState = MutableStateFlow(
        OrganizerUiState(outboxRootPath = repository.getOutboxRoot().absolutePath)
    )
    val uiState: StateFlow<OrganizerUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<OrganizerUiEvent>()
    val events: SharedFlow<OrganizerUiEvent> = _events.asSharedFlow()

    private var hasAutoSelectedInitialCategory = false

    init {
        refreshPermissionAndScan()
    }

    fun hasAllFilesAccess(): Boolean {
        val ctx = getApplication<Application>()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            val readGranted = ContextCompat.checkSelfPermission(
                ctx,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            val writeGranted = ContextCompat.checkSelfPermission(
                ctx,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            readGranted && writeGranted
        }
    }

    fun refreshPermissionAndScan() {
        val granted = hasAllFilesAccess()
        _uiState.update {
            it.copy(
                permissionState = if (granted) StoragePermissionState.Granted else StoragePermissionState.Denied
            )
        }
        if (granted) {
            rescanStorage()
        }
    }

    fun rescanStorage() {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true, statusError = null) }
            val customFolders = preferences.customOutboxFolders.first()
            val scanned = repository.scanInboxFiles()
            val outboxFolders = repository.loadOutboxFolders(customFolders)
            val stats = InboxCategory.entries.map { category ->
                val list = scanned[category].orEmpty()
                CategoryStats(
                    category = category,
                    count = list.size,
                    totalBytes = list.sumOf { it.sizeBytes }
                )
            }

            _uiState.update { current ->
                val chosenCategory = if (!hasAutoSelectedInitialCategory) {
                    hasAutoSelectedInitialCategory = true
                    InboxCategory.entries.firstOrNull { scanned[it].orEmpty().isNotEmpty() }
                        ?: current.selectedCategory
                } else {
                    current.selectedCategory
                }
                val newFiles = scanned[chosenCategory].orEmpty()
                val clampedIndex = if (newFiles.isEmpty()) 0 else current.activeFileIndex.coerceIn(0, newFiles.lastIndex)
                current.copy(
                    isScanning = false,
                    selectedCategory = chosenCategory,
                    filesByCategory = scanned,
                    categoryStats = stats,
                    activeFileIndex = clampedIndex,
                    outboxFolders = outboxFolders,
                    outboxRootPath = repository.getOutboxRoot().absolutePath
                )
            }
        }
    }

    fun selectCategory(category: InboxCategory) {
        hasAutoSelectedInitialCategory = true
        _uiState.update { state ->
            state.copy(
                selectedCategory = category,
                activeFileIndex = 0
            )
        }
    }

    fun setActiveFileIndex(index: Int) {
        _uiState.update { state ->
            val maxIndex = (state.currentCategoryFiles.size - 1).coerceAtLeast(0)
            state.copy(activeFileIndex = index.coerceIn(0, maxIndex))
        }
    }

    fun moveCurrentFileToOutbox(folder: OutboxFolder) {
        val state = _uiState.value
        val files = state.currentCategoryFiles
        val activeFile = files.getOrNull(state.activeFileIndex) ?: return

        viewModelScope.launch {
            val result = repository.moveFileToOutbox(activeFile.file, folder.directory)
            result.onSuccess { movedFile ->
                val updatedMap = state.filesByCategory.toMutableMap()
                val updatedList = files.toMutableList().apply {
                    removeAt(state.activeFileIndex)
                }
                updatedMap[state.selectedCategory] = updatedList

                val customFolders = preferences.customOutboxFolders.first()
                val updatedOutbox = repository.loadOutboxFolders(customFolders)
                val updatedStats = buildStats(updatedMap)
                val nextIndex = if (updatedList.isEmpty()) 0 else state.activeFileIndex.coerceIn(0, updatedList.lastIndex)

                _uiState.update { current ->
                    current.copy(
                        filesByCategory = updatedMap,
                        categoryStats = updatedStats,
                        activeFileIndex = nextIndex,
                        outboxFolders = updatedOutbox,
                        organizedThisSession = current.organizedThisSession + 1,
                        lastUndoMove = UndoableMove(
                            originalPath = activeFile.path,
                            movedFile = movedFile,
                            folderName = folder.name,
                            category = activeFile.category
                        )
                    )
                }

                _events.emit(
                    OrganizerUiEvent.ShowMessage(
                        message = "Moved \"${activeFile.name}\" to ${folder.name}",
                        canUndo = true
                    )
                )
            }.onFailure { error ->
                _events.emit(
                    OrganizerUiEvent.ShowMessage(
                        message = error.message ?: "Failed to move file"
                    )
                )
            }
        }
    }

    fun undoLastMove() {
        val undoMove = _uiState.value.lastUndoMove ?: return
        viewModelScope.launch {
            val result = repository.moveFileBack(undoMove.movedFile, undoMove.originalPath)
            result.onSuccess { restoredFile ->
                _uiState.update {
                    it.copy(
                        lastUndoMove = null,
                        selectedCategory = undoMove.category,
                        organizedThisSession = (it.organizedThisSession - 1).coerceAtLeast(0)
                    )
                }
                rescanStorage()
                // Focus restored file
                val restoredIdx = _uiState.value.filesByCategory[undoMove.category]
                    ?.indexOfFirst { it.path == restoredFile.absolutePath }
                    ?.takeIf { it >= 0 } ?: 0
                _uiState.update { it.copy(activeFileIndex = restoredIdx) }
                _events.emit(OrganizerUiEvent.ShowMessage("Restored \"${restoredFile.name}\" to Inbox"))
            }.onFailure { error ->
                _events.emit(OrganizerUiEvent.ShowMessage(error.message ?: "Could not undo move"))
            }
        }
    }

    fun renameActiveFile(item: OrganizedFileItem, newBaseName: String) {
        viewModelScope.launch {
            val result = repository.renameFile(item.file, newBaseName)
            result.onSuccess { renamedFile ->
                val state = _uiState.value
                val updatedMap = state.filesByCategory.toMutableMap()
                val currentList = updatedMap[item.category].orEmpty().toMutableList()
                val idx = currentList.indexOfFirst { it.path == item.path }
                if (idx >= 0) {
                    currentList[idx] = item.copy(
                        file = renamedFile,
                        name = renamedFile.name,
                        extension = renamedFile.extension.uppercase(),
                        lastModified = renamedFile.lastModified()
                    )
                    updatedMap[item.category] = currentList
                    _uiState.update { it.copy(filesByCategory = updatedMap) }
                }
                _events.emit(OrganizerUiEvent.ShowMessage("Renamed to \"${renamedFile.name}\""))
            }.onFailure { error ->
                _events.emit(OrganizerUiEvent.ShowMessage(error.message ?: "Could not rename file"))
            }
        }
    }

    fun deleteActiveFile(item: OrganizedFileItem) {
        viewModelScope.launch {
            val result = repository.deleteFile(item.file)
            result.onSuccess {
                val state = _uiState.value
                val updatedMap = state.filesByCategory.toMutableMap()
                val currentList = updatedMap[item.category].orEmpty().toMutableList()
                val idx = currentList.indexOfFirst { it.path == item.path }
                if (idx >= 0) {
                    currentList.removeAt(idx)
                }
                updatedMap[item.category] = currentList
                val nextIndex = if (currentList.isEmpty()) 0 else state.activeFileIndex.coerceIn(0, currentList.lastIndex)
                _uiState.update {
                    it.copy(
                        filesByCategory = updatedMap,
                        categoryStats = buildStats(updatedMap),
                        activeFileIndex = nextIndex
                    )
                }
                _events.emit(OrganizerUiEvent.ShowMessage("Deleted \"${item.name}\""))
            }.onFailure { error ->
                _events.emit(OrganizerUiEvent.ShowMessage(error.message ?: "Could not delete file"))
            }
        }
    }

    fun addOutboxFolder(folderName: String) {
        viewModelScope.launch {
            val created = repository.ensureOutboxFolderExists(folderName)
            created.onSuccess { dir ->
                preferences.addCustomOutboxFolder(dir.name)
                val customFolders = preferences.customOutboxFolders.first()
                val updatedOutbox = repository.loadOutboxFolders(customFolders)
                _uiState.update { it.copy(outboxFolders = updatedOutbox) }
                _events.emit(OrganizerUiEvent.ShowMessage("Created Outbox folder \"${dir.name}\""))
            }.onFailure { error ->
                _events.emit(OrganizerUiEvent.ShowMessage(error.message ?: "Invalid folder name"))
            }
        }
    }

    fun openOutboxInspector(folder: OutboxFolder) {
        viewModelScope.launch {
            val files = repository.listOutboxFiles(folder.directory)
            _uiState.update {
                it.copy(
                    inspectedOutboxFolder = folder,
                    inspectedOutboxFiles = files
                )
            }
        }
    }

    fun closeOutboxInspector() {
        _uiState.update {
            it.copy(
                inspectedOutboxFolder = null,
                inspectedOutboxFiles = emptyList()
            )
        }
    }

    fun restoreOutboxFileToDownload(file: File) {
        val currentFolder = _uiState.value.inspectedOutboxFolder ?: return
        viewModelScope.launch {
            val downloadDir = File(repository.getStorageRoot(), "Download")
            val result = repository.moveFileToOutbox(file, downloadDir)
            result.onSuccess {
                val updatedEntries = repository.listOutboxFiles(currentFolder.directory)
                _uiState.update { it.copy(inspectedOutboxFiles = updatedEntries) }
                rescanStorage()
                _events.emit(OrganizerUiEvent.ShowMessage("Returned \"${file.name}\" to Download"))
            }.onFailure { error ->
                _events.emit(OrganizerUiEvent.ShowMessage(error.message ?: "Failed to restore file"))
            }
        }
    }

    fun generateSampleFilesOnDisk() {
        viewModelScope.launch {
            val result = repository.generateSampleFilesOnDisk()
            result.onSuccess { count ->
                rescanStorage()
                val msg = if (count > 0) {
                    "Created $count sample files in device storage"
                } else {
                    "Sample files already exist on storage"
                }
                _events.emit(OrganizerUiEvent.ShowMessage(msg))
            }.onFailure { error ->
                _events.emit(OrganizerUiEvent.ShowMessage(error.message ?: "Failed to create sample files"))
            }
        }
    }

    suspend fun loadTextPreview(file: File): TextPreviewContent {
        return repository.readTextPreview(file)
    }

    private fun buildStats(map: Map<InboxCategory, List<OrganizedFileItem>>): List<CategoryStats> {
        return InboxCategory.entries.map { category ->
            val list = map[category].orEmpty()
            CategoryStats(
                category = category,
                count = list.size,
                totalBytes = list.sumOf { it.sizeBytes }
            )
        }
    }
}
