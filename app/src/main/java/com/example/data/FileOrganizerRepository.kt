package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.media.MediaScannerConnection
import android.os.Environment
import android.os.ParcelFileDescriptor
import com.example.model.AppConfig
import com.example.model.FolderConfig
import com.example.model.InboxCategory
import com.example.model.InboxFolderItem
import com.example.model.OrganizedFileItem
import com.example.model.OutboxFileEntry
import com.example.model.OutboxFolder
import com.example.model.TextPreviewContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

class FileOrganizerRepository(
    private val context: Context? = null,
    private val storageRootProvider: () -> File = { Environment.getExternalStorageDirectory() }
) {

    companion object {
        private const val MAX_SCAN_DEPTH = 4
        private val SKIPPED_DIR_NAMES = setOf("android", "obb", "data", "lost+found", "thumbnails", ".thumbnails")
    }

    fun getStorageRoot(): File = storageRootProvider()

    fun resolveFolderFile(relativePath: String): File {
        val candidate = File(relativePath)
        return if (candidate.isAbsolute) candidate else File(getStorageRoot(), relativePath)
    }

    suspend fun scanConfiguredInboxFolders(
        config: AppConfig
    ): Pair<List<InboxFolderItem>, Map<String, List<OrganizedFileItem>>> = withContext(Dispatchers.IO) {
        val root = getStorageRoot()
        val outboxCanonicalPaths = config.outboxFolders.map { folder ->
            val dir = resolveFolderFile(folder.relativePath)
            runCatching { dir.canonicalPath }.getOrElse { dir.absolutePath }
        }.toSet()

        val folderItems = mutableListOf<InboxFolderItem>()
        val filesByPath = linkedMapOf<String, List<OrganizedFileItem>>()

        for (inboxConfig in config.inboxFolders) {
            val dir = resolveFolderFile(inboxConfig.relativePath)
            val scannedFiles = mutableListOf<OrganizedFileItem>()
            val seenFilePaths = HashSet<String>()

            if (dir.exists() && dir.isDirectory) {
                scanDirectoryRecursively(
                    dir = dir,
                    inboxRoot = dir,
                    storageRoot = root,
                    outboxCanonicalPaths = outboxCanonicalPaths,
                    depth = 0,
                    results = scannedFiles,
                    seenPaths = seenFilePaths
                )
            }

            val sorted = scannedFiles.sortedByDescending { it.lastModified }
            filesByPath[inboxConfig.relativePath] = sorted
            folderItems.add(
                InboxFolderItem(
                    config = inboxConfig,
                    directory = dir,
                    fileCount = sorted.size,
                    totalBytes = sorted.sumOf { it.sizeBytes }
                )
            )
        }

        folderItems to filesByPath
    }

    private fun scanDirectoryRecursively(
        dir: File,
        inboxRoot: File,
        storageRoot: File,
        outboxCanonicalPaths: Set<String>,
        depth: Int,
        results: MutableList<OrganizedFileItem>,
        seenPaths: MutableSet<String>
    ) {
        if (depth > MAX_SCAN_DEPTH) return
        val canonical = runCatching { dir.canonicalPath }.getOrElse { dir.absolutePath }

        // Skip any folder marked as Outbox so organized files never loop back into Inbox
        if (canonical in outboxCanonicalPaths || outboxCanonicalPaths.any { canonical.startsWith("$it${File.separator}") }) {
            return
        }

        val dirNameLower = dir.name.lowercase(Locale.US)
        if (dir.name.startsWith(".") || dirNameLower in SKIPPED_DIR_NAMES) {
            return
        }

        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.name.startsWith(".")) continue
            if (child.isDirectory) {
                scanDirectoryRecursively(
                    dir = child,
                    inboxRoot = inboxRoot,
                    storageRoot = storageRoot,
                    outboxCanonicalPaths = outboxCanonicalPaths,
                    depth = depth + 1,
                    results = results,
                    seenPaths = seenPaths
                )
            } else if (child.isFile) {
                classifyAndAdd(child, inboxRoot, storageRoot, results, seenPaths)
            }
        }
    }

    private fun classifyAndAdd(
        file: File,
        inboxRoot: File,
        storageRoot: File,
        results: MutableList<OrganizedFileItem>,
        seenPaths: MutableSet<String>
    ) {
        val ext = file.extension.lowercase(Locale.US)
        if (ext.isEmpty()) return
        val category = InboxCategory.fromExtension(ext) ?: return
        val canonicalPath = runCatching { file.canonicalPath }.getOrElse { file.absolutePath }
        if (!seenPaths.add(canonicalPath)) return

        val parentPath = file.parentFile?.absolutePath.orEmpty()
        val rootPath = storageRoot.absolutePath
        val relative = if (parentPath.startsWith(rootPath)) {
            parentPath.removePrefix(rootPath).trimStart(File.separatorChar).ifEmpty { inboxRoot.name }
        } else {
            file.parentFile?.name ?: inboxRoot.name
        }

        results.add(
            OrganizedFileItem(
                file = file,
                name = file.name,
                extension = ext.uppercase(Locale.US),
                sizeBytes = file.length(),
                lastModified = file.lastModified(),
                category = category,
                relativeFolder = relative
            )
        )
    }

    suspend fun loadOutboxFolders(config: AppConfig): List<OutboxFolder> = withContext(Dispatchers.IO) {
        config.outboxFolders.map { folderConfig ->
            val dir = resolveFolderFile(folderConfig.relativePath)
            val count = if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.count { it.isFile && !it.name.startsWith(".") } ?: 0
            } else {
                0
            }
            OutboxFolder(
                config = folderConfig,
                directory = dir,
                fileCount = count
            )
        }
    }

    suspend fun ensureDirectoryExists(folderConfig: FolderConfig): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = resolveFolderFile(folderConfig.relativePath)
            if (!dir.exists() && !dir.mkdirs()) {
                throw IllegalStateException("Could not create folder ${dir.absolutePath}")
            }
            dir
        }
    }

    suspend fun moveFileToOutbox(sourceFile: File, targetDirectory: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(sourceFile.exists()) { "Source file no longer exists" }
            if (!targetDirectory.exists() && !targetDirectory.mkdirs()) {
                throw IllegalStateException("Unable to create destination folder ${targetDirectory.name}")
            }
            val destFile = resolveUniqueDestination(targetDirectory, sourceFile.name)
            val moved = moveFileOnDisk(sourceFile, destFile)
            if (!moved) {
                throw IllegalStateException("Failed to move ${sourceFile.name} to ${targetDirectory.name}")
            }
            notifyMediaScanner(sourceFile.absolutePath, destFile.absolutePath)
            destFile
        }
    }

    suspend fun moveFileBack(movedFile: File, originalPath: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(movedFile.exists()) { "Moved file no longer exists" }
            val originalFile = File(originalPath)
            val parent = originalFile.parentFile ?: getStorageRoot()
            if (!parent.exists()) parent.mkdirs()
            val target = if (!originalFile.exists()) {
                originalFile
            } else {
                resolveUniqueDestination(parent, originalFile.name)
            }
            if (!moveFileOnDisk(movedFile, target)) {
                throw IllegalStateException("Failed to restore ${movedFile.name}")
            }
            notifyMediaScanner(movedFile.absolutePath, target.absolutePath)
            target
        }
    }

    suspend fun renameFile(sourceFile: File, newBaseName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(sourceFile.exists()) { "File no longer exists" }
            val cleanInput = newBaseName.trim()
            require(cleanInput.isNotEmpty()) { "Filename cannot be empty" }
            require(!cleanInput.contains('/') && !cleanInput.contains('\\')) {
                "Filename cannot contain slashes"
            }

            val ext = sourceFile.extension
            val targetName = if (ext.isNotEmpty() && !cleanInput.endsWith(".$ext", ignoreCase = true)) {
                "$cleanInput.$ext"
            } else {
                cleanInput
            }

            val parent = sourceFile.parentFile ?: throw IllegalStateException("Missing parent folder")
            val targetFile = File(parent, targetName)
            if (targetFile.absolutePath == sourceFile.absolutePath) {
                return@runCatching sourceFile
            }
            val finalTarget = if (targetFile.exists()) {
                resolveUniqueDestination(parent, targetName)
            } else {
                targetFile
            }

            if (!sourceFile.renameTo(finalTarget)) {
                throw IllegalStateException("Could not rename ${sourceFile.name}")
            }
            notifyMediaScanner(sourceFile.absolutePath, finalTarget.absolutePath)
            finalTarget
        }
    }

    suspend fun deleteFile(file: File): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (file.exists() && !file.delete()) {
                throw IllegalStateException("Unable to delete ${file.name}")
            }
            notifyMediaScanner(file.absolutePath)
            Unit
        }
    }

    suspend fun listOutboxFiles(directory: File): List<OutboxFileEntry> = withContext(Dispatchers.IO) {
        if (!directory.exists() || !directory.isDirectory) return@withContext emptyList()
        directory.listFiles()
            ?.filter { it.isFile && !it.name.startsWith(".") }
            ?.sortedByDescending { it.lastModified() }
            ?.map { file ->
                OutboxFileEntry(
                    file = file,
                    name = file.name,
                    sizeBytes = file.length(),
                    category = InboxCategory.fromExtension(file.extension)
                )
            }
            .orEmpty()
    }

    suspend fun readTextPreview(file: File, maxBytes: Int = 16_384): TextPreviewContent = withContext(Dispatchers.IO) {
        runCatching {
            if (!file.exists()) {
                return@withContext TextPreviewContent.Unavailable("File not found on storage.")
            }

            if (file.extension.equals("pdf", ignoreCase = true)) {
                val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                return@withContext descriptor.use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (renderer.pageCount <= 0) {
                            TextPreviewContent.Unavailable("PDF document has no pages.")
                        } else {
                            renderer.openPage(0).use { page ->
                                val width = (page.width * 2).coerceIn(400, 1400)
                                val height = (width.toFloat() * page.height / page.width.coerceAtLeast(1)).toInt()
                                val bitmap = Bitmap.createBitmap(width, height.coerceAtLeast(400), Bitmap.Config.ARGB_8888)
                                bitmap.eraseColor(Color.WHITE)
                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                TextPreviewContent.PdfPreview(bitmap = bitmap, pageCount = renderer.pageCount)
                            }
                        }
                    }
                }
            }

            val totalSize = file.length()
            val bytesToRead = totalSize.coerceAtMost(maxBytes.toLong()).toInt()
            val buffer = ByteArray(bytesToRead)
            file.inputStream().use { input ->
                var offset = 0
                while (offset < bytesToRead) {
                    val read = input.read(buffer, offset, bytesToRead - offset)
                    if (read <= 0) break
                    offset += read
                }
                val text = String(buffer, 0, offset, Charsets.UTF_8)
                val lineCount = text.count { it == '\n' } + if (text.isNotEmpty()) 1 else 0
                TextPreviewContent.PlainText(
                    text = text.ifBlank { "(Empty document)" },
                    isTruncated = totalSize > maxBytes,
                    lineCount = lineCount
                )
            }
        }.getOrElse { error ->
            TextPreviewContent.Unavailable(error.message ?: "Unable to preview document.")
        }
    }

    suspend fun generateSampleFilesOnDisk(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val root = getStorageRoot()
            val downloadDir = File(root, "Download").apply { mkdirs() }
            val documentsDir = File(root, "Documents").apply { mkdirs() }
            val picturesDir = File(root, "Pictures").apply { mkdirs() }
            val musicDir = File(root, "Music").apply { mkdirs() }

            var created = 0

            val noteFile = File(documentsDir, "Q4_Project_Brief.md")
            if (!noteFile.exists()) {
                noteFile.writeText(
                    """
                    # Q4 Studio Launch Brief
                    
                    ## Key Deliverables
                    - Finalize mobile triage workflow and swipe gestures
                    - Export high-resolution campaign assets to Archive
                    - Review field interview audio clips before Friday
                    
                    ## Action Items
                    1. Organize screenshots into Social Media folder
                    2. Move signed contracts to Work
                    3. Clear duplicate test downloads
                    """.trimIndent()
                )
                created++
            }

            val jsonFile = File(downloadDir, "release_manifest.json")
            if (!jsonFile.exists()) {
                jsonFile.writeText(
                    """
                    {
                      "app": "Easy File Organizer",
                      "version": "1.0.0",
                      "categories": ["Audio", "Text", "Photos", "Videos"],
                      "outbox_targets": ["Archive", "Work", "Social Media", "Projects"]
                    }
                    """.trimIndent()
                )
                created++
            }

            val photoFile = File(picturesDir, "studio_color_swatch.png")
            if (!photoFile.exists()) {
                val bmp = Bitmap.createBitmap(900, 700, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                canvas.drawColor(Color.parseColor("#1A4568"))
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                paint.color = Color.parseColor("#E86A58")
                canvas.drawCircle(280f, 320f, 150f, paint)
                paint.color = Color.parseColor("#F2B84B")
                canvas.drawCircle(520f, 380f, 180f, paint)
                paint.color = Color.parseColor("#3D8B74")
                canvas.drawRect(140f, 520f, 760f, 600f, paint)
                FileOutputStream(photoFile).use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                bmp.recycle()
                created++
            }

            val audioFile = File(musicDir, "voice_memo_chime.wav")
            if (!audioFile.exists()) {
                writeSynthesizedWav(audioFile, durationSeconds = 3)
                created++
            }

            notifyMediaScanner(
                noteFile.absolutePath,
                jsonFile.absolutePath,
                photoFile.absolutePath,
                audioFile.absolutePath
            )
            created
        }
    }

    private fun writeSynthesizedWav(target: File, durationSeconds: Int) {
        val sampleRate = 22050
        val numSamples = sampleRate * durationSeconds
        val pcmData = ByteArray(numSamples * 2)
        val buffer = ByteBuffer.wrap(pcmData).order(ByteOrder.LITTLE_ENDIAN)

        for (i in 0 until numSamples) {
            val t = i.toDouble() / sampleRate
            val envelope = (1.0 - (t / durationSeconds)).coerceIn(0.0, 1.0)
            val wave = (
                sin(2.0 * PI * 440.0 * t) * 0.45 +
                    sin(2.0 * PI * 554.37 * t) * 0.30 +
                    sin(2.0 * PI * 659.25 * t) * 0.25
                ) * envelope
            val sample = (wave * 18000.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            buffer.putShort(sample)
        }

        val byteOut = ByteArrayOutputStream()
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        val dataSize = pcmData.size
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(36 + dataSize)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1)
        header.putShort(1)
        header.putInt(sampleRate)
        header.putInt(sampleRate * 2)
        header.putShort(2)
        header.putShort(16)
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataSize)
        byteOut.write(header.array())
        byteOut.write(pcmData)

        target.writeBytes(byteOut.toByteArray())
    }

    private fun moveFileOnDisk(source: File, dest: File): Boolean {
        if (source.renameTo(dest)) return true
        return try {
            source.inputStream().use { input ->
                dest.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            if (dest.exists() && dest.length() == source.length()) {
                source.delete()
            } else {
                dest.delete()
                false
            }
        } catch (_: Exception) {
            if (dest.exists()) dest.delete()
            false
        }
    }

    private fun resolveUniqueDestination(directory: File, fileName: String): File {
        val candidate = File(directory, fileName)
        if (!candidate.exists()) return candidate

        val dotIndex = fileName.lastIndexOf('.')
        val base = if (dotIndex > 0) fileName.substring(0, dotIndex) else fileName
        val ext = if (dotIndex > 0) fileName.substring(dotIndex) else ""

        var counter = 1
        while (true) {
            val next = File(directory, "$base ($counter)$ext")
            if (!next.exists()) return next
            counter++
        }
    }

    private fun notifyMediaScanner(vararg paths: String) {
        val ctx = context ?: return
        if (paths.isEmpty()) return
        runCatching {
            MediaScannerConnection.scanFile(ctx, paths, null, null)
        }
    }
}
