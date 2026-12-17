package com.misterio.curakid.core.common.log

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppLoggerTest {

    @After
    fun tearDown() {
        AppLogger.reset()
    }

    @Test
    fun `logs are forwarded to installed sink with expected level tag message and throwable`() {
        val recorded = mutableListOf<Triple<LogLevel, String, Pair<String, Throwable?>>>()
        AppLogger.install { level, tag, message, throwable ->
            recorded.add(Triple(level, tag, message to throwable))
        }

        val err = IllegalStateException("boom")
        AppLogger.d("TAG_D", "debug msg")
        AppLogger.i("TAG_I", "info msg")
        AppLogger.w("TAG_W", "warn msg")
        AppLogger.e("TAG_E", "error msg", err)

        assertEquals(4, recorded.size)
        assertEquals(LogLevel.DEBUG, recorded[0].first)
        assertEquals("TAG_D", recorded[0].second)
        assertEquals("debug msg", recorded[0].third.first)
        assertNull(recorded[0].third.second)

        assertEquals(LogLevel.INFO, recorded[1].first)
        assertEquals(LogLevel.WARN, recorded[2].first)
        assertEquals(LogLevel.ERROR, recorded[3].first)
        assertEquals("TAG_E", recorded[3].second)
        assertEquals("error msg", recorded[3].third.first)
        assertEquals(err, recorded[3].third.second)
    }

    @Test
    fun `reset restores no-op sink`() {
        var count = 0
        AppLogger.install { _, _, _, _ -> count++ }
        AppLogger.d("T", "before")
        AppLogger.reset()
        AppLogger.e("T", "after", RuntimeException("ignored"))

        assertEquals(1, count)
    }
}
