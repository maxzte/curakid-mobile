package com.misterio.curakid.diagnostics

import android.os.StrictMode

object StrictModeConfigurator {

    fun configure(isDebug: Boolean) {
        configure(
            isDebug = isDebug,
            applyThreadPolicy = ::installDefaultThreadPolicy,
            applyVmPolicy = ::installDefaultVmPolicy,
        )
    }

    internal fun configure(
        isDebug: Boolean,
        applyThreadPolicy: () -> Unit,
        applyVmPolicy: () -> Unit,
    ) {
        if (!isDebug) return
        applyThreadPolicy()
        applyVmPolicy()
    }

    private fun installDefaultThreadPolicy() {
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectDiskWrites()
                .detectNetwork()
                .detectCustomSlowCalls()
                .penaltyLog()
                .build()
        )
    }

    private fun installDefaultVmPolicy() {
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectLeakedSqlLiteObjects()
                .detectLeakedClosableObjects()
                .detectLeakedRegistrationObjects()
                .detectActivityLeaks()
                .penaltyLog()
                .build()
        )
    }
}
