package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.security.VaultCrypto
import com.example.security.VaultLockManager
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36]) // Keep pinned to 36; Robolectric 4.16.1 does not support API 37
class ExampleRobolectricTest {

    @Test
    fun `app name matches specification`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("HustleLab Second Brain", context.getString(R.string.app_name))
    }

    @Test
    fun `vault text encryption round-trips cleanly`() {
        val secret = "Geheime notitie over mijn Second Brain #privé"
        val encrypted = VaultCrypto.encryptText(secret)
        assertNotEquals(secret, encrypted)
        assertTrue(encrypted.startsWith("enc:v1:"))
        assertEquals(secret, VaultCrypto.decryptText(encrypted))
    }

    @Test
    fun `backup archive encryption round-trips and rejects wrong passphrase`() {
        val payload = "{\"notes\":[{\"title\":\"Test\"}]}".toByteArray(Charsets.UTF_8)
        val archive = VaultCrypto.encryptBackup(payload, "correct-horse-99".toCharArray())
        val restored = VaultCrypto.decryptBackup(archive, "correct-horse-99".toCharArray())
        assertArrayEquals(payload, restored)

        var failedWithWrongPass = false
        try {
            VaultCrypto.decryptBackup(archive, "wrong-password".toCharArray())
        } catch (_: Exception) {
            failedWithWrongPass = true
        }
        assertTrue(failedWithWrongPass)
    }

    @Test
    fun `pin hashing verifies valid pin and rejects wrong pin`() {
        val (hash, salt) = VaultLockManager.hashPin("2468")
        assertTrue(VaultLockManager.verifyPin("2468", hash, salt))
        assertFalse(VaultLockManager.verifyPin("1357", hash, salt))
    }

    @Test
    fun `media store blocks traversal and sibling prefix escape`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(null, com.example.data.importexport.VaultMediaStore.resolveFile(context, "../vault_media_evil/photo.jpg"))
        assertEquals(null, com.example.data.importexport.VaultMediaStore.resolveFile(context, "vault_media_evil/photo.jpg"))
    }

    @Test
    fun `repository updates favorite sourceType clearMedia search and nested folder rename`() = kotlinx.coroutines.test.runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(context, com.example.data.db.VaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = com.example.data.preferences.VaultPreferences(context)
            val repo = com.example.data.repository.VaultRepository(db.vaultDao(), prefs)

            val rootFolder = repo.createFolder("Projects")
            repo.createFolder("Projects/2026")
            val noteId = repo.saveNote(
                title = "Field Scan",
                content = "Whiteboard notes",
                folderId = rootFolder,
                tags = listOf("scan"),
                sourceType = com.example.data.model.SourceType.NOTE,
                isFavorite = false,
                mediaPath = "vault_media/demo.jpg"
            )

            // Verify Fix #1: saveNote properly updates isFavorite, sourceType, and clearMedia
            repo.saveNote(
                id = noteId,
                title = "Field Scan",
                content = "Whiteboard notes",
                folderId = rootFolder,
                tags = listOf("scan"),
                sourceType = com.example.data.model.SourceType.IMAGE,
                isFavorite = true,
                mediaPath = "vault_media/demo.jpg"
            )
            val updated = repo.getNoteById(noteId)!!
            assertTrue(updated.isFavorite)
            assertEquals(com.example.data.model.SourceType.IMAGE, updated.sourceType)

            // Verify Fix #3: blank query preserves mediaPath & folderName and IMAGE filter matches attached photos
            val blankHits = repo.hybridSearch(query = "", sourceFilter = com.example.data.model.SourceType.IMAGE)
            assertEquals(1, blankHits.size)
            assertEquals("vault_media/demo.jpg", blankHits.first().mediaPath)
            assertEquals("Projects", blankHits.first().folderName)

            // Verify clearMedia removes mediaPath cleanly
            repo.saveNote(
                id = noteId,
                title = "Field Scan",
                content = "Whiteboard notes",
                folderId = rootFolder,
                tags = listOf("scan"),
                sourceType = com.example.data.model.SourceType.NOTE,
                isFavorite = true,
                clearMedia = true
            )
            assertEquals("", repo.getNoteById(noteId)!!.mediaPath)

            // Verify Fix #9: nested subfolder rename cascades
            repo.renameFolder(rootFolder, "Archive")
            val folderNames = db.vaultDao().getAllFolders().map { it.name }
            assertTrue(folderNames.contains("Archive"))
            assertTrue(folderNames.contains("Archive/2026"))

            // Verify daily note creation + cross-vault task toggling
            val dailyId = repo.openOrCreateDailyNote(isDutch = true)
            assertEquals(dailyId, repo.openOrCreateDailyNote(isDutch = true))
            val taskNoteId = repo.saveNote(
                title = "Todo List",
                content = "- [ ] Buy coffee\n- [ ] Write docs",
                folderId = null,
                tags = emptyList()
            )
            assertTrue(repo.toggleTaskInNote(taskNoteId, 0))
            assertTrue(repo.getNoteById(taskNoteId)!!.content.contains("- [x] Buy coffee"))
        } finally {
            db.close()
        }
    }
}
