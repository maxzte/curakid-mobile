package com.misterio.curakid.logging

import android.util.Log
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseTreeTest {

    @Test
    fun `isLoggable drops verbose debug and info but allows warn and error`() {
        val tree = ReleaseTree(recordException = {})

        assertFalse(tree.isLoggable("TAG", Log.VERBOSE))
        assertFalse(tree.isLoggable("TAG", Log.DEBUG))
        assertFalse(tree.isLoggable("TAG", Log.INFO))
        assertTrue(tree.isLoggable("TAG", Log.WARN))
        assertTrue(tree.isLoggable("TAG", Log.ERROR))
    }

    @Test
    fun `error with throwable forwards exception to crash reporter`() {
        val recorded = mutableListOf<Throwable>()
        val tree = ReleaseTree(recordException = { recorded.add(it) })
        val boom = IllegalStateException("crash")

        tree.e(boom, "failure")

        assertEquals(listOf(boom), recorded)
    }

    @Test
    fun `warn does not forward to crash reporter`() {
        val recorded = mutableListOf<Throwable>()
        val tree = ReleaseTree(recordException = { recorded.add(it) })

        tree.w(IllegalStateException("warn"), "minor")

        assertTrue(recorded.isEmpty())
    }
}
