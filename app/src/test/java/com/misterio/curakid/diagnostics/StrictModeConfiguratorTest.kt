package com.misterio.curakid.diagnostics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StrictModeConfiguratorTest {

    @Test
    fun `configure invokes thread and vm policy installers when isDebug is true`() {
        var threadPolicyApplied = false
        var vmPolicyApplied = false

        StrictModeConfigurator.configure(
            isDebug = true,
            applyThreadPolicy = { threadPolicyApplied = true },
            applyVmPolicy = { vmPolicyApplied = true },
        )

        assertTrue(threadPolicyApplied)
        assertTrue(vmPolicyApplied)
    }

    @Test
    fun `configure does not invoke policy installers when isDebug is false`() {
        var threadPolicyApplied = false
        var vmPolicyApplied = false

        StrictModeConfigurator.configure(
            isDebug = false,
            applyThreadPolicy = { threadPolicyApplied = true },
            applyVmPolicy = { vmPolicyApplied = true },
        )

        assertFalse(threadPolicyApplied)
        assertFalse(vmPolicyApplied)
    }
}
