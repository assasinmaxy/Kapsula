package app.kapsula.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import app.kapsula.R
import app.kapsula.data.repo.FolderItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class FolderPickerDialogTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun folder(
        id: String,
        name: String,
        parentId: String? = null,
        depth: Int = 0
    ) = FolderItem(
        id = id,
        parentId = parentId,
        name = name,
        depth = depth,
        createdAt = 1L,
        updatedAt = 1L
    )

    private fun scrollToFolderItem(tag: String) {
        composeRule.onNodeWithTag(tag)
            .performScrollTo()
    }

    @Test
    fun buildFolderPickerEntriesOrdersDepthFirstAlphabeticallyAndMarksDisabled() {
        val folders = listOf(
            folder("b", "Work", parentId = null, depth = 0),
            folder("a", "Archive", parentId = null, depth = 0),
            folder("b2", "Taxes", parentId = "b", depth = 1),
            folder("b1", "clients", parentId = "b", depth = 1),
            folder("b1a", "Contracts", parentId = "b1", depth = 2)
        )

        val entries = buildFolderPickerEntries(
            folders = folders,
            movingFolderIds = setOf("b1"),
            currentCommonFolderId = "a",
            hasCurrentCommonFolder = true,
            query = ""
        )

        assertEquals(listOf("a", "b", "b1", "b1a", "b2"), entries.map { it.folder.id })
        assertEquals(listOf(0, 0, 1, 2, 1), entries.map { it.depth })
        assertEquals(listOf(true, false, true, true, false), entries.map { it.disabled })
        assertFalse(isRootFolderDisabled(currentCommonFolderId = "a", hasCurrentCommonFolder = true))
        assertTrue(isRootFolderDisabled(currentCommonFolderId = null, hasCurrentCommonFolder = true))
    }

    @Test
    fun selectingRootInvokesOnSelectFolderWithNull() {
        val folders = listOf(folder("f1", "Work"))
        var selectedCalled = false
        var selectedTarget: String? = "sentinel"

        composeRule.setContent {
            KapsulaTheme {
                FolderPickerDialog(
                    folders = folders,
                    onSelectFolder = {
                        selectedCalled = true
                        selectedTarget = it
                    },
                    onCreateFolder = { _, _ -> null },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag(FolderPickerTestTags.ROOT_ITEM)
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()

        assertTrue(selectedCalled)
        assertEquals(null, selectedTarget)
    }

    @Test
    fun selectingEnabledFolderInvokesOnSelectFolderWithFolderId() {
        val folders = listOf(
            folder("f1", "Personal"),
            folder("f2", "Work")
        )
        var selectedTarget: String? = null

        composeRule.setContent {
            KapsulaTheme {
                FolderPickerDialog(
                    folders = folders,
                    onSelectFolder = { selectedTarget = it },
                    onCreateFolder = { _, _ -> null },
                    onDismiss = {}
                )
            }
        }

        scrollToFolderItem(FolderPickerTestTags.folderItem("f2"))
        composeRule.onNodeWithTag(FolderPickerTestTags.folderItem("f2"))
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()

        assertEquals("f2", selectedTarget)
    }

    @Test
    fun searchNarrowsVisibleFoldersAndHidesNonMatchingRoot() {
        val folders = listOf(
            folder("f1", "Personal"),
            folder("f2", "Work"),
            folder("f3", "Workshop", parentId = "f2", depth = 1)
        )

        composeRule.setContent {
            KapsulaTheme {
                FolderPickerDialog(
                    folders = folders,
                    onSelectFolder = {},
                    onCreateFolder = { _, _ -> null },
                    onDismiss = {}
                )
            }
        }

        scrollToFolderItem(FolderPickerTestTags.ROOT_ITEM)
        composeRule.onNodeWithTag(FolderPickerTestTags.ROOT_ITEM).assertIsDisplayed()
        scrollToFolderItem(FolderPickerTestTags.folderItem("f1"))
        composeRule.onNodeWithTag(FolderPickerTestTags.folderItem("f1")).assertIsDisplayed()
        scrollToFolderItem(FolderPickerTestTags.folderItem("f2"))
        composeRule.onNodeWithTag(FolderPickerTestTags.folderItem("f2")).assertIsDisplayed()
        scrollToFolderItem(FolderPickerTestTags.folderItem("f3"))
        composeRule.onNodeWithTag(FolderPickerTestTags.folderItem("f3")).assertIsDisplayed()

        composeRule.onNodeWithTag(FolderPickerTestTags.SEARCH_TOGGLE).performClick()
        composeRule.onNodeWithTag(FolderPickerTestTags.SEARCH_INPUT)
            .performTextInput("work")

        composeRule.onNodeWithTag(FolderPickerTestTags.ROOT_ITEM).assertDoesNotExist()
        composeRule.onNodeWithTag(FolderPickerTestTags.folderItem("f1")).assertDoesNotExist()
        scrollToFolderItem(FolderPickerTestTags.folderItem("f2"))
        composeRule.onNodeWithTag(FolderPickerTestTags.folderItem("f2")).assertIsDisplayed()
        scrollToFolderItem(FolderPickerTestTags.folderItem("f3"))
        composeRule.onNodeWithTag(FolderPickerTestTags.folderItem("f3")).assertIsDisplayed()
    }

    @Test
    fun movingFolderAndDescendantsAreDisabledAndClickingDoesNotSelect() {
        val folders = listOf(
            folder("f1", "Moving Parent"),
            folder("f1_child", "Child Folder", parentId = "f1", depth = 1),
            folder("f1_grandchild", "Grandchild Folder", parentId = "f1_child", depth = 2),
            folder("f2", "Target Folder")
        )
        var selectedCount = 0

        composeRule.setContent {
            KapsulaTheme {
                FolderPickerDialog(
                    folders = folders,
                    movingFolderIds = setOf("f1"),
                    onSelectFolder = { selectedCount++ },
                    onCreateFolder = { _, _ -> null },
                    onDismiss = {}
                )
            }
        }

        scrollToFolderItem(FolderPickerTestTags.folderItem("f1"))
        composeRule.onNodeWithTag(FolderPickerTestTags.folderItem("f1"))
            .assertIsNotEnabled()
            .performClick()
        scrollToFolderItem(FolderPickerTestTags.folderItem("f1_child"))
        composeRule.onNodeWithTag(FolderPickerTestTags.folderItem("f1_child"))
            .assertIsNotEnabled()
            .performClick()
        scrollToFolderItem(FolderPickerTestTags.folderItem("f1_grandchild"))
        composeRule.onNodeWithTag(FolderPickerTestTags.folderItem("f1_grandchild"))
            .assertIsNotEnabled()
            .performClick()
        scrollToFolderItem(FolderPickerTestTags.folderItem("f2"))
        composeRule.onNodeWithTag(FolderPickerTestTags.folderItem("f2"))
            .assertIsEnabled()

        assertEquals(0, selectedCount)
    }

    @Test
    fun currentCommonFolderDisablesMatchingFolder() {
        val folders = listOf(
            folder("f1", "Inbox"),
            folder("f2", "Archive")
        )
        var selectedCount = 0

        composeRule.setContent {
            KapsulaTheme {
                FolderPickerDialog(
                    folders = folders,
                    currentCommonFolderId = "f1",
                    hasCurrentCommonFolder = true,
                    onSelectFolder = { selectedCount++ },
                    onCreateFolder = { _, _ -> null },
                    onDismiss = {}
                )
            }
        }

        scrollToFolderItem(FolderPickerTestTags.ROOT_ITEM)
        composeRule.onNodeWithTag(FolderPickerTestTags.ROOT_ITEM).assertIsEnabled()
        scrollToFolderItem(FolderPickerTestTags.folderItem("f1"))
        composeRule.onNodeWithTag(FolderPickerTestTags.folderItem("f1"))
            .assertIsNotEnabled()
            .performClick()
        scrollToFolderItem(FolderPickerTestTags.folderItem("f2"))
        composeRule.onNodeWithTag(FolderPickerTestTags.folderItem("f2")).assertIsEnabled()

        assertEquals(0, selectedCount)
    }

    @Test
    fun currentCommonFolderNullDisablesRootItem() {
        val folders = listOf(folder("f1", "Inbox"))
        var selectedCount = 0

        composeRule.setContent {
            KapsulaTheme {
                FolderPickerDialog(
                    folders = folders,
                    currentCommonFolderId = null,
                    hasCurrentCommonFolder = true,
                    onSelectFolder = { selectedCount++ },
                    onCreateFolder = { _, _ -> null },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag(FolderPickerTestTags.ROOT_ITEM)
            .assertIsNotEnabled()
            .performClick()
        composeRule.onNodeWithTag(FolderPickerTestTags.folderItem("f1")).assertIsEnabled()

        assertEquals(0, selectedCount)
    }

    @Test
    fun creatingNewFolderInvokesOnCreateFolderAndSelectsCreatedId() {
        var createdParentId: String? = "sentinel"
        var createdName: String? = null
        var selectedTarget: String? = null

        composeRule.setContent {
            KapsulaTheme {
                FolderPickerDialog(
                    folders = listOf(folder("f1", "Existing")),
                    onSelectFolder = { selectedTarget = it },
                    onCreateFolder = { parentId, name ->
                        createdParentId = parentId
                        createdName = name
                        folder(id = "created_123", name = name, parentId = parentId)
                    },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag(FolderPickerTestTags.NEW_FOLDER_BUTTON).performClick()
        composeRule.onNodeWithTag(FolderPickerTestTags.NEW_FOLDER_INPUT)
            .performTextInput("  New Destination  ")
        composeRule.onNodeWithTag(FolderPickerTestTags.NEW_FOLDER_CONFIRM).performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            selectedTarget != null
        }

        assertEquals(null, createdParentId)
        assertEquals("New Destination", createdName)
        assertEquals("created_123", selectedTarget)
    }

    @Test
    @Config(sdk = [34], qualifiers = "ru")
    fun russianLocaleDisplaysTranslatedTitleAndRootLabel() {
        composeRule.setContent {
            KapsulaTheme {
                FolderPickerDialog(
                    folders = listOf(folder("f1", "\u0420\u0430\u0431\u043e\u0442\u0430")),
                    onSelectFolder = {},
                    onCreateFolder = { _, _ -> null },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.move_to_folder_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.folder_picker_root)).assertIsDisplayed()
    }
}
