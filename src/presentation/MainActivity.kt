package presentation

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container = AppBootstrap(
            context = applicationContext,
            logger = defaultAppLogger(resolveLogLevel()),
        ).createContainer()

        setContent {
            MarkApp(
                shellViewModelFactory = ShellViewModelFactory(),
                chatViewModelFactory = ChatViewModelFactory(container),
                notesViewModelFactory = NotesViewModelFactory(container),
                settingsViewModelFactory = SettingsViewModelFactory(container),
            )
        }
    }

    private fun resolveLogLevel(): LogLevel {
        val isDebuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        return if (isDebuggable) LogLevel.DEBUG else LogLevel.WARN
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
