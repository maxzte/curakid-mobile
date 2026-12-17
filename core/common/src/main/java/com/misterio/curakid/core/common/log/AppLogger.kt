package com.misterio.curakid.core.common.log

enum class LogLevel {
    DEBUG,
    INFO,
    WARN,
    ERROR
}

fun interface LogSink {
    fun log(level: LogLevel, tag: String, message: String, throwable: Throwable?)
}

/**
 * Library-agnostic logging facade. Modules depend only on AppLogger; the concrete
 * sink (e.g., Timber + Crashlytics) is installed once in Application.onCreate().
 */
object AppLogger {
    private val noOpSink = LogSink { _, _, _, _ -> }

    @Volatile
    private var sink: LogSink = noOpSink

    fun install(logSink: LogSink) {
        sink = logSink
    }

    fun reset() {
        sink = noOpSink
    }

    fun d(tag: String, message: String) {
        sink.log(LogLevel.DEBUG, tag, message, null)
    }

    fun i(tag: String, message: String) {
        sink.log(LogLevel.INFO, tag, message, null)
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        sink.log(LogLevel.WARN, tag, message, throwable)
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        sink.log(LogLevel.ERROR, tag, message, throwable)
    }
}
