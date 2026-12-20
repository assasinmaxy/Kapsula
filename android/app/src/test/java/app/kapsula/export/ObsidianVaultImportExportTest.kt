package app.kapsula.export

import android.content.Context
import android.graphics.Bitmap
import androidx.documentfile.provider.DocumentFile
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.crypto.OpenSslCrypto
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ObsidianVaultImportExportTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var db: KapsulaDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var repo: VaultRepository
    private lateinit var importExport: ImportExportManager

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
        importExport = ImportExportManager(context, repo)
    }

    @After
    fun tearDown() {
        db.close()
        File(context.filesDir, "attachments").deleteRecursively()
    }

    private fun sampleImageBytes(format: Bitmap.CompressFormat = Bitmap.CompressFormat.JPEG): ByteArray {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val baos = ByteArrayOutputStream()
        bmp.compress(format, 90, baos)
        bmp.recycle()
        return baos.toByteArray()
    }

    @Test
    fun exportFolderRewritesAttachmentLinksAndWritesDecryptedUniqueFiles() = runBlocking {
        val rootNote = repo.createNote(null, "Root Note", "")
        val img1 = repo.addImageAttachment(rootNote.id, sampleImageBytes(), "photo.jpg", "image/jpeg")
        val audioBytes = byteArrayOf(10, 20, 30, 40, 50)
        val aud1 = repo.addAudioAttachment(rootNote.id, audioBytes, "voice:memo?.m4a", "audio/mp4")
        repo.updateNote(
            rootNote.id,
            "Root Note",
            "Intro\n\n![photo](kapsula-attachment://${img1.id})\n\n!audio[voice](kapsula-attachment://${aud1.id})"
        )

        val subFolder = repo.createFolder(null, "Projects")
        val subNote = repo.createNote(subFolder.id, "Nested Note", "")
        // Deliberate filename collision ("photo.jpg") to verify unique naming
        val img2 = repo.addImageAttachment(subNote.id, sampleImageBytes(), "photo.jpg", "image/jpeg")
        repo.updateNote(
            subNote.id,
            "Nested Note",
            "Nested body\n\n![second](kapsula-attachment://${img2.id})"
        )

        val exportDir = tempFolder.newFolder("export_vault")
        val result = importExport.exportFolderToDocumentTree(null, DocumentFile.fromFile(exportDir))
        assertTrue(result.isSuccess)
        assertEquals(2, result.getOrThrow())

        val attachmentsDir = File(exportDir, "attachments")
        assertTrue("attachments/ folder must be created", attachmentsDir.isDirectory)

        val exportedImg1 = File(attachmentsDir, "photo.jpg")
        val exportedImg2 = File(attachmentsDir, "photo (2).jpg")
        val exportedAudio = File(attachmentsDir, "voice_memo_.m4a")
        assertTrue(exportedImg1.exists())
        assertTrue(exportedImg2.exists())
        assertTrue(exportedAudio.exists())

        assertArrayEquals(repo.loadAttachmentBytes(img1.id), exportedImg1.readBytes())
        assertArrayEquals(repo.loadAttachmentBytes(img2.id), exportedImg2.readBytes())
        assertArrayEquals(audioBytes, exportedAudio.readBytes())

        val rootMd = File(exportDir, "Root Note.md").readText()
        assertTrue(rootMd.contains("![photo](attachments/photo.jpg)"))
        assertTrue(rootMd.contains("[voice](attachments/voice_memo_.m4a)"))
        assertFalse(rootMd.contains("kapsula-attachment://"))

        val subMd = File(File(exportDir, "Projects"), "Nested Note.md").readText()
        assertTrue(subMd.contains("![second](../attachments/photo (2).jpg)"))
        assertFalse(subMd.contains("kapsula-attachment://"))
    }

    @Test
    fun exportEmptyFolderCreatesNoAttachmentsDirAndReturnsZero() = runBlocking {
        val emptyFolder = repo.createFolder(null, "Empty")
        val exportDir = tempFolder.newFolder("export_empty")

        val result = importExport.exportFolderToDocumentTree(emptyFolder.id, DocumentFile.fromFile(exportDir))
        assertTrue(result.isSuccess)
        assertEquals(0, result.getOrThrow())

        val folderOut = File(exportDir, "Empty")
        assertTrue(folderOut.isDirectory)
        assertFalse(File(folderOut, "attachments").exists())
    }

    @Test
    fun importTreeRewritesRelativeMarkdownAndObsidianEmbedsAndStoresAttachments() = runBlocking {
        val vaultDir = tempFolder.newFolder("obsidian_vault")
        val attachmentsDir = File(vaultDir, "attachments").apply { mkdirs() }
        val subDir = File(vaultDir, "Sub").apply { mkdirs() }
        File(vaultDir, ".obsidian").apply {
            mkdirs()
            File(this, "app.json").writeText("{}")
        }

        val jpgBytes = sampleImageBytes(Bitmap.CompressFormat.JPEG)
        val pngBytes = sampleImageBytes(Bitmap.CompressFormat.PNG)
        val audioBytes = byteArrayOf(1, 2, 3, 4, 5, 6)

        File(attachmentsDir, "pic.jpg").writeBytes(jpgBytes)
        File(attachmentsDir, "voice.m4a").writeBytes(audioBytes)
        File(subDir, "nested.png").writeBytes(pngBytes)
        File(vaultDir, "document.pdf").writeBytes(byteArrayOf(0x25, 0x50, 0x44, 0x46))

        File(vaultDir, "NoteOne.md").writeText(
            """
            # NoteOne

            ![pic](attachments/pic.jpg)

            ![[nested.png|300]]

            ![[Sub/nested.png|diagram]]

            [recording](attachments/voice.m4a)

            See [[Other Note]] for details.
            """.trimIndent()
        )

        File(subDir, "SubNote.md").writeText(
            """
            # SubNote

            ![from parent](../attachments/pic.jpg)
            """.trimIndent()
        )

        val result = importExport.importDocumentTreeToFolder(DocumentFile.fromFile(vaultDir), null)
        assertTrue(result.isSuccess)
        assertEquals(2, result.getOrThrow())

        val folders = repo.getAllFoldersDecrypted()
        assertEquals(listOf("Sub"), folders.map { it.name })

        val notes = repo.getAllNotesDecrypted()
        assertEquals(2, notes.size)

        val noteOne = notes.first { it.title == "NoteOne" }
        val noteOneAtts = repo.getAttachmentsForNote(noteOne.id)
        assertEquals(3, noteOneAtts.size)

        assertTrue(noteOne.content.contains("![pic](kapsula-attachment://"))
        assertTrue(noteOne.content.contains("![nested.png](kapsula-attachment://"))
        assertTrue(noteOne.content.contains("![diagram](kapsula-attachment://"))
        assertTrue(noteOne.content.contains("!audio[recording](kapsula-attachment://"))
        assertTrue("Wiki-links must remain unchanged", noteOne.content.contains("[[Other Note]]"))

        val audioAtt = noteOneAtts.first { it.mimeType.startsWith("audio/") }
        assertArrayEquals(audioBytes, repo.loadAttachmentBytes(audioAtt.id))

        val subNote = notes.first { it.title == "SubNote" }
        assertEquals(folders.first().id, subNote.folderId)
        val subAtts = repo.getAttachmentsForNote(subNote.id)
        assertEquals(1, subAtts.size)
        assertTrue(subNote.content.contains("![from parent](kapsula-attachment://${subAtts.first().id})"))
        assertNotNull(repo.loadAttachmentBytes(subAtts.first().id))
    }

    @Test
    fun importToleratesMissingAttachmentsAndExternalLinks() = runBlocking {
        val vaultDir = tempFolder.newFolder("missing_vault")
        File(vaultDir, "Links.md").writeText(
            """
            ![missing](attachments/missing.png)

            ![[missing_embed.png]]

            ![[Embedded Note]]

            ![web](https://example.com/image.png)

            [other](OtherNote.md)
            """.trimIndent()
        )

        val result = importExport.importDocumentTreeToFolder(DocumentFile.fromFile(vaultDir), null)
        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrThrow())

        val note = repo.getAllNotesDecrypted().single()
        assertTrue(repo.getAttachmentsForNote(note.id).isEmpty())
        assertTrue(note.content.contains("![missing](attachments/missing.png)"))
        assertTrue(note.content.contains("![[missing_embed.png]]"))
        assertTrue(note.content.contains("![[Embedded Note]]"))
        assertTrue(note.content.contains("![web](https://example.com/image.png)"))
        assertTrue(note.content.contains("[other](OtherNote.md)"))
    }

    @Test
    fun importHandlesYamlFrontmatterAndPreservesLeadingTitleStripping() = runBlocking {
        val vaultDir = tempFolder.newFolder("frontmatter_vault")
        File(vaultDir, "My Note.md").writeText(
            """
            ---
            tags: [obsidian, kapsula]
            created: 2026-12-21
            ---

            # My Note

            Body with [[WikiLink]] and text.
            """.trimIndent()
        )
        File(vaultDir, "Divider.md").writeText(
            """
            ---

            Paragraph after unclosed rule.
            """.trimIndent()
        )

        val result = importExport.importDocumentTreeToFolder(DocumentFile.fromFile(vaultDir), null)
        assertTrue(result.isSuccess)
        assertEquals(2, result.getOrThrow())

        val notes = repo.getAllNotesDecrypted().associateBy { it.title }
        val myNote = notes.getValue("My Note")
        assertEquals("Body with [[WikiLink]] and text.", myNote.content)

        val dividerNote = notes.getValue("Divider")
        assertTrue(dividerNote.content.startsWith("---"))
    }
}
