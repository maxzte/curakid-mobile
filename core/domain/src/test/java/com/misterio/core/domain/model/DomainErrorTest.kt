package com.misterio.core.domain.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainErrorTest {

    @Test
    fun `transient errors return true for isTransient`() {
        assertTrue(DomainError.NetworkError().isTransient)
        assertTrue(DomainError.ServerUnreachableError().isTransient)
        assertTrue(DomainError.ServerError().isTransient)
        assertTrue(DomainError.RateLimitError().isTransient)
    }

    @Test
    fun `permanent errors return false for isTransient`() {
        assertFalse(DomainError.AuthenticationError().isTransient)
        assertFalse(DomainError.NotFoundError().isTransient)
        assertFalse(DomainError.BadRequestError().isTransient)
        assertFalse(DomainError.ForbiddenError().isTransient)
        assertFalse(DomainError.ConflictError().isTransient)
        assertFalse(DomainError.UnknownError().isTransient)
    }
}
