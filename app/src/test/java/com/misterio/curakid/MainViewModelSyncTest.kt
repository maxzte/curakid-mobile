package com.misterio.curakid

import app.cash.turbine.test
import com.misterio.core.domain.model.AuthState
import com.misterio.core.domain.repository.ConnectivityRepository
import com.misterio.core.domain.sync.SyncController
import com.misterio.core.domain.usecase.GetAuthStateUseCase
import com.misterio.core.domain.usecase.GetIsPasscodeEnabledUseCase
import com.misterio.core.domain.usecase.LogoutUseCase
import com.misterio.core.domain.usecase.RegisterFcmTokenUseCase
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MainViewModelSyncTest {

    private val getAuthStateUseCase: GetAuthStateUseCase = mockk()
    private val getIsPasscodeEnabledUseCase: GetIsPasscodeEnabledUseCase = mockk()
    private val registerFcmTokenUseCase: RegisterFcmTokenUseCase = mockk(relaxed = true)
    private val connectivityRepository: ConnectivityRepository = mockk(relaxed = true)
    private val logoutUseCase: LogoutUseCase = mockk(relaxed = true)
    private val syncController: SyncController = mockk(relaxed = true)
    private val hasPermanentSyncFailureFlow = MutableStateFlow(false)

    private lateinit var viewModel: MainViewModel

    @Before
    fun setUp() {
        every { getAuthStateUseCase() } returns flowOf(AuthState.AUTHENTICATED)
        every { getIsPasscodeEnabledUseCase() } returns flowOf(false)
        every { connectivityRepository.isConnected } returns MutableStateFlow(true)
        every { syncController.isSyncing } returns MutableStateFlow(false)
        every { syncController.hasPermanentSyncFailure } returns hasPermanentSyncFailureFlow

        viewModel = MainViewModel(
            getAuthStateUseCase = getAuthStateUseCase,
            getIsPasscodeEnabledUseCase = getIsPasscodeEnabledUseCase,
            registerFcmTokenUseCase = registerFcmTokenUseCase,
            connectivityRepository = connectivityRepository,
            logoutUseCase = logoutUseCase,
            syncController = syncController,
        )
    }

    @Test
    fun `retrySync delegates to syncController triggerSync`() {
        viewModel.retrySync()

        verify(exactly = 1) { syncController.triggerSync() }
    }

    @Test
    fun `hasPermanentSyncFailure reflects syncController flow and clears when sync recovers`() = runTest {
        viewModel.hasPermanentSyncFailure.test {
            assertFalse(awaitItem())

            hasPermanentSyncFailureFlow.value = true
            assertTrue(awaitItem())

            hasPermanentSyncFailureFlow.value = false
            assertFalse(awaitItem())
        }
    }
}
