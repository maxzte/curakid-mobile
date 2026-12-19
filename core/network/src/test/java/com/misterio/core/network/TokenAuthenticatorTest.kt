package com.misterio.core.network

import com.misterio.core.network.api.AuthApi
import com.misterio.core.network.dto.AuthResponse
import com.misterio.core.network.dto.RefreshTokenRequest
import com.misterio.curakid.core.common.TokenManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import java.io.IOException
import java.security.ProviderException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import retrofit2.Response as RetrofitResponse

@OptIn(ExperimentalCoroutinesApi::class)
class TokenAuthenticatorTest {

    private val tokenManager: TokenManager = mockk(relaxed = true)
    private val authApi: AuthApi = mockk()
    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = CoroutineScope(testDispatcher)
    private lateinit var authenticator: TokenAuthenticator

    @Before
    fun setup() {
        authenticator = TokenAuthenticator(tokenManager, authApi, testScope)
    }

    @Test
    fun `authenticate returns null when too many retries`() {
        val request = Request.Builder().url("http://test.com").build()
        val priorResponse = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(401)
            .message("Unauthorized")
            .build()
        val response = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(401)
            .message("Unauthorized")
            .priorResponse(priorResponse)
            .build()

        val result = authenticator.authenticate(null, response)

        assertNull(result)
    }

    @Test
    fun `authenticate returns null when no refresh token`() {
        val request = Request.Builder().url("http://test.com").build()
        val response = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(401)
            .message("Unauthorized")
            .build()
        every { tokenManager.currentRefreshToken } returns null

        val result = authenticator.authenticate(null, response)

        assertNull(result)
    }

    @Test
    fun `authenticate refreshes token and returns new request`() = runTest(testDispatcher) {
        val request = Request.Builder()
            .url("http://test.com")
            .header("Authorization", "Bearer old-token")
            .build()
        val response = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(401)
            .message("Unauthorized")
            .build()

        every { tokenManager.currentToken } returns "old-token"
        every { tokenManager.currentRefreshToken } returns "refresh-token"
        
        val newTokenResponse = AuthResponse(accessToken = "new-token", refreshToken = "new-refresh-token", onboardingCompleted = true)
        coEvery { authApi.refresh(RefreshTokenRequest("refresh-token")) } returns RetrofitResponse.success(newTokenResponse)

        val result = authenticator.authenticate(null, response)

        coVerify { tokenManager.save("new-token", "new-refresh-token") }
        assertEquals("Bearer new-token", result?.header("Authorization"))
    }

    @Test
    fun `authenticate uses existing token if already refreshed by another thread`() {
        val request = Request.Builder()
            .url("http://test.com")
            .header("Authorization", "Bearer old-token")
            .build()
        val response = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(401)
            .message("Unauthorized")
            .build()

        every { tokenManager.currentToken } returns "new-token-from-elsewhere"
        every { tokenManager.currentRefreshToken } returns "refresh-token"

        val result = authenticator.authenticate(null, response)

        assertEquals("Bearer new-token-from-elsewhere", result?.header("Authorization"))
        coVerify(exactly = 0) { authApi.refresh(any()) }
    }

    @Test
    fun `authenticate clears tokens on critical refresh failure`() = runTest(testDispatcher) {
        val request = Request.Builder()
            .url("http://test.com")
            .header("Authorization", "Bearer old-token")
            .build()
        val response = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(401)
            .message("Unauthorized")
            .build()

        every { tokenManager.currentToken } returns "old-token"
        every { tokenManager.currentRefreshToken } returns "refresh-token"
        
        coEvery { authApi.refresh(any()) } returns RetrofitResponse.error(401, mockk(relaxed = true))

        val result = authenticator.authenticate(null, response)

        assertNull(result)
        coVerify { tokenManager.clearTokens() }
    }
    
    @Test
    fun `authenticate returns null on refresh exception`() = runTest(testDispatcher) {
        val request = Request.Builder()
            .url("http://test.com")
            .header("Authorization", "Bearer old-token")
            .build()
        val response = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(401)
            .message("Unauthorized")
            .build()

        every { tokenManager.currentToken } returns "old-token"
        every { tokenManager.currentRefreshToken } returns "refresh-token"
        
        coEvery { authApi.refresh(any()) } throws IOException("Network error")

        val result = authenticator.authenticate(null, response)

        assertNull(result)
    }

    @Test
    fun `authenticate returns null when tokenManager save throws ProviderException`() = runTest(testDispatcher) {
        val request = Request.Builder()
            .url("http://test.com")
            .header("Authorization", "Bearer old-token")
            .build()
        val response = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(401)
            .message("Unauthorized")
            .build()

        every { tokenManager.currentToken } returns "old-token"
        every { tokenManager.currentRefreshToken } returns "refresh-token"
        coEvery { authApi.refresh(any()) } returns RetrofitResponse.success(
            AuthResponse(
                accessToken = "new-token",
                refreshToken = "new-refresh",
                onboardingCompleted = true,
            )
        )
        coEvery { tokenManager.save(any(), any()) } throws ProviderException("Keystore unavailable")

        val result = authenticator.authenticate(null, response)

        assertNull(result)
    }

    @Test
    fun `authenticate returns null on refresh timeout and clears refreshJob for next attempt`() {
        val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val timeoutAuthenticator = TokenAuthenticator(
                tokenManager = tokenManager,
                authApi = authApi,
                scope = ioScope,
                refreshTimeoutMs = 50L,
            )
            val request = Request.Builder()
                .url("http://test.com")
                .header("Authorization", "Bearer old-token")
                .build()
            val response = Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(401)
                .message("Unauthorized")
                .build()

            every { tokenManager.currentToken } returns "old-token"
            every { tokenManager.currentRefreshToken } returns "refresh-token"

            val stalledRefresh = CompletableDeferred<RetrofitResponse<AuthResponse>>()
            var callCount = 0
            coEvery { authApi.refresh(any()) } coAnswers {
                callCount++
                if (callCount == 1) {
                    stalledRefresh.await()
                } else {
                    RetrofitResponse.success(
                        AuthResponse(
                            accessToken = "recovered-token",
                            refreshToken = "recovered-refresh",
                            onboardingCompleted = true,
                        )
                    )
                }
            }

            val firstResult = timeoutAuthenticator.authenticate(null, response)
            assertNull(firstResult)

            val secondResult = timeoutAuthenticator.authenticate(null, response)
            assertEquals("Bearer recovered-token", secondResult?.header("Authorization"))
            assertEquals(2, callCount)
        } finally {
            ioScope.cancel()
        }
    }

    @Test
    fun `concurrent 401s coalesce onto a single refresh call`() {
        val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val concurrentAuthenticator = TokenAuthenticator(
                tokenManager = tokenManager,
                authApi = authApi,
                scope = ioScope,
                refreshTimeoutMs = 2_000L,
            )
            val request = Request.Builder()
                .url("http://test.com")
                .header("Authorization", "Bearer old-token")
                .build()
            val response = Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(401)
                .message("Unauthorized")
                .build()

            every { tokenManager.currentToken } returns "old-token"
            every { tokenManager.currentRefreshToken } returns "refresh-token"

            val refreshStarted = CountDownLatch(1)
            val allowRefreshFinish = CompletableDeferred<Unit>()
            coEvery { authApi.refresh(any()) } coAnswers {
                refreshStarted.countDown()
                allowRefreshFinish.await()
                RetrofitResponse.success(
                    AuthResponse(
                        accessToken = "new-token",
                        refreshToken = "new-refresh",
                        onboardingCompleted = true,
                    )
                )
            }

            val future1 = executor.submit<Request?> { concurrentAuthenticator.authenticate(null, response) }
            refreshStarted.await(2, TimeUnit.SECONDS)
            val future2 = executor.submit<Request?> { concurrentAuthenticator.authenticate(null, response) }
            Thread.sleep(50L)
            allowRefreshFinish.complete(Unit)

            val result1 = future1.get(2, TimeUnit.SECONDS)
            val result2 = future2.get(2, TimeUnit.SECONDS)

            assertEquals("Bearer new-token", result1?.header("Authorization"))
            assertEquals("Bearer new-token", result2?.header("Authorization"))
            coVerify(exactly = 1) { authApi.refresh(any()) }
        } finally {
            executor.shutdownNow()
            ioScope.cancel()
        }
    }
}
