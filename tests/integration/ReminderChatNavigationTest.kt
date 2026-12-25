package tests.integration

import adapters.MarkDatabase
import adapters.RoomBackedChatRepository
import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import domain.Chat
import domain.Message
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import presentation.ChatViewModel
import presentation.MainActivity
import presentation.MainSurface
import presentation.ReminderChatNavigation
import presentation.ShellViewModel
import java.time.Instant
import java.util.concurrent.Executor

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [33])
class ReminderChatNavigationTest {
    @Test
    fun notificationSelectsChatOnColdLaunchAndNewIntentClosesOtherSurfaces() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("mark.db")
        WorkManagerTestInitHelper.initializeTestWorkManager(context,
            Configuration.Builder().setExecutor(Executor { it.run() }).build())
        val database = MarkDatabase.create(context)
        try {
            val chats = RoomBackedChatRepository(database.chatDao())
            val now = Instant.now()
            val first = Chat.createReminderStartedChat("one", "First reminder", "note-one", now.minusSeconds(60))
            first.addMessage(Message.assistantPlainText("message-one", "First reminder message", now.minusSeconds(60)))
            val second = Chat.createReminderStartedChat("two", "Second reminder", "note-two", now)
            second.addMessage(Message.assistantPlainText("message-two", "Second reminder message", now))
            chats.save(first)
            chats.save(second)
            // Default chat ordering selects the newer chat: the intent must override that selection.
            val controller = Robolectric.buildActivity(MainActivity::class.java, ReminderChatNavigation.intent(context, first.id)).setup().visible()
            try {
                val activity = controller.get()
                val chat = ViewModelProvider(activity)[ChatViewModel::class.java]
                val shell = ViewModelProvider(activity)[ShellViewModel::class.java]
                assertEquals(first.id, chat.uiState.value.selectedChatId)
                assertEquals("First reminder message", chat.uiState.value.transcript.single().text)
                shell.openNotes()
                shell.openSettings()
                controller.newIntent(ReminderChatNavigation.intent(context, second.id))
                assertEquals(second.id, chat.uiState.value.selectedChatId)
                assertEquals("Second reminder message", chat.uiState.value.transcript.single().text)
                assertEquals(MainSurface.CHAT, shell.uiState.value.selectedSurface)
                assertFalse(shell.uiState.value.isSettingsOpen)
                assertFalse(shell.uiState.value.isDrawerOpen)
                controller.newIntent(ReminderChatNavigation.intent(context, "missing"))
                assertEquals(second.id, chat.uiState.value.selectedChatId)
            } finally {
                val content = controller.get().findViewById<android.view.ViewGroup>(android.R.id.content)
                (content.getChildAt(0) as? androidx.compose.ui.platform.ComposeView)?.disposeComposition()
                content.removeAllViews()
                controller.pause().stop().destroy()
            }
        } finally {
            database.close()
            context.deleteDatabase("mark.db")
        }
    }
}
