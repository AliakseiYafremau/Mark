package tests.integration

import adapters.MarkDatabase
import adapters.RoomBackedSettingsRepository
import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import domain.AppLocale
import domain.AppSettings
import domain.AppTheme
import domain.LlmConfiguration
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import presentation.MainActivity

@RunWith(RobolectricTestRunner::class)
class ComposeMigrationTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var database: MarkDatabase
    private lateinit var settings: RoomBackedSettingsRepository
    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before
    fun launchApp() {
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(
            ApplicationProvider.getApplicationContext<Context>(),
            androidx.work.Configuration.Builder().setExecutor(java.util.concurrent.Executor { it.run() }).build(),
        )
        database = MarkDatabase.create(ApplicationProvider.getApplicationContext<Context>())
        settings = RoomBackedSettingsRepository(database.settingsDao())
        settings.save(AppSettings.create(LlmConfiguration.create("Preview", "", ""), AppTheme.LIGHT, AppLocale.ENGLISH))
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun closeApp() {
        if (::scenario.isInitialized) scenario.close()
        if (::database.isInitialized) database.close()
    }

    @Test
    fun launcherNavigatesDrawerNotesAndSettingsWithGlobalAppearance() {
        composeRule.onNodeWithTag("chat-surface").assertIsDisplayed()
        openDrawer()
        composeRule.onNodeWithTag("new-chat-action").assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitForDrawerClosed()
        composeRule.onNodeWithTag("chat-surface").assertIsDisplayed()

        composeRule.onNodeWithTag("open-settings").performClick()
        composeRule.onNodeWithTag("settings-dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("close-settings").performClick()
        composeRule.onNodeWithTag("chat-surface").assertIsDisplayed()

        composeRule.onNodeWithTag("open-notes").performClick()
        composeRule.onNodeWithTag("notes-surface").assertIsDisplayed()
        composeRule.onNodeWithTag("open-settings").performClick()
        composeRule.onNodeWithTag("settings-theme-selector").performClick()
        composeRule.onNodeWithText("Dark").performClick()
        composeRule.onNodeWithTag("settings-locale-selector").performClick()
        composeRule.onNodeWithText("Spanish").performClick()
        composeRule.onNodeWithText("Ajustes").assertIsDisplayed()
        composeRule.waitUntil(5_000) {
            settings.load().let { it.theme == AppTheme.DARK && it.locale == AppLocale.SPANISH }
        }
        composeRule.onNodeWithTag("close-settings").performClick()
        composeRule.onNodeWithTag("notes-surface").assertIsDisplayed()
        composeRule.onNodeWithTag("top-bar-title").assertTextContains("Notas")
        composeRule.onNodeWithTag("back-to-chat").performClick()
        composeRule.onNodeWithTag("chat-send-button").assertTextContains("Enviar")

        scenario.recreate()
        composeRule.onNodeWithTag("chat-send-button").assertTextContains("Enviar")
        composeRule.onNodeWithTag("open-settings").performClick()
        composeRule.onNodeWithTag("settings-theme-selector").assertTextContains("Oscuro")
        composeRule.onAllNodesWithTag("settings-model-selector").assertCountEquals(0)
        composeRule.onAllNodesWithTag("settings-api-key-input").assertCountEquals(0)
    }

    @Test
    fun notesCanBeCreatedEditedAndDeletedThroughComposeAndSurviveRecreation() {
        composeRule.onNodeWithTag("open-notes").performClick()
        composeRule.onNodeWithTag("notes-create-action").performClick()
        composeRule.onNodeWithTag("notes-text-input").performTextReplacement("Migration note")
        composeRule.onNodeWithTag("notes-tags-input").performTextReplacement("compose memory")
        composeRule.onNodeWithTag("notes-source-field").assertIsDisplayed()
        composeRule.onAllNodesWithText("Reminder").assertCountEquals(0)
        composeRule.onNodeWithTag("notes-save-action").performScrollTo().performClick()
        waitForNotesList()
        waitForText("Migration note")

        scenario.recreate()
        composeRule.onNodeWithTag("notes-surface").assertIsDisplayed()
        composeRule.onNodeWithText("Migration note").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("notes-text-input").performTextReplacement("Edited note")
        composeRule.onNodeWithTag("notes-save-action").performScrollTo().performClick()
        waitForNotesList()
        waitForText("Edited note")
        composeRule.onNodeWithText("Edited note").performClick()
        composeRule.onNodeWithTag("notes-delete-action").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("notes-delete-dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("dismiss-delete-note").performClick()
        composeRule.onNodeWithTag("notes-text-input").assertTextContains("Edited note")
        composeRule.onNodeWithTag("notes-delete-action").performScrollTo().performClick()
        composeRule.onNodeWithTag("confirm-delete-note").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("notes-empty-state").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("notes-empty-state").assertIsDisplayed()
    }

    @Test
    fun chatSendsThroughPreviewSwitchesThreadsAndRestoresHistory() {
        composeRule.onNodeWithTag("chat-composer-input").performTextReplacement("Hello migration")
        composeRule.onNodeWithTag("chat-send-button").performClick()
        waitForText("You said: Hello migration", substring = true)
        openDrawer()
        composeRule.onNodeWithTag("new-chat-action").assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitForDrawerClosed()
        composeRule.onNodeWithTag("chat-empty-state").assertIsDisplayed()
        openDrawer()
        selectMigrationChat()
        waitForText("You said: Hello migration", substring = true)

        scenario.recreate()
        openDrawer()
        selectMigrationChat()
        waitForText("You said: Hello migration", substring = true)
    }

    @Test
    fun drawerConfirmsChatDeletionAndRemovesHistoryFromRoom() {
        val repository = adapters.RoomBackedChatRepository(database.chatDao())
        val originalId = repository.list().single().id
        openDrawer()
        composeRule.onNodeWithTag("new-chat-action").performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitForDrawerClosed()
        val newId = repository.list().single { it.id != originalId }.id

        composeRule.onNodeWithTag("chat-composer-input").performTextReplacement("History to delete")
        composeRule.onNodeWithTag("chat-send-button").performClick()
        waitForText("You said: History to delete", substring = true)

        openDrawer()
        composeRule.onNodeWithTag("delete-chat-$newId").assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        composeRule.onNodeWithText("Cancel").performClick()
        org.junit.Assert.assertEquals(2, repository.get(newId)?.messages?.size)

        composeRule.onNodeWithTag("delete-chat-$newId").assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        composeRule.onNodeWithTag("confirm-delete-chat").performClick()
        composeRule.onNodeWithTag("chat-drawer-item-$newId").assertDoesNotExist()
        org.junit.Assert.assertNull(repository.get(newId))
        composeRule.onNodeWithTag("chat-drawer-item-$originalId").assertIsSelected()
        org.junit.Assert.assertEquals(originalId, repository.list().single().id)

        composeRule.onNodeWithTag("delete-chat-$originalId").assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        composeRule.onNodeWithTag("confirm-delete-chat").performClick()
        composeRule.onNodeWithTag("chat-drawer-item-$originalId").assertDoesNotExist()
        org.junit.Assert.assertNull(repository.get(originalId))
        org.junit.Assert.assertTrue(repository.list().single().messages.isEmpty())
    }

    private fun selectMigrationChat() {
        composeRule.onNode(
            hasText("Hello migration") and hasAnyAncestor(hasTestTag("chat-drawer")),
        ).performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitForDrawerClosed()
    }

    private fun waitForDrawerClosed() {
        composeRule.waitUntil(5_000) {
            composeRule.onNodeWithTag("chat-drawer").fetchSemanticsNode().boundsInRoot.right <= 0f
        }
    }

    private fun openDrawer() {
        composeRule.onNodeWithTag("open-chat-drawer").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onNodeWithTag("chat-drawer").fetchSemanticsNode().boundsInRoot.left >= 0f
        }
    }

    private fun waitForNotesList() {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("notes-list").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForText(text: String, substring: Boolean = false) {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(text, substring = substring).assertIsDisplayed()
    }
}
