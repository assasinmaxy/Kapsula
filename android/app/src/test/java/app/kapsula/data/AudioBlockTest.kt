package app.kapsula.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import app.kapsula.ui.formatAudioDuration
import app.kapsula.ui.normalizeAmplitude
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AudioBlockTest {

    private lateinit var context: Context
    private lateinit var db: KapsulaDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var repo: VaultRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, KapsulaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        crypto = CryptoManager(context, useKeyStore = false)
        crypto.generateAndSaveNewMasterKey()
        repo = VaultRepository(context, crypto, db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun audioAttachmentCanBeRenamedAndNameSurvivesReload() = runBlocking {
        val noteId = repo.createNote(null, "Voice", "").id
        val att = repo.addAudioAttachment(noteId, byteArrayOf(1, 2, 3), "audio_1.m4a", "audio/mp4")
        assertEquals("audio_1.m4a", att.fileName)

        repo.renameAttachment(att.id, "Interview.m4a")

        val loaded = repo.getAttachmentsForNote(noteId)
        assertEquals(1, loaded.size)
        assertEquals("Interview.m4a", loaded[0].fileName)
    }

    @Test
    fun renameAttachmentWithBlankNameFallsBackToDefault() = runBlocking {
        val noteId = repo.createNote(null, "Voice", "").id
        val att = repo.addAudioAttachment(noteId, byteArrayOf(4, 5), "old.m4a", "audio/mp4")
        repo.renameAttachment(att.id, "   ")
        val loaded = repo.getAttachmentsForNote(noteId).first()
        assertEquals("audio.m4a", loaded.fileName)
    }

    @Test
    fun audioBytesRoundTripThroughAttachmentStore() = runBlocking {
        val noteId = repo.createNote(null, "Voice", "").id
        val payload = ByteArray(4096) { (it % 251).toByte() }
        val att = repo.addAudioAttachment(noteId, payload, "voice.m4a", "audio/mp4")
        val bytes = repo.loadAttachmentBytes(att.id)
        assertNotNull(bytes)
        assertTrue(bytes!!.contentEquals(payload))
    }

    @Test
    fun normalizeAmplitudeClampsToUnitRange() {
        assertEquals(0f, normalizeAmplitude(0))
        assertEquals(0f, normalizeAmplitude(-5))
        assertTrue(normalizeAmplitude(32767) <= 1f)
        assertTrue(normalizeAmplitude(100) > 0f)
        assertTrue(normalizeAmplitude(16384) >= normalizeAmplitude(100))
    }

    @Test
    fun formatAudioDurationFormatsMinutesAndSeconds() {
        assertEquals("0:00", formatAudioDuration(0))
        assertEquals("0:05", formatAudioDuration(5_000))
        assertEquals("0:59", formatAudioDuration(59_000))
        assertEquals("1:00", formatAudioDuration(60_000))
        assertEquals("12:34", formatAudioDuration(754_000))
        assertEquals("0:00", formatAudioDuration(-1))
    }
}
