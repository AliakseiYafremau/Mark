package tests.unit.application

import application.*
import io.mockk.*
import org.junit.Assert.*
import org.junit.Test

class ReminderNotificationPublisherTest {
    private val first = AppNotification("one", "Title", "Text", "chat-one")
    private val second = first.copy(id = "two", chatId = "chat-two")

    @Test
    fun acknowledgesOnlyShownNotificationsUsingInjectedInterface() {
        val queue = mockk<NotificationQueue>()
        val notifications = mockk<AppNotifications>()
        every { queue.pending() } returns listOf(first, second)
        every { queue.acknowledge(any()) } just runs
        every { notifications.show(first) } returns NotificationShowResult.SHOWN
        every { notifications.show(second) } returns NotificationShowResult.BLOCKED
        assertEquals(NotificationPublicationResult(1, 1), ReminderNotificationPublisher(queue, notifications).publishPending())
        verify(exactly = 1) { queue.acknowledge("one") }
        verify(exactly = 0) { queue.acknowledge("two") }
    }

    @Test
    fun showFailureKeepsEntryAndContinuesWithNextNotification() {
        val queue = mockk<NotificationQueue>()
        val notifications = mockk<AppNotifications>()
        every { queue.pending() } returns listOf(first, second)
        every { queue.acknowledge(any()) } just runs
        every { notifications.show(first) } throws IllegalStateException("OS error")
        every { notifications.show(second) } returns NotificationShowResult.SHOWN
        assertEquals(NotificationPublicationResult(1, 1), ReminderNotificationPublisher(queue, notifications).publishPending())
        verify(exactly = 0) { queue.acknowledge("one") }
        verify { queue.acknowledge("two") }
    }

    @Test
    fun acknowledgeFailureDefersEntryWithSameNotificationIdForRetry() {
        val queue = mockk<NotificationQueue>()
        val notifications = mockk<AppNotifications>()
        every { queue.pending() } returns listOf(first)
        every { queue.acknowledge("one") } throws IllegalStateException("disk full")
        every { notifications.show(first) } returns NotificationShowResult.SHOWN
        val publisher = ReminderNotificationPublisher(queue, notifications)
        assertEquals(NotificationPublicationResult(0, 1), publisher.publishPending())
        every { queue.acknowledge("one") } just runs
        assertEquals(NotificationPublicationResult(1, 0), publisher.publishPending())
        verify(exactly = 2) { notifications.show(first) }
    }

    @Test
    fun emptyQueueDoesNotCallPlatform() {
        val queue = mockk<NotificationQueue>()
        val notifications = mockk<AppNotifications>()
        every { queue.pending() } returns emptyList()
        assertEquals(NotificationPublicationResult(0, 0), ReminderNotificationPublisher(queue, notifications).publishPending())
        verify(exactly = 0) { notifications.show(any()) }
    }
    @Test(expected = IllegalStateException::class)
    fun queueReadFailurePropagatesForWorkerRetry() {
        val queue = mockk<NotificationQueue>()
        every { queue.pending() } throws IllegalStateException("database unavailable")
        ReminderNotificationPublisher(queue, mockk<AppNotifications>()).publishPending()
    }

}
