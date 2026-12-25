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

class AndroidAppNotifications(
    private val context: Context,
    private val openChat: (String) -> PendingIntent,
    private val logger: AppLogger = NoOpAppLogger,
) : application.AppNotifications {
    override fun show(notification: application.AppNotification): application.NotificationShowResult {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Reminders", NotificationManager.IMPORTANCE_HIGH))
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return application.NotificationShowResult.BLOCKED
        if (!manager.areNotificationsEnabled() || manager.getNotificationChannel(CHANNEL_ID).importance == NotificationManager.IMPORTANCE_NONE) return application.NotificationShowResult.BLOCKED

        val androidNotification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(mark.mobile.R.drawable.ic_reminder_notification)
            .setContentTitle(notification.title)
            .setContentText(notification.text)
            .setStyle(Notification.BigTextStyle().bigText(notification.text))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(openChat(notification.chatId))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        try {
            // The chat id is also the notification tag: retrying replaces the same notification.
            manager.notify(notification.id, 0, androidNotification)
        } catch (error: SecurityException) {
            logger.warn("reminder.notification.permission_denied", mapOf("notification_id" to notification.id))
            return application.NotificationShowResult.BLOCKED
        }
        logger.info("reminder.notification.posted", mapOf("notification_id" to notification.id))
        return application.NotificationShowResult.SHOWN
    }

    companion object {
        const val CHANNEL_ID = "reminders"
    }
}
