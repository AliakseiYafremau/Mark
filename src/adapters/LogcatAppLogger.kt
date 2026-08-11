package adapters

import application.AppLogger
import application.LogLevel

class LogcatAppLogger(
    private val minLevel: LogLevel,
    private val tag: String = DEFAULT_TAG,
) : AppLogger {
    override fun log(level: LogLevel, event: String, metadata: Map<String, String>, error: Throwable?) {
        if (level.ordinal < minLevel.ordinal) {
            return
        }

        val message = buildMessage(event, metadata, error)
        val androidLog = runCatching { Class.forName("android.util.Log") }.getOrNull()
        if (androidLog == null) {
            println("$tag ${level.name} $message")
            return
        }

        val methodName = when (level) {
            LogLevel.DEBUG -> "d"
            LogLevel.INFO -> "i"
            LogLevel.WARN -> "w"
            LogLevel.ERROR -> "e"
        }
        val method = androidLog.methods.firstOrNull { candidate ->
            candidate.name == methodName &&
                candidate.parameterTypes.contentEquals(
                    arrayOf(String::class.java, String::class.java),
                )
        }

        if (method == null) {
            println("$tag ${level.name} $message")
            return
        }

        runCatching { method.invoke(null, tag, message) }
            .onFailure { println("$tag ${level.name} $message") }
    }

    private fun buildMessage(event: String, metadata: Map<String, String>, error: Throwable?): String {
        val fields = buildList {
            add("event=$event")
            metadata.toSortedMap().forEach { (key, value) -> add("$key=$value") }
            error?.let { add("error=${it::class.simpleName}:${it.message.orEmpty()}") }
        }
        return fields.joinToString(" ")
    }

    private companion object {
        const val DEFAULT_TAG = "MarkApp"
    }
}
