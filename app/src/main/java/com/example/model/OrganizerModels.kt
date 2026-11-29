package com.example.model

import android.graphics.Bitmap
import java.io.File
import java.util.Locale

enum class InboxCategory(
    val displayName: String,
    val extensions: Set<String>
) {
    AUDIO(
        displayName = "Audio",
        extensions = setOf("mp3", "wav", "m4a", "aac", "ogg", "flac", "opus", "wma")
    ),
    TEXT(
        displayName = "Text",
        extensions = setOf("txt", "md", "csv", "json", "xml", "log", "pdf", "rtf", "yaml", "yml", "ini")
    ),
    PHOTOS(
        displayName = "Photos",
        extensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
    ),
    VIDEOS(
        displayName = "Videos",
        extensions = setOf("mp4", "mkv", "webm", "mov", "3gp", "avi", "m4v")
    );

    companion object {
        fun fromExtension(ext: String): InboxCategory? {
            val normalized = ext.lowercase(Locale.US)
            return entries.firstOrNull { normalized in it.extensions }
        }
    }
}

enum class FolderRole {
    INBOX,
    OUTBOX
}

data class FolderConfig(
    val name: String,
    val relativePath: String,
    val role: FolderRole
)

data class AppConfig(
    val darkMode: Boolean = false,
    val folders: List<FolderConfig> = defaultFolders()
) {
    val inboxFolders: List<FolderConfig>
        get() = folders.filter { it.role == FolderRole.INBOX }

    val outboxFolders: List<FolderConfig>
        get() = folders.filter { it.role == FolderRole.OUTBOX }

    companion object {
        fun defaultFolders(): List<FolderConfig> = listOf(
            FolderConfig(name = "Download", relativePath = "Download", role = FolderRole.INBOX),
            FolderConfig(name = "Documents", relativePath = "Documents", role = FolderRole.INBOX),
            FolderConfig(name = "Pictures", relativePath = "Pictures", role = FolderRole.INBOX),
            FolderConfig(name = "Music", relativePath = "Music", role = FolderRole.INBOX),
            FolderConfig(name = "Movies", relativePath = "Movies", role = FolderRole.INBOX),
            FolderConfig(name = "DCIM", relativePath = "DCIM", role = FolderRole.INBOX),
            FolderConfig(name = "Archive", relativePath = "Outbox/Archive", role = FolderRole.OUTBOX),
            FolderConfig(name = "Work", relativePath = "Outbox/Work", role = FolderRole.OUTBOX),
            FolderConfig(name = "Social Media", relativePath = "Outbox/Social Media", role = FolderRole.OUTBOX),
            FolderConfig(name = "Projects", relativePath = "Outbox/Projects", role = FolderRole.OUTBOX)
        )
    }
}

data class OrganizedFileItem(
    val file: File,
    val name: String,
    val extension: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val category: InboxCategory,
    val relativeFolder: String
) {
    val path: String get() = file.absolutePath
    val baseName: String get() = file.nameWithoutExtension
}

data class InboxFolderItem(
    val config: FolderConfig,
    val directory: File,
    val fileCount: Int,
    val totalBytes: Long
)

data class OutboxFolder(
    val config: FolderConfig,
    val directory: File,
    val fileCount: Int
) {
    val name: String get() = config.name
}

sealed interface StoragePermissionState {
    data object Checking : StoragePermissionState
    data object Denied : StoragePermissionState
    data object Granted : StoragePermissionState
}

sealed interface TextPreviewContent {
    data object Loading : TextPreviewContent
    data class PlainText(
        val text: String,
        val isTruncated: Boolean,
        val lineCount: Int
    ) : TextPreviewContent
    data class PdfPreview(
        val bitmap: Bitmap,
        val pageCount: Int
    ) : TextPreviewContent
    data class Unavailable(val message: String) : TextPreviewContent
}

data class UndoableMove(
    val originalPath: String,
    val movedFile: File,
    val folderName: String,
    val inboxPath: String
)

data class OutboxFileEntry(
    val file: File,
    val name: String,
    val sizeBytes: Long,
    val category: InboxCategory?
)

data class OrganizerUiState(
    val permissionState: StoragePermissionState = StoragePermissionState.Checking,
    val isDarkMode: Boolean = false,
    val isScanning: Boolean = false,
    val configFilePath: String = "",
    val allConfiguredFolders: List<FolderConfig> = AppConfig.defaultFolders(),
    val inboxFolders: List<InboxFolderItem> = emptyList(),
    val selectedInboxPath: String = "",
    val filesByInboxPath: Map<String, List<OrganizedFileItem>> = emptyMap(),
    val activeFileIndex: Int = 0,
    val outboxFolders: List<OutboxFolder> = emptyList(),
    val inspectedOutboxFolder: OutboxFolder? = null,
    val inspectedOutboxFiles: List<OutboxFileEntry> = emptyList(),
    val organizedThisSession: Int = 0,
    val lastUndoMove: UndoableMove? = null,
    val statusMessage: String? = null,
    val statusIsError: Boolean = false
) {
    val selectedInboxFolder: InboxFolderItem?
        get() = inboxFolders.firstOrNull { it.config.relativePath == selectedInboxPath }
            ?: inboxFolders.firstOrNull()

    val currentFolderFiles: List<OrganizedFileItem>
        get() {
            val path = selectedInboxFolder?.config?.relativePath ?: return emptyList()
            return filesByInboxPath[path].orEmpty()
        }

    val totalInboxCount: Int
        get() = filesByInboxPath.values.sumOf { it.size }
}

fun formatByteSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}
