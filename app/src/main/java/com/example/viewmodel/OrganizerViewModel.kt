package com.example.viewmodel

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ExternalConfigStore
import com.example.data.FileOrganizerRepository
import com.example.model.AppConfig
import com.example.model.FolderConfig
import com.example.model.FolderRole
import com.example.model.InboxFolderItem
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

sealed interface OrganizerUiEvent {
    data class ShowMessage(val message: String, val canUndo: Boolean = false) : OrganizerUiEvent
}

class OrganizerViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = FileOrganizerRepository(context = application.applicationContext)
    private val configStore = ExternalConfigStore()

    private val _uiState = MutableStateFlow(
        OrganizerUiState(configFilePath = configStore.getConfigFile().absolutePath)
    )
    val uiState: StateFlow<OrganizerUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<OrganizerUiEvent>()
    val events: SharedFlow<OrganizerUiEvent> = _events.asSharedFlow()

    private var currentConfig: AppConfig = AppConfig()
    private var hasAutoSelectedInitialInbox = false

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
                permissionState = if (granted) StoragePermissionState.Granted else StoragePermissionState.Denied,
                configFilePath = configStore.getConfigFile().absolutePath
            )
        }
        if (granted) {
            loadConfigAndRescan()
        }
    }

    fun loadConfigAndRescan() {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true) }
            currentConfig = configStore.loadConfig()
            performScanWithCurrentConfig()
        }
    }

    fun rescanStorage() {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true) }
            currentConfig = configStore.loadConfig()
            performScanWithCurrentConfig()
        }
    }

    private suspend fun performScanWithCurrentConfig() {
        val (inboxItems, filesMap) = repository.scanConfiguredInboxFolders(currentConfig)
        val outboxFolders = repository.loadOutboxFolders(currentConfig)

        _uiState.update { current ->
            val currentSelectionValid = inboxItems.any { it.config.relativePath == current.selectedInboxPath }
            val chosenInboxPath = when {
                !hasAutoSelectedInitialInbox -> {
                    hasAutoSelectedInitialInbox = true
                    inboxItems.firstOrNull { it.fileCount > 0 }?.config?.relativePath
                        ?: inboxItems.firstOrNull()?.config?.relativePath.orEmpty()
                }
                currentSelectionValid -> current.selectedInboxPath
                else -> inboxItems.firstOrNull()?.config?.relativePath.orEmpty()
            }

            val currentFiles = filesMap[chosenInboxPath].orEmpty()
            val clampedIndex = if (currentFiles.isEmpty()) 0 else current.activeFileIndex.coerceIn(0, currentFiles.lastIndex)

            current.copy(
                isDarkMode = currentConfig.darkMode,
                isScanning = false,
                configFilePath = configStore.getConfigFile().absolutePath,
                allConfiguredFolders = currentConfig.folders,
                inboxFolders = inboxItems,
                selectedInboxPath = chosenInboxPath,
                filesByInboxPath = filesMap,
                activeFileIndex = clampedIndex,
                outboxFolders = outboxFolders
            )
        }
    }

    fun toggleDarkMode() {
        viewModelScope.launch {
            val updatedConfig = currentConfig.copy(darkMode = !currentConfig.darkMode)
            currentConfig = updatedConfig
            _uiState.update { it.copy(isDarkMode = updatedConfig.darkMode) }
            configStore.saveConfig(updatedConfig).onFailure { error ->
                _events.emit(
                    OrganizerUiEvent.ShowMessage(
                        error.message ?: "Could not save theme setting to .easyfileorganizer"
                    )
                )
            }
        }
    }

    fun selectInboxFolder(relativePath: String) {
        hasAutoSelectedInitialInbox = true
        _uiState.update { state ->
            state.copy(
                selectedInboxPath = relativePath,
                activeFileIndex = 0
            )
        }
    }

    fun setActiveFileIndex(index: Int) {
        _uiState.update { state ->
            val maxIndex = (state.currentFolderFiles.size - 1).coerceAtLeast(0)
            state.copy(activeFileIndex = index.coerceIn(0, maxIndex))
        }
    }

    fun moveCurrentFileToOutbox(folder: OutboxFolder) {
        val state = _uiState.value
        val activeInboxPath = state.selectedInboxFolder?.config?.relativePath ?: return
        val files = state.currentFolderFiles
        val activeFile = files.getOrNull(state.activeFileIndex) ?: return

        viewModelScope.launch {
            val result = repository.moveFileToOutbox(activeFile.file, folder.directory)
            result.onSuccess { movedFile ->
                val updatedMap = state.filesByInboxPath.toMutableMap()
                val updatedList = files.toMutableList().apply {
                    removeAt(state.activeFileIndex)
                }
                updatedMap[activeInboxPath] = updatedList

                val updatedInboxFolders = updateInboxCounts(state.inboxFolders, updatedMap)
                val updatedOutbox = repository.loadOutboxFolders(currentConfig)
                val nextIndex = if (updatedList.isEmpty()) 0 else state.activeFileIndex.coerceIn(0, updatedList.lastIndex)

                _uiState.update { current ->
                    current.copy(
                        inboxFolders = updatedInboxFolders,
                        filesByInboxPath = updatedMap,
                        activeFileIndex = nextIndex,
                        outboxFolders = updatedOutbox,
                        organizedThisSession = current.organizedThisSession + 1,
                        lastUndoMove = UndoableMove(
                            originalPath = activeFile.path,
                            movedFile = movedFile,
                            folderName = folder.name,
                            inboxPath = activeInboxPath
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
                    OrganizerUiEvent.ShowMessage(error.message ?: "Failed to move file")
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
                        selectedInboxPath = undoMove.inboxPath,
                        organizedThisSession = (it.organizedThisSession - 1).coerceAtLeast(0)
                    )
                }
                performScanWithCurrentConfig()
                val restoredIdx = _uiState.value.filesByInboxPath[undoMove.inboxPath]
                    ?.indexOfFirst { it.path == restoredFile.absolutePath }
                    ?.takeIf { it >= 0 } ?: 0
                _uiState.update { it.copy(activeFileIndex = restoredIdx) }
                _events.emit(OrganizerUiEvent.ShowMessage("Restored \"${restoredFile.name}\""))
            }.onFailure { error ->
                _events.emit(OrganizerUiEvent.ShowMessage(error.message ?: "Could not undo move"))
            }
        }
    }

    fun renameActiveFile(item: OrganizedFileItem, newBaseName: String) {
        val activeInboxPath = _uiState.value.selectedInboxFolder?.config?.relativePath ?: return
        viewModelScope.launch {
            val result = repository.renameFile(item.file, newBaseName)
            result.onSuccess { renamedFile ->
                val state = _uiState.value
                val updatedMap = state.filesByInboxPath.toMutableMap()
                val currentList = updatedMap[activeInboxPath].orEmpty().toMutableList()
                val idx = currentList.indexOfFirst { it.path == item.path }
                if (idx >= 0) {
                    currentList[idx] = item.copy(
                        file = renamedFile,
                        name = renamedFile.name,
                        extension = renamedFile.extension.uppercase(),
                        lastModified = renamedFile.lastModified()
                    )
                    updatedMap[activeInboxPath] = currentList
                    _uiState.update { it.copy(filesByInboxPath = updatedMap) }
                }
                _events.emit(OrganizerUiEvent.ShowMessage("Renamed to \"${renamedFile.name}\""))
            }.onFailure { error ->
                _events.emit(OrganizerUiEvent.ShowMessage(error.message ?: "Could not rename file"))
            }
        }
    }

    fun deleteActiveFile(item: OrganizedFileItem) {
        val activeInboxPath = _uiState.value.selectedInboxFolder?.config?.relativePath ?: return
        viewModelScope.launch {
            val result = repository.deleteFile(item.file)
            result.onSuccess {
                val state = _uiState.value
                val updatedMap = state.filesByInboxPath.toMutableMap()
                val currentList = updatedMap[activeInboxPath].orEmpty().toMutableList()
                val idx = currentList.indexOfFirst { it.path == item.path }
                if (idx >= 0) {
                    currentList.removeAt(idx)
                }
                updatedMap[activeInboxPath] = currentList
                val updatedInboxFolders = updateInboxCounts(state.inboxFolders, updatedMap)
                val nextIndex = if (currentList.isEmpty()) 0 else state.activeFileIndex.coerceIn(0, currentList.lastIndex)

                _uiState.update {
                    it.copy(
                        inboxFolders = updatedInboxFolders,
                        filesByInboxPath = updatedMap,
                        activeFileIndex = nextIndex
                    )
                }
                _events.emit(OrganizerUiEvent.ShowMessage("Deleted \"${item.name}\""))
            }.onFailure { error ->
                _events.emit(OrganizerUiEvent.ShowMessage(error.message ?: "Could not delete file"))
            }
        }
    }

    // --- Folder Configuration & Settings Actions ---

    fun addFolder(displayName: String, inputPath: String, role: FolderRole) {
        viewModelScope.launch {
            val newFolder = configStore.normalizeFolderConfig(displayName, inputPath, role)
            if (currentConfig.folders.any { it.relativePath.equals(newFolder.relativePath, ignoreCase = true) }) {
                _events.emit(OrganizerUiEvent.ShowMessage("Folder \"${newFolder.relativePath}\" is already configured"))
                return@launch
            }

            repository.ensureDirectoryExists(newFolder).onFailure { error ->
                _events.emit(OrganizerUiEvent.ShowMessage(error.message ?: "Could not create folder"))
                return@launch
            }

            val updatedFolders = currentConfig.folders + newFolder
            saveFoldersAndRescan(updatedFolders)
            _events.emit(
                OrganizerUiEvent.ShowMessage("Added \"${newFolder.name}\" (${newFolder.relativePath})")
            )
        }
    }

    fun updateFolder(oldRelativePath: String, newDisplayName: String, newInputPath: String) {
        viewModelScope.launch {
            val existing = currentConfig.folders.firstOrNull { it.relativePath == oldRelativePath } ?: return@launch
            val normalized = configStore.normalizeFolderConfig(
                displayName = newDisplayName,
                inputPath = newInputPath.ifBlank { oldRelativePath },
                defaultRole = existing.role
            )

            val duplicate = currentConfig.folders.any {
                it.relativePath != oldRelativePath &&
                    it.relativePath.equals(normalized.relativePath, ignoreCase = true)
            }
            if (duplicate) {
                _events.emit(OrganizerUiEvent.ShowMessage("Folder \"${normalized.relativePath}\" is already configured"))
                return@launch
            }

            if (normalized.relativePath != oldRelativePath) {
                repository.ensureDirectoryExists(normalized).onFailure { error ->
                    _events.emit(OrganizerUiEvent.ShowMessage(error.message ?: "Could not access folder"))
                    return@launch
                }
            }

            val updatedFolders = currentConfig.folders.map { folder ->
                if (folder.relativePath == oldRelativePath) {
                    normalized.copy(role = existing.role)
                } else {
                    folder
                }
            }
            saveFoldersAndRescan(updatedFolders)
            _events.emit(OrganizerUiEvent.ShowMessage("Updated \"${normalized.name}\""))
        }
    }

    fun moveFolderUp(index: Int) {
        val list = currentConfig.folders.toMutableList()
        if (index <= 0 || index > list.lastIndex) return
        val item = list.removeAt(index)
        list.add(index - 1, item)
        viewModelScope.launch {
            saveFoldersAndRescan(list)
        }
    }

    fun moveFolderDown(index: Int) {
        val list = currentConfig.folders.toMutableList()
        if (index < 0 || index >= list.lastIndex) return
        val item = list.removeAt(index)
        list.add(index + 1, item)
        viewModelScope.launch {
            saveFoldersAndRescan(list)
        }
    }

    fun setFolderRole(relativePath: String, role: FolderRole) {
        val updatedFolders = currentConfig.folders.map { folder ->
            if (folder.relativePath == relativePath) folder.copy(role = role) else folder
        }
        viewModelScope.launch {
            saveFoldersAndRescan(updatedFolders)
        }
    }

    fun removeFolder(relativePath: String) {
        val updatedFolders = currentConfig.folders.filterNot { it.relativePath == relativePath }
        viewModelScope.launch {
            saveFoldersAndRescan(updatedFolders)
            _events.emit(OrganizerUiEvent.ShowMessage("Removed folder from organizer list"))
        }
    }

    fun resetDefaultFolders() {
        viewModelScope.launch {
            saveFoldersAndRescan(AppConfig.defaultFolders())
            _events.emit(OrganizerUiEvent.ShowMessage("Restored default Inbox and Outbox folders"))
        }
    }

    private suspend fun saveFoldersAndRescan(updatedFolders: List<FolderConfig>) {
        val updatedConfig = currentConfig.copy(folders = updatedFolders)
        currentConfig = updatedConfig
        configStore.saveConfig(updatedConfig).onFailure { error ->
            _events.emit(OrganizerUiEvent.ShowMessage(error.message ?: "Failed to save .easyfileorganizer"))
        }
        performScanWithCurrentConfig()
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
            val downloadDir = repository.resolveFolderFile("Download")
            val result = repository.moveFileToOutbox(file, downloadDir)
            result.onSuccess {
                val updatedEntries = repository.listOutboxFiles(currentFolder.directory)
                _uiState.update { it.copy(inspectedOutboxFiles = updatedEntries) }
                performScanWithCurrentConfig()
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
                hasAutoSelectedInitialInbox = false
                performScanWithCurrentConfig()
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

    private fun updateInboxCounts(
        existing: List<InboxFolderItem>,
        filesMap: Map<String, List<OrganizedFileItem>>
    ): List<InboxFolderItem> {
        return existing.map { item ->
            val files = filesMap[item.config.relativePath].orEmpty()
            item.copy(
                fileCount = files.size,
                totalBytes = files.sumOf { it.sizeBytes }
            )
        }
    }
}
