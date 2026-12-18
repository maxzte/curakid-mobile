package com.misterio.core.data.repository

import android.content.Context
import androidx.work.WorkManager
import com.misterio.core.database.AppDatabase
import com.misterio.core.domain.model.AuthState
import com.misterio.core.domain.model.DomainError
import com.misterio.core.domain.repository.LegalDocumentRepository
import com.misterio.core.domain.repository.NotificationRepository
import com.misterio.core.domain.util.EventNotificationScheduler
import com.misterio.core.network.api.AuthApi
import com.misterio.core.network.api.UserApi
import com.misterio.core.network.dto.AuthResponse
import com.misterio.core.network.dto.RefreshTokenRequest
import com.misterio.curakid.core.common.AppDataStore
import com.misterio.curakid.core.common.SecurityManager
import com.misterio.curakid.core.common.SettingsManager
import com.misterio.curakid.core.common.TokenManager
import com.misterio.curakid.core.common.TokenState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response

class AuthRepositoryImplTest {

    private val context: Context = mockk(relaxed = true)
    private val authApi: AuthApi = mockk(relaxed = true)
    private val userApi: UserApi = mockk(relaxed = true)
    private val tokenManager: TokenManager = mockk(relaxed = true)
    private val database: AppDatabase = mockk(relaxed = true)
    private val settingsManager: SettingsManager = mockk(relaxed = true)
    private val securityManager: SecurityManager = mockk(relaxed = true)
    private val appDataStore: AppDataStore = mockk(relaxed = true)
    private val legalDocumentRepository: LegalDocumentRepository = mockk(relaxed = true)
    private val notificationRepository: NotificationRepository = mockk(relaxed = true)
    private val eventNotificationScheduler: EventNotificationScheduler = mockk(relaxed = true)
    private val workManager: WorkManager = mockk(relaxed = true)

    private lateinit var repository: AuthRepositoryImpl

    @Before
    fun setUp() {
        mockkObject(WorkManager.Companion)
        every { WorkManager.getInstance(any()) } returns workManager
        every { appDataStore.fcmToken } returns flowOf(null)
        repository = AuthRepositoryImpl(
            context = context,
            authApi = authApi,
            userApi = userApi,
            tokenManager = tokenManager,
            database = database,
            settingsManager = settingsManager,
            securityManager = securityManager,
            appDataStore = appDataStore,
            legalDocumentRepository = legalDocumentRepository,
            notificationRepository = notificationRepository,
            eventNotificationScheduler = eventNotificationScheduler,
            ioDispatcher = UnconfinedTestDispatcher()
        )
    }

    @After
    fun tearDown() {
        unmockkObject(WorkManager.Companion)
    }

    @Test
    fun `getAuthState maps TokenState and onboarding flag correctly`() = runTest {
        val tokenFlow = MutableStateFlow<TokenState>(TokenState.Available("access"))
        every { tokenManager.tokenState } returns tokenFlow
        every { appDataStore.onboardingCompleted } returns flowOf(false)
        assertEquals(AuthState.NEEDS_ONBOARDING, repository.getAuthState().first())

        every { appDataStore.onboardingCompleted } returns flowOf(true)
        assertEquals(AuthState.AUTHENTICATED, repository.getAuthState().first())

        tokenFlow.value = TokenState.Empty
        assertEquals(AuthState.UNAUTHENTICATED, repository.getAuthState().first())
    }

    @Test
    fun `login saves onboarding state and tokens on success`() = runTest {
        coEvery { authApi.login(any()) } returns Response.success(
            AuthResponse(accessToken = "acc", refreshToken = "ref", onboardingCompleted = true)
        )

        val result = repository.login("a@b.com", "secret123")

        assertTrue(result.isSuccess)
        coVerify { appDataStore.setOnboardingCompleted(true) }
        coVerify { tokenManager.save("acc", "ref") }
    }

    @Test
    fun `refresh skips API call when refreshToken is null`() = runTest {
        every { tokenManager.currentRefreshToken } returns null

        repository.refresh()

        coVerify(exactly = 0) { authApi.refresh(any()) }
    }

    @Test
    fun `refresh saves new tokens when refreshToken is present`() = runTest {
        every { tokenManager.currentRefreshToken } returns "old-ref"
        coEvery { authApi.refresh(RefreshTokenRequest("old-ref")) } returns Response.success(
            AuthResponse(accessToken = "new-acc", refreshToken = "new-ref", onboardingCompleted = true)
        )

        repository.refresh()

        coVerify { tokenManager.save("new-acc", "new-ref") }
    }

    @Test
    fun `logout revokes token and clears session`() = runTest {
        every { tokenManager.currentRefreshToken } returns "ref-1"
        every { appDataStore.fcmToken } returns flowOf("fcm-1")
        coEvery { authApi.logout(RefreshTokenRequest("ref-1")) } returns Response.success(Unit)
        coEvery { notificationRepository.removeDeviceToken("fcm-1") } returns Result.success(Unit)

        val result = repository.logout()

        assertTrue(result.isSuccess)
        coVerify { authApi.logout(RefreshTokenRequest("ref-1")) }
        coVerify { notificationRepository.removeDeviceToken("fcm-1") }
        coVerify { tokenManager.clearTokens() }
        coVerify { database.clearAllTables() }
        coVerify { workManager.cancelAllWork() }
    }

    @Test
    fun `deleteAccount returns failure when API fails and still clears session`() = runTest {
        val body = """{"message":"Forbidden"}""".toResponseBody("application/json".toMediaType())
        coEvery { userApi.deleteCurrentUser() } returns Response.error(403, body)

        val result = repository.deleteAccount()

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is DomainError.ForbiddenError)
        coVerify { tokenManager.clearTokens() }
    }

    @Test
    fun `register uses legal document version and returns message on success`() = runTest {
        coEvery { legalDocumentRepository.getLegalDocuments() } returns Result.success(
            listOf(
                com.misterio.core.domain.model.LegalDocument(
                    type = com.misterio.core.domain.model.ConsentType.TERMS,
                    version = "2.1.0",
                    url = "https://example.com/terms",
                    publishedAt = "2026-01-01"
                )
            )
        )
        coEvery { authApi.register(match { it.consent.consentVersion == "2.1.0" }) } returns
            Response.success(com.misterio.core.network.dto.MessageResponse("Registered"))

        val result = repository.register("a@b.com", "secret123", "Alex", true)

        assertTrue(result.isSuccess)
        assertEquals("Registered", result.getOrNull())
    }

    @Test
    fun `deleteAccount clears full session on 200 success`() = runTest {
        every { appDataStore.fcmToken } returns flowOf("fcm-2")
        coEvery { notificationRepository.removeDeviceToken("fcm-2") } returns Result.success(Unit)
        coEvery { userApi.deleteCurrentUser() } returns Response.success(204, null as Unit?)

        val result = repository.deleteAccount()

        assertTrue(result.isSuccess)
        coVerify { notificationRepository.removeDeviceToken("fcm-2") }
        coVerify { eventNotificationScheduler.cancelAllEvents() }
        coVerify { workManager.cancelAllWork() }
        coVerify { database.clearAllTables() }
        coVerify { settingsManager.clear() }
        coVerify { securityManager.clearPasscode() }
        coVerify { appDataStore.clear() }
        coVerify { tokenManager.clearTokens() }
    }
}
