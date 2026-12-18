package com.misterio.core.data.util

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkRequest
import com.misterio.core.data.worker.SyncWorker
import com.misterio.core.domain.sync.SyncController
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SyncManager @Inject constructor(
    @param:ApplicationContext private val context: Context
) : SyncController {
    private val syncWorkInfos: Flow<List<WorkInfo>> = WorkManager.getInstance(context)
        .getWorkInfosForUniqueWorkFlow(SYNC_WORK_NAME)

    override val isSyncing: Flow<Boolean> = syncWorkInfos
        .map { workInfos ->
            workInfos.any { it.state == WorkInfo.State.RUNNING }
        }
        .distinctUntilChanged()

    override val hasPermanentSyncFailure: Flow<Boolean> = syncWorkInfos
        .map(::hasLatestPermanentFailure)
        .distinctUntilChanged()

    override fun triggerSync() {
        scheduleSync()
    }

    fun scheduleSync() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val syncRequest = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS
            )
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            SYNC_WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            syncRequest
        )
    }

    companion object {
        private const val SYNC_WORK_NAME = "data_sync_work"
    }
}

internal fun hasLatestPermanentFailure(workInfos: List<WorkInfo>): Boolean {
    val hasActiveWork = workInfos.any {
        it.state == WorkInfo.State.RUNNING ||
            it.state == WorkInfo.State.ENQUEUED ||
            it.state == WorkInfo.State.BLOCKED
    }
    if (hasActiveWork) return false

    val latestSucceeded = workInfos.lastOrNull { it.state == WorkInfo.State.SUCCEEDED }
        ?: return false
    return latestSucceeded.outputData.getInt(SyncWorker.KEY_PERMANENT_FAILURE_COUNT, 0) > 0
}
