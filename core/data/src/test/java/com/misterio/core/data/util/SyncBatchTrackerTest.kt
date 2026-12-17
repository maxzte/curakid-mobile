package com.misterio.core.data.util

import com.misterio.core.domain.model.DomainError
import com.misterio.core.domain.sync.SyncResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncBatchTrackerTest {

    @Test
    fun `empty tracker returns Success`() {
        val tracker = SyncBatchTracker()
        assertEquals(SyncResult.Success, tracker.toSyncResult())
    }

    @Test
    fun `transient errors produce TransientFailure`() {
        val errors = listOf(
            DomainError.NetworkError(),
            DomainError.ServerUnreachableError(),
            DomainError.ServerError(),
            DomainError.RateLimitError(),
        )
        errors.forEach { error ->
            val tracker = SyncBatchTracker()
            tracker.recordFailure(error)
            val result = tracker.toSyncResult()
            assertTrue("Expected TransientFailure for $error", result is SyncResult.TransientFailure)
        }
    }

    @Test
    fun `permanent error produces PermanentFailure`() {
        val tracker = SyncBatchTracker()
        tracker.recordFailure(DomainError.BadRequestError("invalid"))
        assertTrue(tracker.toSyncResult() is SyncResult.PermanentFailure)
    }

    @Test
    fun `TransientFailure takes precedence over PermanentFailure regardless of order`() {
        val tracker = SyncBatchTracker()
        tracker.recordFailure(DomainError.BadRequestError())
        tracker.recordFailure(DomainError.ServerUnreachableError())
        assertTrue(tracker.toSyncResult() is SyncResult.TransientFailure)
    }

    @Test
    fun `TransientFailure takes precedence when recorded before PermanentFailure`() {
        val tracker = SyncBatchTracker()
        tracker.recordFailure(DomainError.RateLimitError())
        tracker.recordFailure(DomainError.BadRequestError())
        assertTrue(tracker.toSyncResult() is SyncResult.TransientFailure)
    }
}
