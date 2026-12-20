package app.kapsula.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import app.kapsula.R
import app.kapsula.data.repo.TemplateItem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class NoteTemplatesUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun templatePickerShowsEmptyStateWhenNoTemplatesExist() {
        composeRule.setContent {
            KapsulaTheme {
                TemplatePickerDialog(
                    templates = emptyList(),
                    onDismiss = {},
                    onSelectTemplate = {},
                    onDeleteTemplate = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.templates_empty_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.templates_empty_subtitle)).assertIsDisplayed()
    }

    @Test
    fun templatePickerFiltersSelectsAndDeletesTemplates() {
        val templates = listOf(
            TemplateItem("t1", "Meeting Notes", "Meeting {{date}}", "Agenda", 1L, 1L),
            TemplateItem("t2", "Shopping List", "", "- [ ] Milk", 2L, 2L)
        )
        var selected: TemplateItem? = null
        var deleted: TemplateItem? = null

        composeRule.setContent {
            KapsulaTheme {
                TemplatePickerDialog(
                    templates = templates,
                    onDismiss = {},
                    onSelectTemplate = { selected = it },
                    onDeleteTemplate = { deleted = it }
                )
            }
        }

        composeRule.onNodeWithText("Meeting Notes").assertIsDisplayed()
        composeRule.onNodeWithText("Shopping List").assertIsDisplayed()

        composeRule.onNodeWithText(context.getString(R.string.template_search_placeholder))
            .performTextInput("Shopping")
        composeRule.onNodeWithText("Shopping List").assertIsDisplayed()
        composeRule.onNodeWithText("Meeting Notes").assertDoesNotExist()

        composeRule.onNodeWithContentDescription(context.getString(R.string.delete_template)).performClick()
        assertEquals("t2", deleted?.id)

        composeRule.onNodeWithText("Shopping List").performClick()
        assertEquals("t2", selected?.id)
    }

    @Test
    fun createFromTemplateDialogPrefillsTitleAndSubmits() {
        val template = TemplateItem("t1", "Standup", "Daily Standup", "Notes", 1L, 1L)
        var confirmedTitle: String? = null

        composeRule.setContent {
            KapsulaTheme {
                CreateFromTemplateDialog(
                    template = template,
                    onDismiss = {},
                    onConfirm = { confirmedTitle = it }
                )
            }
        }

        composeRule.onNodeWithText("Daily Standup").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.create)).performClick()
        assertEquals("Daily Standup", confirmedTitle)
    }

    @Test
    fun saveAsTemplateDialogRequiresNonEmptyName() {
        var savedName: String? = null
        var savedPattern: String? = null

        composeRule.setContent {
            KapsulaTheme {
                SaveAsTemplateDialog(
                    initialName = "My Note",
                    initialTitlePattern = "My Note {{date}}",
                    onDismiss = {},
                    onConfirm = { name, pattern ->
                        savedName = name
                        savedPattern = pattern
                    }
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.save)).assertIsEnabled()
        composeRule.onNodeWithText("My Note").performTextClearance()
        composeRule.onNodeWithText(context.getString(R.string.save)).assertIsNotEnabled()

        composeRule.onNodeWithText(context.getString(R.string.template_name_label))
            .performTextInput("Project Template")
        composeRule.onNodeWithText(context.getString(R.string.save)).assertIsEnabled().performClick()
        assertEquals("Project Template", savedName)
        assertEquals("My Note {{date}}", savedPattern)
    }
}
