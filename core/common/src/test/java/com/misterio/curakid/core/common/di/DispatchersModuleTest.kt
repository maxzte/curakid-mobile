package com.misterio.curakid.core.common.di

import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertSame
import org.junit.Test

class DispatchersModuleTest {

    @Test
    fun `provides standard coroutine dispatchers`() {
        assertSame(Dispatchers.IO, DispatchersModule.provideIoDispatcher())
        assertSame(Dispatchers.Default, DispatchersModule.provideDefaultDispatcher())
        assertSame(Dispatchers.Main, DispatchersModule.provideMainDispatcher())
    }
}
