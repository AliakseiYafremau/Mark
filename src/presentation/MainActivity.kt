package presentation

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import android.content.pm.ApplicationInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import app.AppBootstrap
import app.AppContainer
import app.defaultAppLogger
import application.LogLevel

class MainActivity : ComponentActivity() {
    private lateinit var container: AppContainer

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) app.NotificationWorker.enqueue(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container = ViewModelProvider(this, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ContainerViewModel(AppBootstrap(applicationContext, defaultAppLogger(resolveLogLevel())).createContainer()) as T
        })[ContainerViewModel::class.java].container

        app.ReminderWorker.schedule(applicationContext)
        app.NotificationWorker.schedule(applicationContext)
        openReminderChat(intent)
        requestNotificationPermission()
        setContent {
            MarkApp(
                shellViewModelFactory = ShellViewModelFactory(),
                chatViewModelFactory = ChatViewModelFactory(container),
                notesViewModelFactory = NotesViewModelFactory(container),
                settingsViewModelFactory = SettingsViewModelFactory(container),
            )
        }
    }

    override fun onResume() {
        super.onResume()
        app.ReminderAlarms.restore(applicationContext)
        if (Build.VERSION.SDK_INT < 31 || app.ReminderAlarms(applicationContext).canScheduleExactly()) return
        val preferences = getSharedPreferences("reminder_permission", MODE_PRIVATE)
        if (preferences.getBoolean("explained", false)) return
        preferences.edit().putBoolean("explained", true).apply()
        val strings = Strings(container.settingsService.load().locale)
        android.app.AlertDialog.Builder(this)
            .setTitle(strings.text("reminders.permission.title"))
            .setMessage(strings.text("reminders.permission.explanation"))
            .setPositiveButton(strings.text("reminders.permission.open")) { _, _ ->
                startActivity(Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    android.net.Uri.parse("package:$packageName")))
            }
            .setNegativeButton(strings.text("common.cancel"), null)
            .show()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openReminderChat(intent)
    }

    private fun openReminderChat(intent: Intent?) {
        val chatId = intent?.getStringExtra(ReminderChatNavigation.EXTRA_CHAT_ID)?.takeIf { it.isNotBlank() } ?: return
        if (container.assistantChatService.listChats().none { it.id == chatId }) return
        ViewModelProvider(this, ChatViewModelFactory(container))[ChatViewModel::class.java].selectChat(chatId)
        ViewModelProvider(this, ShellViewModelFactory())[ShellViewModel::class.java].apply {
            closeSettings()
            returnToChat()
        }
        intent.removeExtra(ReminderChatNavigation.EXTRA_CHAT_ID)
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val preferences = getSharedPreferences("notification_permission", MODE_PRIVATE)
        if (!preferences.getBoolean("requested", false)) {
            preferences.edit().putBoolean("requested", true).apply()
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun resolveLogLevel(): LogLevel {
        val isDebuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        return if (isDebuggable) LogLevel.DEBUG else LogLevel.WARN
    }

    private class ContainerViewModel(val container: AppContainer) : ViewModel() {
        override fun onCleared() = container.close()
    }

    private inner class ShellViewModelFactory : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            check(modelClass == ShellViewModel::class.java) {
                "Unsupported ViewModel class: ${modelClass.name}"
            }
            return ShellViewModel() as T
        }
    }
}
