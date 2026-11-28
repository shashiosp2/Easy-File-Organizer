package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ExternalConfigStore
import com.example.data.FileOrganizerRepository
import com.example.model.AppConfig
import com.example.model.FolderConfig
import com.example.model.FolderRole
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
    fun `external config store persists darkMode folder order and roles in dot easyfileorganizer`() = runTest {
        val root = tempFolder.newFolder("storage")
        val configStore = ExternalConfigStore(storageRootProvider = { root })

        val initial = configStore.loadConfig()
        assertTrue(configStore.getConfigFile().exists())
        assertEquals(".easyfileorganizer", configStore.getConfigFile().name)
        assertFalse(initial.darkMode)

        val customFolders = listOf(
            FolderConfig("Pictures", "Pictures", FolderRole.INBOX),
            FolderConfig("Download", "Download", FolderRole.OUTBOX),
            FolderConfig("Invoices", "Outbox/Invoices", FolderRole.OUTBOX)
        )
        configStore.saveConfig(AppConfig(darkMode = true, folders = customFolders)).getOrThrow()

        val reloaded = configStore.loadConfig()
        assertTrue(reloaded.darkMode)
        assertEquals(3, reloaded.folders.size)
        assertEquals("Pictures", reloaded.inboxFolders.first().name)
        assertEquals(listOf("Download", "Invoices"), reloaded.outboxFolders.map { it.name })
    }

    @Test
    fun `repository scans configured inbox folders and auto classifies media by extension`() = runTest {
        val root = tempFolder.newFolder("storage")
        val download = File(root, "Download").apply { mkdirs() }
        val music = File(root, "Music").apply { mkdirs() }
        val pictures = File(root, "Pictures").apply { mkdirs() }

        val textFile = File(download, "meeting_notes.txt").apply { writeText("Action items:\n1. Triage") }
        val audioFile = File(download, "voice.mp3").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val photoFile = File(pictures, "receipt.jpg").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val musicTrack = File(music, "track.wav").apply { writeBytes(byteArrayOf(7, 8, 9)) }

        val config = AppConfig(
            darkMode = false,
            folders = listOf(
                FolderConfig("Download", "Download", FolderRole.INBOX),
                FolderConfig("Pictures", "Pictures", FolderRole.INBOX),
                FolderConfig("Music", "Music", FolderRole.INBOX),
                FolderConfig("Work", "Outbox/Work", FolderRole.OUTBOX)
            )
        )

        val repo = FileOrganizerRepository(context = null, storageRootProvider = { root })
        val (inboxItems, filesByPath) = repo.scanConfiguredInboxFolders(config)

        assertEquals(3, inboxItems.size)
        val downloadFiles = filesByPath["Download"].orEmpty()
        assertEquals(2, downloadFiles.size)
        assertTrue(downloadFiles.any { it.category == InboxCategory.TEXT && it.name == "meeting_notes.txt" })
        assertTrue(downloadFiles.any { it.category == InboxCategory.AUDIO && it.name == "voice.mp3" })
        assertEquals(1, filesByPath["Pictures"]?.size)
        assertEquals(1, filesByPath["Music"]?.size)

        // Read text preview
        val preview = repo.readTextPreview(textFile)
        assertTrue(preview is TextPreviewContent.PlainText)
        assertTrue((preview as TextPreviewContent.PlainText).text.contains("Action items"))

        // Rename photo
        val renamed = repo.renameFile(photoFile, "tax_receipt").getOrThrow()
        assertEquals("tax_receipt.jpg", renamed.name)

        // Move text file to Work outbox
        val workDir = repo.ensureDirectoryExists(config.outboxFolders.first()).getOrThrow()
        val moved = repo.moveFileToOutbox(textFile, workDir).getOrThrow()
        assertFalse(textFile.exists())
        assertTrue(moved.exists())

        // Undo move back
        val restored = repo.moveFileBack(moved, textFile.absolutePath).getOrThrow()
        assertTrue(restored.exists())
        assertFalse(moved.exists())

        // Delete junk audio file
        repo.deleteFile(audioFile).getOrThrow()
        assertFalse(audioFile.exists())
        assertTrue(musicTrack.exists())
    }
}
