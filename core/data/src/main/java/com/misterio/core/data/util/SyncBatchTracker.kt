package com.misterio.core.data.util

import com.misterio.core.domain.model.DomainError
import com.misterio.core.domain.sync.SyncResult

/**
 * Aggregates per-item failures during a sync batch without non-null assertions.
 * Transient failures always take precedence over permanent ones so WorkManager can retry.
 */
class SyncBatchTracker {
    private var transientFailure: DomainError? = null
    private var permanentFailure: DomainError? = null

    fun recordFailure(throwable: Throwable) {
        val domainError = DomainError.fromThrowable(throwable)
        if (domainError.isTransient) {
            if (transientFailure == null) transientFailure = domainError
        } else {
            if (permanentFailure == null) permanentFailure = domainError
        }
    }

    fun toSyncResult(): SyncResult {
        return transientFailure?.let { SyncResult.TransientFailure(it) }
            ?: permanentFailure?.let { SyncResult.PermanentFailure(it) }
            ?: SyncResult.Success
    }
}
