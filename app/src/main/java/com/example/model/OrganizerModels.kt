package com.example.model

import android.graphics.Bitmap
import java.io.File
import java.util.Locale

enum class InboxCategory(
    val displayName: String,
    val folderSummary: String,
    val extensions: Set<String>,
    val sourceFolders: List<String>
) {
    AUDIO(
        displayName = "Audio",
        folderSummary = "Music, Recordings, Download",
        extensions = setOf("mp3", "wav", "m4a", "aac", "ogg", "flac", "opus", "wma"),
        sourceFolders = listOf("Music", "Recordings", "Podcasts", "Audiobooks", "Download", "Downloads")
    ),
    TEXT(
        displayName = "Text",
        folderSummary = "Documents, Download",
        extensions = setOf("txt", "md", "csv", "json", "xml", "log", "pdf", "rtf", "yaml", "yml", "ini"),
        sourceFolders = listOf("Documents", "Download", "Downloads")
    ),
    PHOTOS(
        displayName = "Photos",
        folderSummary = "Pictures, DCIM, Download",
        extensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif"),
        sourceFolders = listOf("Pictures", "DCIM", "Download", "Downloads")
    ),
    VIDEOS(
        displayName = "Videos",
        folderSummary = "Movies, DCIM, Download",
        extensions = setOf("mp4", "mkv", "webm", "mov", "3gp", "avi", "m4v"),
        sourceFolders = listOf("Movies", "DCIM", "Download", "Downloads")
    );

    companion object {
        fun fromExtension(ext: String): InboxCategory? {
            val normalized = ext.lowercase(Locale.US)
            return entries.firstOrNull { normalized in it.extensions }
        }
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

data class OutboxFolder(
    val name: String,
    val directory: File,
    val fileCount: Int,
    val isDefault: Boolean
)

data class CategoryStats(
    val category: InboxCategory,
    val count: Int,
    val totalBytes: Long
)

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
    val category: InboxCategory
)

data class OutboxFileEntry(
    val file: File,
    val name: String,
    val sizeBytes: Long,
    val category: InboxCategory?
)

data class OrganizerUiState(
    val permissionState: StoragePermissionState = StoragePermissionState.Checking,
    val isScanning: Boolean = false,
    val selectedCategory: InboxCategory = InboxCategory.PHOTOS,
    val filesByCategory: Map<InboxCategory, List<OrganizedFileItem>> = emptyMap(),
    val categoryStats: List<CategoryStats> = InboxCategory.entries.map { CategoryStats(it, 0, 0L) },
    val activeFileIndex: Int = 0,
    val outboxFolders: List<OutboxFolder> = emptyList(),
    val outboxRootPath: String = "",
    val inspectedOutboxFolder: OutboxFolder? = null,
    val inspectedOutboxFiles: List<OutboxFileEntry> = emptyList(),
    val organizedThisSession: Int = 0,
    val lastUndoMove: UndoableMove? = null,
    val statusError: String? = null
) {
    val currentCategoryFiles: List<OrganizedFileItem>
        get() = filesByCategory[selectedCategory].orEmpty()

    val totalInboxCount: Int
        get() = filesByCategory.values.sumOf { it.size }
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
