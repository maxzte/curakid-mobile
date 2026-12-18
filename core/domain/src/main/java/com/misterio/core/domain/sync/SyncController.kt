package com.misterio.core.domain.sync

import kotlinx.coroutines.flow.Flow

interface SyncController {
    val isSyncing: Flow<Boolean>
    val hasPermanentSyncFailure: Flow<Boolean>
    fun triggerSync()
}
