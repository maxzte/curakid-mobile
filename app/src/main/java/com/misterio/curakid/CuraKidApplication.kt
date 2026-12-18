package com.misterio.curakid

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.misterio.curakid.core.common.log.AppLogger
import com.misterio.curakid.diagnostics.StrictModeConfigurator
import com.misterio.curakid.logging.ReleaseTree
import com.misterio.curakid.logging.TimberLogSink
import dagger.hilt.android.HiltAndroidApp
import timber.log.Timber
import javax.inject.Inject

@HiltAndroidApp
class CuraKidApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override fun onCreate() {
        super.onCreate()
        StrictModeConfigurator.configure(BuildConfig.DEBUG)
        val crashlytics = FirebaseCrashlytics.getInstance()
        crashlytics.setCrashlyticsCollectionEnabled(!BuildConfig.DEBUG)
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        } else {
            Timber.plant(
                ReleaseTree(
                    recordException = { throwable -> crashlytics.recordException(throwable) },
                    logBreadcrumb = { message -> crashlytics.log(message) },
                )
            )
        }
        AppLogger.install(TimberLogSink())
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
}
