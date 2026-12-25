package presentation

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri

object ReminderChatNavigation {
    const val EXTRA_CHAT_ID = "reminder_chat_id"

    fun intent(context: Context, chatId: String): Intent = Intent(context, MainActivity::class.java).apply {
        data = Uri.Builder().scheme("mark").authority("reminder").appendPath(chatId).build()
        putExtra(EXTRA_CHAT_ID, chatId)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }

    fun pendingIntent(context: Context, chatId: String): PendingIntent = PendingIntent.getActivity(
        context, 0, intent(context, chatId), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
