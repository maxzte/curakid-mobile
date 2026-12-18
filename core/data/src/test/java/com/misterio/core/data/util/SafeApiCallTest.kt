package com.misterio.core.data.util

import com.misterio.core.domain.model.DomainError
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.BufferedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.net.SocketTimeoutException

class SafeApiCallTest {

    @Test
    fun `returns success when response is 200 with body`() = runTest {
        val result = safeApiCall { Response.success("ok") }
        assertEquals("ok", result.getOrNull())
    }

    @Test
    fun `returns Unit when response is 204 with null body`() = runTest {
        val result = safeApiCall<Unit> { Response.success(204, null as Unit?) }
        assertTrue(result.isSuccess)
    }

    @Test
    fun `returns UnknownError when response is 200 with null body`() = runTest {
        val result = safeApiCall<String> { Response.success<String>(200, null) }
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is DomainError.UnknownError)
    }

    @Test
    fun `returns UnknownError when non-Unit endpoint receives 204 with null body`() = runTest {
        val result = safeApiCall<String> { Response.success<String>(204, null) }
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is DomainError.UnknownError)
    }

    @Test
    fun `returns Unit when Unit endpoint receives 200 with null body`() = runTest {
        val result = safeApiCall<Unit> { Response.success(200, null as Unit?) }
        assertTrue(result.isSuccess)
    }

    @Test
    fun `maps 429 to transient RateLimitError`() = runTest {
        val errorBody = """{"message":"slow down"}""".toResponseBody("application/json".toMediaType())
        val result = safeApiCall<String> { Response.error(429, errorBody) }
        val error = result.exceptionOrNull()
        assertTrue(error is DomainError.RateLimitError)
        assertTrue((error as DomainError).isTransient)
    }

    @Test
    fun `maps SocketTimeoutException to transient ServerUnreachableError`() = runTest {
        val result = safeApiCall<String> { throw SocketTimeoutException("timeout") }
        val error = result.exceptionOrNull()
        assertTrue(error is DomainError.ServerUnreachableError)
        assertTrue((error as DomainError).isTransient)
    }

    @Test
    fun `maps HTTP status even when reading errorBody throws IllegalStateException`() = runTest {
        val throwingBody = object : ResponseBody() {
            override fun contentType(): MediaType? = null
            override fun contentLength(): Long = -1L
            override fun source(): BufferedSource = throw IllegalStateException("closed")
        }
        val result = safeApiCall<String> { Response.error(401, throwingBody) }
        val error = result.exceptionOrNull()
        assertTrue(error is DomainError.AuthenticationError)
    }
}
