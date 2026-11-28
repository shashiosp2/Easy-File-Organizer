package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.OrganizedFileItem
import com.example.model.StoragePermissionState
import com.example.viewmodel.OrganizerUiEvent
import com.example.viewmodel.OrganizerViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrganizerScreen(
    viewModel: OrganizerViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var renameTarget by remember { mutableStateOf<OrganizedFileItem?>(null) }
    var deleteTarget by remember { mutableStateOf<OrganizedFileItem?>(null) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshPermissionAndScan()
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is OrganizerUiEvent.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val result = snackbarHostState.showSnackbar(
                        message = event.message,
                        actionLabel = if (event.canUndo) "Undo" else null,
                        duration = SnackbarDuration.Short
                    )
                    if (result == SnackbarResult.ActionPerformed && event.canUndo) {
                        viewModel.undoLastMove()
                    }
                }
            }
        }
    }

    if (uiState.permissionState != StoragePermissionState.Granted) {
        PermissionGateScreen(
            onRecheckPermission = viewModel::refreshPermissionAndScan,
            modifier = modifier
        )
        return
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.statusBars,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "${uiState.totalInboxCount} files in Inbox",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (uiState.organizedThisSession > 0) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            Text(
                                text = "${uiState.organizedThisSession} sorted",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = viewModel::rescanStorage,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("rescan_storage_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.rescan_storage)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isWideScreen = maxWidth >= 720.dp
            val hasActiveFile = uiState.currentCategoryFiles.isNotEmpty()

            if (isWideScreen) {
                // Expanded / Tablet Adaptive Layout
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .width(340.dp)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (uiState.isScanning) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        Text(
                            text = stringResource(R.string.inbox_header),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        InboxCategoriesCarousel(
                            stats = uiState.categoryStats,
                            selectedCategory = uiState.selectedCategory,
                            onSelectCategory = viewModel::selectCategory
                        )
                        OutboxActionPanel(
                            outboxFolders = uiState.outboxFolders,
                            hasActiveFile = hasActiveFile,
                            applyNavigationBarInsets = false,
                            onMoveToFolder = viewModel::moveCurrentFileToOutbox,
                            onInspectFolder = viewModel::openOutboxInspector,
                            onAddNewFolderClick = { showCreateFolderDialog = true }
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        MediaTriagePager(
                            category = uiState.selectedCategory,
                            files = uiState.currentCategoryFiles,
                            activeFileIndex = uiState.activeFileIndex,
                            totalInboxCount = uiState.totalInboxCount,
                            isScanning = uiState.isScanning,
                            onPageChanged = viewModel::setActiveFileIndex,
                            onRenameClick = { renameTarget = it },
                            onDeleteClick = { deleteTarget = it },
                            onRescanClick = viewModel::rescanStorage,
                            onGenerateSampleFilesClick = viewModel::generateSampleFilesOnDisk,
                            loadTextPreview = viewModel::loadTextPreview
                        )
                    }
                }
            } else {
                // Standard Handheld Portrait 3-Zone Layout: Top Carousel -> Center Pager -> Bottom Outbox
                Column(
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (uiState.isScanning) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                    }

                    // Top UI: Inbox Categories Carousel
                    InboxCategoriesCarousel(
                        stats = uiState.categoryStats,
                        selectedCategory = uiState.selectedCategory,
                        onSelectCategory = viewModel::selectCategory,
                        modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
                    )

                    // Center UI: Swipeable Media Triage Card
                    MediaTriagePager(
                        category = uiState.selectedCategory,
                        files = uiState.currentCategoryFiles,
                        activeFileIndex = uiState.activeFileIndex,
                        totalInboxCount = uiState.totalInboxCount,
                        isScanning = uiState.isScanning,
                        onPageChanged = viewModel::setActiveFileIndex,
                        onRenameClick = { renameTarget = it },
                        onDeleteClick = { deleteTarget = it },
                        onRescanClick = viewModel::rescanStorage,
                        onGenerateSampleFilesClick = viewModel::generateSampleFilesOnDisk,
                        loadTextPreview = viewModel::loadTextPreview,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    // Bottom UI: Outbox Folder Action Buttons
                    OutboxActionPanel(
                        outboxFolders = uiState.outboxFolders,
                        hasActiveFile = hasActiveFile,
                        applyNavigationBarInsets = true,
                        onMoveToFolder = viewModel::moveCurrentFileToOutbox,
                        onInspectFolder = viewModel::openOutboxInspector,
                        onAddNewFolderClick = { showCreateFolderDialog = true }
                    )
                }
            }
        }
    }

    renameTarget?.let { target ->
        RenameFileDialog(
            item = target,
            onDismiss = { renameTarget = null },
            onConfirmRename = { newName ->
                viewModel.renameActiveFile(target, newName)
                renameTarget = null
            }
        )
    }

    deleteTarget?.let { target ->
        DeleteConfirmDialog(
            item = target,
            onDismiss = { deleteTarget = null },
            onConfirmDelete = {
                viewModel.deleteActiveFile(target)
                deleteTarget = null
            }
        )
    }

    if (showCreateFolderDialog) {
        CreateOutboxFolderDialog(
            onDismiss = { showCreateFolderDialog = false },
            onCreateFolder = { name ->
                viewModel.addOutboxFolder(name)
                showCreateFolderDialog = false
            }
        )
    }

    uiState.inspectedOutboxFolder?.let { inspectedFolder ->
        OutboxInspectorBottomSheet(
            folder = inspectedFolder,
            files = uiState.inspectedOutboxFiles,
            onDismiss = viewModel::closeOutboxInspector,
            onRestoreToInbox = viewModel::restoreOutboxFileToDownload
        )
    }
}
