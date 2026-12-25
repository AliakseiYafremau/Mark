package application

import domain.Chat
import java.time.Instant

/** Atomically commits a still-active reminder occurrence, its chat and notification queue entry. */
interface ReminderDeliveryRepository {
    fun completeDelivery(noteId: String, reminderTime: Instant, chat: Chat, completedAt: Instant): Boolean
}

data class AppNotification(val id: String, val title: String, val text: String, val chatId: String)

enum class NotificationShowResult { SHOWN, BLOCKED }

/** Platform notification capability; independent from queue storage and LLM. */
interface AppNotifications {
    fun show(notification: AppNotification): NotificationShowResult
}

interface NotificationQueue {
    fun pending(): List<AppNotification>
    fun acknowledge(notificationId: String)
}

data class NotificationPublicationResult(val published: Int, val deferred: Int)

class ReminderNotificationPublisher(
    private val queue: NotificationQueue,
    private val notifications: AppNotifications,
    private val logger: AppLogger = NoOpAppLogger,
) {
    fun publishPending(): NotificationPublicationResult {
        var published = 0
        var deferred = 0
        queue.pending().forEach { notification ->
            try {
                when (notifications.show(notification)) {
                    NotificationShowResult.SHOWN -> {
                        queue.acknowledge(notification.id)
                        published++
                    }
                    NotificationShowResult.BLOCKED -> deferred++
                }
            } catch (error: Exception) {
                logger.warn("reminder.notification.failed", mapOf("notification_id" to notification.id, "error_type" to error.javaClass.simpleName))
                deferred++
            }
        }
        return NotificationPublicationResult(published, deferred)
    }
}
