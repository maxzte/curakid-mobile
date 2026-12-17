@file:Suppress("ForbiddenImport")

package com.misterio.curakid.logging

import android.util.Log
import com.misterio.curakid.core.common.log.LogLevel
import com.misterio.curakid.core.common.log.LogSink
import timber.log.Timber

class TimberLogSink : LogSink {
    override fun log(level: LogLevel, tag: String, message: String, throwable: Throwable?) {
        val tree = Timber.tag(tag)
        when (level) {
            LogLevel.DEBUG -> tree.d(throwable, "%s", message)
            LogLevel.INFO -> tree.i(throwable, "%s", message)
            LogLevel.WARN -> tree.w(throwable, "%s", message)
            LogLevel.ERROR -> tree.e(throwable, "%s", message)
        }
    }
}

class ReleaseTree(
    private val recordException: (Throwable) -> Unit,
    private val logBreadcrumb: (String) -> Unit = {},
) : Timber.Tree() {

    public override fun isLoggable(tag: String?, priority: Int): Boolean {
        return priority >= Log.WARN
    }

    override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
        val label = if (tag.isNullOrBlank()) "App" else tag
        if (priority >= Log.WARN) {
            logBreadcrumb("$label: $message")
        }
        if (priority == Log.ERROR && t != null) {
            recordException(t)
        }
    }
}
