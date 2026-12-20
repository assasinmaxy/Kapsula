package app.kapsula.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.R
import app.kapsula.crypto.CryptoManager
import app.kapsula.crypto.OpenSslCrypto
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AttachmentBackupRetentionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: KapsulaDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var repo: VaultRepository

    @Before
    fun setUp() {
        OpenSslCrypto.activeIterations = 10_000
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        File(context.filesDir, "attachments").deleteRecursively()
        db = Room.inMemoryDatabaseBuilder(context, KapsulaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        crypto = CryptoManager(context, useKeyStore = false)
        crypto.generateAndSaveNewMasterKey()
        repo = VaultRepository(context, crypto, db)
    }

    @After
    fun tearDown() {
        runCatching { composeRule.waitForIdle() }
        db.close()
        File(context.filesDir, "attachments").deleteRecursively()
    }

    private fun sampleJpegBytes(): ByteArray {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 90, baos)
        bmp.recycle()
        return baos.toByteArray()
    }

    @Test
    fun removingImageReferencedInBackupKeepsFileAndHidesFromPreview() = runBlocking {
        val note = repo.createNote(null, "Backup Note", "")
        val att = repo.addImageAttachment(note.id, sampleJpegBytes(), "kept_photo.jpg", "image/jpeg")
        val mdWithImage = "Before\n\n![kept_photo.jpg](kapsula-attachment://${att.id})"
        repo.updateNote(note.id, "Backup Note", mdWithImage)
        repo.createBackupSnapshotIfNeeded(note.id)

        // Remove the image block from the note's active content
        val blocksAfterRemoval = listOf(MdBlock(kind = BlockKind.PARAGRAPH, text = "Before"))
        repo.updateNote(note.id, "Backup Note", MarkdownDocument.serialize(blocksAfterRemoval))

        val keptForBackups = repo.onAttachmentRemovedFromNote(note.id, att.id)
        assertTrue(keptForBackups)

        // Encrypted attachment file and active DB record remain for backup restoration
        val diskFile = File(File(context.filesDir, "attachments"), "${att.id}.enc")
        assertTrue(diskFile.exists())
        assertNotNull(repo.loadAttachmentBytes(att.id))
        val entity = db.dao().getAttachmentById(att.id)
        assertNotNull(entity)
        assertFalse(entity!!.deleted)

        // Preview must NOT show the removed attachment or an unreferenced Attachments section
        val attachments = repo.getAttachmentsForNote(note.id)
        assertEquals(1, attachments.size)
        assertTrue(visibleAttachmentsForBlocks(blocksAfterRemoval, attachments).isEmpty())

        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).asImageBitmap()
        composeRule.setContent {
            MaterialTheme {
                PreviewContent(
                    title = "Backup Note",
                    updatedLabel = null,
                    readOnly = false,
                    blocks = blocksAfterRemoval,
                    bitmaps = mapOf(att.id to bmp),
                    attachments = attachments,
                    onImageClick = {},
                    onLinkClick = {},
                    repo = repo
                )
            }
        }
        composeRule.onNodeWithText("Before").assertExists()
        composeRule.onNodeWithText(context.getString(R.string.attachments_label, 1)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription("kept_photo.jpg").assertDoesNotExist()
    }

    @Test
    fun removingImageWithoutBackupReferenceMarksDeletedAndDeletesFile() = runBlocking {
        val note = repo.createNote(null, "No Backup Note", "Initial text")
        // Create a backup before the image was ever added
        repo.createBackupSnapshotIfNeeded(note.id)

        val att = repo.addImageAttachment(note.id, sampleJpegBytes(), "orphan_photo.jpg", "image/jpeg")
        val diskFile = File(File(context.filesDir, "attachments"), "${att.id}.enc")
        assertTrue(diskFile.exists())

        val keptForBackups = repo.onAttachmentRemovedFromNote(note.id, att.id)
        assertFalse(keptForBackups)

        assertFalse(diskFile.exists())
        assertNull(repo.loadAttachmentBytes(att.id))
        val entity = db.dao().getAttachmentById(att.id)
        assertNotNull(entity)
        assertTrue(entity!!.deleted)
        assertTrue(repo.getAttachmentsForNote(note.id).isEmpty())
    }
}
