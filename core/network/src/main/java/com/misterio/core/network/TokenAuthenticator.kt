package com.misterio.core.network

import com.misterio.curakid.core.common.log.AppLogger
import com.misterio.curakid.core.common.TokenManager
import com.misterio.core.network.api.AuthApi
import com.misterio.core.network.dto.RefreshTokenRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.SerializationException
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import retrofit2.HttpException
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

@Singleton
class TokenAuthenticator internal constructor(
    private val tokenManager: TokenManager,
    private val authApi: AuthApi,
    private val scope: CoroutineScope,
    private val refreshTimeoutMs: Long,
) : Authenticator {

    @Inject
    constructor(
        tokenManager: TokenManager,
        authApi: AuthApi,
        scope: CoroutineScope,
    ) : this(
        tokenManager = tokenManager,
        authApi = authApi,
        scope = scope,
        refreshTimeoutMs = DEFAULT_REFRESH_TIMEOUT_MS,
    )

    private val refreshLock = Any()
    private var refreshJob: Deferred<String?>? = null

    override fun authenticate(
        route: Route?,
        response: Response
    ): Request? {
        AppLogger.d(TAG, "authenticate: Triggered for ${response.request.url} with code ${response.code}")

        if (response.responseCount >= 2) {
            AppLogger.w(TAG, "authenticate: Too many retries, giving up")
            return null
        }

        if (tokenManager.currentRefreshToken == null) return null

        val requestToken =
            response.request.header("Authorization")
                ?.removePrefix("Bearer ")

        val job = synchronized(refreshLock) {
            val currentToken = tokenManager.currentToken

            // Check if it was already refreshed by someone else
            if (
                !currentToken.isNullOrEmpty() &&
                currentToken != requestToken
            ) {
                AppLogger.d(TAG, "authenticate: Token already refreshed by another thread")
                return response.request.newBuilder()
                    .header("Authorization", "Bearer $currentToken")
                    .build()
            }

            // If there's an ongoing refresh, use it. Otherwise, start a new one.
            val existingJob = refreshJob
            if (existingJob == null) {
                AppLogger.d(TAG, "authenticate: Starting new refresh job")
                lateinit var newJob: Deferred<String?>
                newJob = scope.async(start = CoroutineStart.LAZY) {
                    try {
                        withTimeout(refreshTimeoutMs) {
                            performRefresh()
                        }
                    } catch (e: TimeoutCancellationException) {
                        AppLogger.w(TAG, "authenticate: Refresh timed out after ${refreshTimeoutMs}ms", e)
                        null
                    } finally {
                        synchronized(refreshLock) {
                            if (refreshJob === newJob) {
                                refreshJob = null
                            }
                        }
                    }
                }
                refreshJob = newJob
                newJob.start()
                newJob
            } else {
                AppLogger.d(TAG, "authenticate: Joining existing refresh job")
                existingJob
            }
        }

        val newToken = try {
            runBlocking {
                job.await()
            }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            AppLogger.e(TAG, "authenticate: Refresh job interrupted", e)
            null
        } catch (e: CancellationException) {
            // OkHttp's non-suspend Authenticator aborts retry via null when the refresh scope is cancelled.
            AppLogger.w(TAG, "authenticate: Refresh job cancelled", e)
            null
        } catch (e: IOException) {
            AppLogger.e(TAG, "authenticate: Refresh job failed", e)
            null
        } catch (e: GeneralSecurityException) {
            AppLogger.e(TAG, "authenticate: Refresh job failed", e)
            null
        } catch (e: ProviderException) {
            AppLogger.e(TAG, "authenticate: Refresh job failed", e)
            null
        }

        return if (newToken != null) {
            AppLogger.d(TAG, "authenticate: Refresh successful, retrying request")
            response.request.newBuilder()
                .header("Authorization", "Bearer $newToken")
                .build()
        } else {
            AppLogger.w(TAG, "authenticate: Refresh failed, returning null")
            null
        }
    }

    private suspend fun performRefresh(): String? {
        AppLogger.d(TAG, "performRefresh: Starting")
        val refreshToken =
            tokenManager.currentRefreshToken
        
        if (refreshToken == null) {
            AppLogger.w(TAG, "performRefresh: No refresh token available")
            return null
        }

        val refreshResponse = try {
            authApi.refresh(
                RefreshTokenRequest(refreshToken)
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            AppLogger.e(TAG, "performRefresh: Network error during API call", e)
            null
        } catch (e: HttpException) {
            AppLogger.e(TAG, "performRefresh: HTTP error during API call", e)
            null
        } catch (e: SerializationException) {
            AppLogger.e(TAG, "performRefresh: Serialization error during API call", e)
            null
        }

        if (
            refreshResponse == null ||
            !refreshResponse.isSuccessful
        ) {
            AppLogger.w(TAG, "performRefresh: Refresh failed with code ${refreshResponse?.code()}")
            if (refreshResponse?.code() in listOf(400, 401, 403)) {
                AppLogger.i(TAG, "performRefresh: Critical error, clearing tokens")
                tokenManager.clearTokens()
            }
            return null
        }

        val body = refreshResponse.body()
            ?: return null

        AppLogger.i(TAG, "performRefresh: Tokens refreshed successfully")
        tokenManager.save(
            body.accessToken,
            body.refreshToken
        )

        return body.accessToken
    }

    private val Response.responseCount: Int
        get() = generateSequence(this) { it.priorResponse }
            .count()

    private companion object {
        private const val TAG = "TokenAuthenticator"
        const val DEFAULT_REFRESH_TIMEOUT_MS = 15_000L
    }
}
