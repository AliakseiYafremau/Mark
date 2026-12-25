package tests.integration

import adapters.AndroidAppNotifications
import adapters.MarkDatabase
import adapters.RoomBackedChatRepository
import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import domain.Chat
import domain.Message
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import presentation.ReminderChatNavigation
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ReminderNotificationTest {
    private lateinit var context: Context
    private lateinit var database: MarkDatabase
    private lateinit var chats: RoomBackedChatRepository
    private lateinit var manager: NotificationManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase("notification-test.db")
        database = MarkDatabase.create(context, "notification-test.db")
        chats = RoomBackedChatRepository(database.chatDao())
        manager = context.getSystemService(NotificationManager::class.java)
        shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase("notification-test.db")
    }

    private fun saveReminder(id: String) {
        val now = Instant.parse("2026-12-26T09:00:00Z")
        val chat = Chat.createReminderStartedChat(id, "Dentist $id", "note-$id", now)
        chat.addMessage(Message.assistantPlainText("message-$id", "Time to call the dentist $id", now))
        chats.save(chat)
        database.chatDao().enqueueNotification(adapters.PendingReminderNotification(chat.id))
    }

    private fun publish() = application.ReminderNotificationPublisher(
        adapters.RoomNotificationQueue(database.chatDao()),
        AndroidAppNotifications(context, { ReminderChatNavigation.pendingIntent(context, it) }),
    ).publishPending()

    @Test
    fun postsDistinctNotificationsWithAssistantTextAndImmutableChatIntentsOnlyOnce() {
        saveReminder("one")
        saveReminder("two")
        publish()
        val notifications = manager.activeNotifications.associateBy { it.tag }
        assertEquals(setOf("one", "two"), notifications.keys)
        notifications.forEach { (id, posted) ->
            val notification = posted.notification
            assertEquals("Dentist $id", notification.extras.getString(Notification.EXTRA_TITLE))
            assertEquals("Time to call the dentist $id", notification.extras.getString(Notification.EXTRA_BIG_TEXT))
            assertEquals(AndroidAppNotifications.CHANNEL_ID, notification.channelId)
            assertTrue(notification.flags and Notification.FLAG_AUTO_CANCEL != 0)
            val intent = shadowOf(notification.contentIntent).savedIntent
            assertEquals(id, intent.getStringExtra(ReminderChatNavigation.EXTRA_CHAT_ID))
            assertEquals("presentation.MainActivity", intent.component!!.className)
            assertTrue(shadowOf(notification.contentIntent).isImmutable)
        }
        assertNotEquals(notifications["one"]!!.notification.contentIntent, notifications["two"]!!.notification.contentIntent)
        assertTrue(adapters.RoomNotificationQueue(database.chatDao()).pending().isEmpty())
        manager.cancelAll()
        chats.save(chats.list().first())
        publish()
        assertTrue(manager.activeNotifications.isEmpty())
    }

    @Test
    fun deniedPermissionKeepsQueueAcrossDatabaseReopenAndGrantPublishesIt() {
        saveReminder("one")
        shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        publish()
        assertTrue(manager.activeNotifications.isEmpty())
        database.close()
        database = MarkDatabase.create(context, "notification-test.db")
        chats = RoomBackedChatRepository(database.chatDao())
        assertEquals("one", adapters.RoomNotificationQueue(database.chatDao()).pending().single().id)
        shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        publish()
        assertEquals(1, manager.activeNotifications.size)
        assertTrue(adapters.RoomNotificationQueue(database.chatDao()).pending().isEmpty())
    }

    @Test
    @Config(sdk = [26])
    fun androidEightPostsWithoutRuntimeNotificationPermission() {
        saveReminder("one")
        publish()
        assertEquals(1, manager.activeNotifications.size)
        assertTrue(adapters.RoomNotificationQueue(database.chatDao()).pending().isEmpty())
    }

    @Test
    fun blockedChannelKeepsNotificationPendingAndUserChatsDoNotEnterQueue() {
        manager.createNotificationChannel(android.app.NotificationChannel(AndroidAppNotifications.CHANNEL_ID, "Reminders", NotificationManager.IMPORTANCE_HIGH))
        val channel = manager.getNotificationChannel(AndroidAppNotifications.CHANNEL_ID)
        channel.importance = NotificationManager.IMPORTANCE_NONE
        manager.createNotificationChannel(channel)
        saveReminder("one")
        chats.save(Chat.createUserStartedChat("user", "User chat", Instant.now()))
        publish()
        assertTrue(manager.activeNotifications.isEmpty())
        assertEquals(listOf("one"), adapters.RoomNotificationQueue(database.chatDao()).pending().map { it.id })
    }
}
