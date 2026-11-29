package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.FolderConfig
import com.example.model.FolderRole
import com.example.model.OrganizedFileItem
import com.example.model.StoragePermissionState
import com.example.viewmodel.OrganizerViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrganizerScreen(
    viewModel: OrganizerViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var showSettings by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<OrganizedFileItem?>(null) }
    var deleteTarget by remember { mutableStateOf<OrganizedFileItem?>(null) }
    var addFolderDialogConfig by remember { mutableStateOf<Pair<FolderRole, Boolean>?>(null) }
    var editFolderTarget by remember { mutableStateOf<FolderConfig?>(null) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshPermissionAndScan()
    }

    if (uiState.permissionState != StoragePermissionState.Granted) {
        PermissionGateScreen(
            onRecheckPermission = viewModel::refreshPermissionAndScan,
            modifier = modifier
        )
        return
    }

    if (showSettings) {
        SettingsScreen(
            folders = uiState.allConfiguredFolders,
            configFilePath = uiState.configFilePath,
            onBack = { showSettings = false },
            onAddFolderClick = { addFolderDialogConfig = FolderRole.INBOX to true },
            onMoveUp = viewModel::moveFolderUp,
            onMoveDown = viewModel::moveFolderDown,
            onRoleChanged = viewModel::setFolderRole,
            onEditFolder = { editFolderTarget = it },
            onRemoveFolder = viewModel::removeFolder,
            onResetDefaults = viewModel::resetDefaultFolders,
            modifier = modifier
        )
    } else {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0.dp),
            topBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars)
                ) {
                    // Dedicated single-line status update strip all the way at the top
                    TopStatusUpdateLine(
                        statusMessage = uiState.statusMessage,
                        isError = uiState.statusIsError,
                        canUndo = uiState.lastUndoMove != null,
                        totalInboxCount = uiState.totalInboxCount,
                        onUndoClick = viewModel::undoLastMove,
                        onDismiss = viewModel::clearStatusMessage
                    )

                    TopAppBar(
                        windowInsets = WindowInsets(0.dp),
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
                                    modifier = Modifier.padding(end = 4.dp)
                                ) {
                                    Text(
                                        text = "${uiState.organizedThisSession} sorted",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            IconButton(
                                onClick = viewModel::toggleDarkMode,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("theme_toggle_button")
                            ) {
                                Icon(
                                    imageVector = if (uiState.isDarkMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                    contentDescription = stringResource(R.string.toggle_theme)
                                )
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

                            IconButton(
                                onClick = { showSettings = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = stringResource(R.string.settings_title)
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            titleContentColor = MaterialTheme.colorScheme.onBackground
                        )
                    )
                }
            }
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                val isWideScreen = maxWidth >= 720.dp
                val hasActiveFile = uiState.currentFolderFiles.isNotEmpty()

                if (isWideScreen) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .width(360.dp)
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
                            InboxFoldersBar(
                                inboxFolders = uiState.inboxFolders,
                                selectedInboxPath = uiState.selectedInboxPath,
                                onSelectInboxFolder = viewModel::selectInboxFolder
                            )
                            OutboxActionPanel(
                                outboxFolders = uiState.outboxFolders,
                                hasActiveFile = hasActiveFile,
                                applyNavigationBarInsets = false,
                                onMoveToFolder = viewModel::moveCurrentFileToOutbox,
                                onInspectFolder = viewModel::openOutboxInspector,
                                onAddNewFolderClick = { addFolderDialogConfig = FolderRole.OUTBOX to false }
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            MediaTriagePager(
                                selectedInboxFolder = uiState.selectedInboxFolder,
                                files = uiState.currentFolderFiles,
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
                    Column(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (uiState.isScanning) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                        }

                        // Top UI: Single-line Inbox Folder selector
                        InboxFoldersBar(
                            inboxFolders = uiState.inboxFolders,
                            selectedInboxPath = uiState.selectedInboxPath,
                            onSelectInboxFolder = viewModel::selectInboxFolder,
                            modifier = Modifier.padding(top = 2.dp, bottom = 4.dp)
                        )

                        // Center UI: Swipeable Media Triage Card
                        MediaTriagePager(
                            selectedInboxFolder = uiState.selectedInboxFolder,
                            files = uiState.currentFolderFiles,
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

                        Spacer(modifier = Modifier.height(4.dp))

                        // Bottom UI: 3-row uniform horizontal scrolling Outbox grid
                        OutboxActionPanel(
                            outboxFolders = uiState.outboxFolders,
                            hasActiveFile = hasActiveFile,
                            applyNavigationBarInsets = true,
                            onMoveToFolder = viewModel::moveCurrentFileToOutbox,
                            onInspectFolder = viewModel::openOutboxInspector,
                            onAddNewFolderClick = { addFolderDialogConfig = FolderRole.OUTBOX to false }
                        )
                    }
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

    addFolderDialogConfig?.let { (initialRole, allowRoleSelection) ->
        AddFolderDialog(
            initialRole = initialRole,
            allowRoleSelection = allowRoleSelection,
            onDismiss = { addFolderDialogConfig = null },
            onAddFolder = { displayName, path, role ->
                viewModel.addFolder(displayName, path, role)
                addFolderDialogConfig = null
            }
        )
    }

    editFolderTarget?.let { target ->
        EditFolderDialog(
            folderName = target.name,
            folderPath = target.relativePath,
            onDismiss = { editFolderTarget = null },
            onSave = { newName, newPath ->
                viewModel.updateFolder(target.relativePath, newName, newPath)
                editFolderTarget = null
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

@Composable
private fun TopStatusUpdateLine(
    statusMessage: String?,
    isError: Boolean,
    canUndo: Boolean,
    totalInboxCount: Int,
    onUndoClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val hasUpdate = statusMessage != null
    val bgColor by animateColorAsState(
        targetValue = when {
            isError -> MaterialTheme.colorScheme.errorContainer
            hasUpdate -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        label = "top_status_bg"
    )
    val fgColor = when {
        isError -> MaterialTheme.colorScheme.onErrorContainer
        hasUpdate -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .height(34.dp)
            .testTag("top_status_bar"),
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = BorderStroke(
            width = 1.dp,
            color = if (hasUpdate) fgColor.copy(alpha = 0.2f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = when {
                        isError -> Icons.Rounded.ErrorOutline
                        hasUpdate -> Icons.Rounded.CheckCircleOutline
                        else -> Icons.Rounded.Info
                    },
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(15.dp)
                )

                Text(
                    text = statusMessage ?: "Ready • $totalInboxCount unorganized files",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (hasUpdate) FontWeight.SemiBold else FontWeight.Normal,
                    color = fgColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (hasUpdate) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (canUndo) {
                        Surface(
                            onClick = onUndoClick,
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .height(24.dp)
                                .testTag("top_undo_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Undo,
                                    contentDescription = "Undo last move",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = stringResource(R.string.undo_action),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss status",
                            tint = fgColor,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}
