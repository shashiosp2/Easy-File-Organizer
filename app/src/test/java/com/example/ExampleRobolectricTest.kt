package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.FileOrganizerRepository
import com.example.model.InboxCategory
import com.example.model.TextPreviewContent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `app_name matches Easy File Organizer`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Easy File Organizer", appName)
    }

    @Test
    fun `repository scans categorizes moves renames and deletes real files`() = runTest {
        val root = tempFolder.newFolder("storage")
        val download = File(root, "Download").apply { mkdirs() }
        val music = File(root, "Music").apply { mkdirs() }
        val pictures = File(root, "Pictures").apply { mkdirs() }
        val movies = File(root, "Movies").apply { mkdirs() }

        val textFile = File(download, "meeting_notes.txt").apply { writeText("Action items:\n1. Triage") }
        val audioFile = File(music, "memo.mp3").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val photoFile = File(pictures, "receipt.jpg").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val videoFile = File(movies, "clip.mp4").apply { writeBytes(byteArrayOf(7, 8, 9)) }

        val repo = FileOrganizerRepository(context = null, storageRootProvider = { root })

        val scanned = repo.scanInboxFiles()
        assertEquals(1, scanned[InboxCategory.TEXT]?.size)
        assertEquals(1, scanned[InboxCategory.AUDIO]?.size)
        assertEquals(1, scanned[InboxCategory.PHOTOS]?.size)
        assertEquals(1, scanned[InboxCategory.VIDEOS]?.size)

        // Read text preview
        val preview = repo.readTextPreview(textFile)
        assertTrue(preview is TextPreviewContent.PlainText)
        assertTrue((preview as TextPreviewContent.PlainText).text.contains("Action items"))

        // Rename photo
        val renamed = repo.renameFile(photoFile, "tax_receipt").getOrThrow()
        assertEquals("tax_receipt.jpg", renamed.name)
        assertFalse(photoFile.exists())
        assertTrue(renamed.exists())

        // Move text file to Work outbox
        val workDir = repo.ensureOutboxFolderExists("Work").getOrThrow()
        val moved = repo.moveFileToOutbox(textFile, workDir).getOrThrow()
        assertFalse(textFile.exists())
        assertTrue(moved.exists())

        // Outbox should not be re-scanned as Inbox
        val rescanned = repo.scanInboxFiles()
        assertEquals(0, rescanned[InboxCategory.TEXT]?.size)

        // Undo move back
        val restored = repo.moveFileBack(moved, textFile.absolutePath).getOrThrow()
        assertTrue(restored.exists())
        assertFalse(moved.exists())

        // Delete junk audio file
        repo.deleteFile(audioFile).getOrThrow()
        assertFalse(audioFile.exists())
        assertTrue(videoFile.exists())
    }
}
