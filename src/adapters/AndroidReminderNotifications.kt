package adapters

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import application.AppLogger
import application.NoOpAppLogger

class AndroidReminderNotifications(
    private val context: Context,
    private val chats: RoomBackedChatRepository,
    private val openChat: (String) -> PendingIntent,
    private val logger: AppLogger = NoOpAppLogger,
) {
    fun publishPending() {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Reminders", NotificationManager.IMPORTANCE_HIGH))
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        if (!manager.areNotificationsEnabled() || manager.getNotificationChannel(CHANNEL_ID).importance == NotificationManager.IMPORTANCE_NONE) return

        chats.pendingNotifications().forEach { chat ->
            val text = chat.messages.firstOrNull { it.role == domain.SpeakerRole.ASSISTANT }?.text ?: return@forEach
            val notification = Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(mark.mobile.R.drawable.ic_reminder_notification)
                .setContentTitle(chat.title)
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setContentIntent(openChat(chat.id))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build()
            try {
                // The chat id is also the notification tag: retrying replaces the same notification.
                manager.notify(chat.id, 0, notification)
            } catch (error: SecurityException) {
                logger.warn("reminder.notification.permission_denied", mapOf("chat_id" to chat.id))
                return
            }
            chats.notificationPosted(chat.id)
            logger.info("reminder.notification.posted", mapOf("chat_id" to chat.id))
        }
    }

    companion object {
        const val CHANNEL_ID = "reminders"
    }
}
