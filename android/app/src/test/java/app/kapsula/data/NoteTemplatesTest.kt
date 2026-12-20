package app.kapsula.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.TemplateItem
import app.kapsula.data.repo.VaultRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoteTemplatesTest {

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

    private fun fixedMillis(year: Int, monthZeroBased: Int, day: Int, hour: Int, minute: Int): Long {
        return Calendar.getInstance(Locale.US).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun saveAndDeleteTemplateCrudAndEncryptionAtRest() = runBlocking {
        val created = repo.saveTemplate(
            name = "Meeting Notes",
            titlePattern = "Meeting {{date}}",
            content = "# {{title}}\n\nDate: {{date}} {{time}}\n\n- [ ] Action item"
        )
        assertEquals("Meeting Notes", created.name)
        assertEquals("Meeting {{date}}", created.titlePattern)

        // Verify stored Room row is encrypted, not plaintext.
        val rawEntity = db.dao().getTemplateById(created.id)
        assertNotNull(rawEntity)
        assertFalse(rawEntity!!.encryptedName.contains("Meeting Notes"))
        assertFalse(rawEntity.encryptedTitlePattern.contains("Meeting {{date}}"))
        assertFalse(rawEntity.encryptedContent.contains("Action item"))

        val listed = repo.observeTemplates().first()
        assertEquals(1, listed.size)
        assertEquals(created.id, listed[0].id)
        assertEquals("Meeting Notes", listed[0].name)

        val fetched = repo.getTemplate(created.id)
        assertNotNull(fetched)
        assertEquals(created.content, fetched!!.content)

        repo.deleteTemplate(created.id)
        assertNull(repo.getTemplate(created.id))
        assertTrue(repo.getAllTemplates().isEmpty())
    }

    @Test
    fun saveNoteAsTemplateCopiesContentAndTitle() = runBlocking {
        val note = repo.createNote(
            folderId = null,
            title = "Weekly Review",
            content = "## Wins\n\n- Shipped feature\n\n## Next\n\n- Plan sprint"
        )
        val template = repo.saveNoteAsTemplate(
            noteId = note.id,
            templateName = "Review Template",
            titlePattern = "Review {{date}}"
        )
        assertNotNull(template)
        assertEquals("Review Template", template!!.name)
        assertEquals("Review {{date}}", template.titlePattern)
        assertEquals(note.content, template.content)

        // Default name/pattern fallback to note title when omitted.
        val defaultTemplate = repo.saveNoteAsTemplate(noteId = note.id)
        assertNotNull(defaultTemplate)
        assertEquals("Weekly Review", defaultTemplate!!.name)
        assertEquals("Weekly Review", defaultTemplate.titlePattern)
    }

    @Test
    fun placeholderSubstitutionReplacesKnownAndKeepsUnknownIntact() {
        val now = fixedMillis(2026, Calendar.DECEMBER, 21, 9, 5)
        val input = "Title: {{title}}\nDate: {{date}}\nTime: {{time}}\nUnknown: {{author}} {{custom_1}}"
        val result = TemplatePlaceholders.substitute(
            input = input,
            title = "Project Kickoff",
            nowMillis = now,
            locale = Locale.US
        )
        assertEquals(
            "Title: Project Kickoff\nDate: 2026-12-21\nTime: 09:05\nUnknown: {{author}} {{custom_1}}",
            result
        )
    }

    @Test
    fun resolveDefaultTitleUsesPatternOrFallsBackToTemplateName() {
        val now = fixedMillis(2026, Calendar.DECEMBER, 21, 14, 30)
        assertEquals(
            "Standup 2026-12-21",
            TemplatePlaceholders.resolveDefaultTitle("Standup", "Standup {{date}}", now, Locale.US)
        )
        assertEquals(
            "Standup",
            TemplatePlaceholders.resolveDefaultTitle("Standup", "   ", now, Locale.US)
        )
        assertEquals(
            "Log 14:30 {{unknown}}",
            TemplatePlaceholders.resolveDefaultTitle("Log", "Log {{time}} {{unknown}}", now, Locale.US)
        )
    }

    @Test
    fun filterTemplatesMatchesNamePatternAndContentCaseInsensitively() {
        val t1 = TemplateItem("1", "Meeting Notes", "Sync {{date}}", "Agenda items", 1L, 1L)
        val t2 = TemplateItem("2", "Bug Report", "", "Steps to reproduce", 2L, 2L)
        val t3 = TemplateItem("3", "Checklist", "Tasks", "- [ ] Buy milk", 3L, 3L)
        val all = listOf(t1, t2, t3)

        assertEquals(all, TemplatePlaceholders.filterTemplates(all, ""))
        assertEquals(listOf(t1), TemplatePlaceholders.filterTemplates(all, "meeting"))
        assertEquals(listOf(t1), TemplatePlaceholders.filterTemplates(all, "sync"))
        assertEquals(listOf(t2), TemplatePlaceholders.filterTemplates(all, "REPRODUCE"))
        assertEquals(listOf(t3), TemplatePlaceholders.filterTemplates(all, "milk"))
        assertTrue(TemplatePlaceholders.filterTemplates(all, "nonexistent").isEmpty())
    }

    @Test
    fun createNoteFromTemplateSubstitutesPlaceholdersAndStoresEncryptedNote() = runBlocking {
        val folder = repo.createFolder(null, "Work")
        val template = repo.saveTemplate(
            name = "1-on-1",
            titlePattern = "1-on-1 {{date}}",
            content = "# {{title}}\n\nCreated {{date}} at {{time}}\nKeep: {{keep_me}}"
        )
        val now = fixedMillis(2026, Calendar.DECEMBER, 21, 16, 45)
        val expectedDate = TemplatePlaceholders.formatDate(now)
        val expectedTime = TemplatePlaceholders.formatTime(now)

        val created = repo.createNoteFromTemplate(
            folderId = folder.id,
            templateId = template.id,
            title = "Alice Sync",
            nowMillis = now
        )
        assertEquals(folder.id, created.folderId)
        assertEquals("Alice Sync", created.title)
        assertEquals(
            "# Alice Sync\n\nCreated $expectedDate at $expectedTime\nKeep: {{keep_me}}",
            created.content
        )

        val fetched = repo.getNote(created.id)
        assertNotNull(fetched)
        assertEquals(created.content, fetched!!.content)

        // Creating a second note with default title pattern resolves {{date}} and deduplicates title.
        val second = repo.createNoteFromTemplate(
            folderId = folder.id,
            templateId = template.id,
            title = null,
            nowMillis = now
        )
        assertEquals("1-on-1 $expectedDate", second.title)

        val third = repo.createNoteFromTemplate(
            folderId = folder.id,
            templateId = template.id,
            title = null,
            nowMillis = now
        )
        assertEquals("1-on-1 ${expectedDate}1", third.title)
    }

    @Test(expected = IllegalArgumentException::class)
    fun createNoteFromMissingTemplateThrows() = runBlocking {
        repo.createNoteFromTemplate(null, "missing-id", "Title")
        Unit
    }
}
