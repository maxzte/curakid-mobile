package com.misterio.curakid.logging

import android.util.Log
import com.misterio.curakid.core.common.log.LogLevel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import timber.log.Timber

class TimberLogSinkTest {

    private data class RecordedLog(
        val priority: Int,
        val tag: String?,
        val message: String,
        val throwable: Throwable?,
    )

    private val logs = mutableListOf<RecordedLog>()
    private val sink = TimberLogSink()

    @Before
    fun setup() {
        Timber.uprootAll()
        logs.clear()
        Timber.plant(
            object : Timber.Tree() {
                override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                    logs.add(RecordedLog(priority, tag, message, t))
                }
            }
        )
    }

    @After
    fun tearDown() {
        Timber.uprootAll()
    }

    @Test
    fun `forwards all log levels with tag message and throwable`() {
        val error = IllegalStateException("boom")

        sink.log(LogLevel.DEBUG, "TagD", "debug 100%", null)
        sink.log(LogLevel.INFO, "TagI", "info", null)
        sink.log(LogLevel.WARN, "TagW", "warn", null)
        sink.log(LogLevel.ERROR, "TagE", "error", error)

        assertEquals(
            listOf(
                RecordedLog(Log.DEBUG, "TagD", "debug 100%", null),
                RecordedLog(Log.INFO, "TagI", "info", null),
                RecordedLog(Log.WARN, "TagW", "warn", null),
            ),
            logs.take(3),
        )
        assertEquals(4, logs.size)
        assertEquals(Log.ERROR, logs[3].priority)
        assertEquals("TagE", logs[3].tag)
        assertTrue(logs[3].message.startsWith("error"))
        assertEquals(error, logs[3].throwable)
    }
}
