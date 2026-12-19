package com.misterio.core.domain.usecase

import com.misterio.core.domain.model.AuthState
import com.misterio.core.domain.repository.AuthRepository
import com.misterio.core.domain.repository.SecurityRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthAndSecurityUseCasesTest {

    private val authRepository: AuthRepository = mockk()
    private val securityRepository: SecurityRepository = mockk()

    // region LoginUseCase

    @Test
    fun login_blankEmail_returnsFailureWithoutCallingRepository() = runTest {
        val useCase = LoginUseCase(authRepository)

        val result = useCase("   ", "secret123")

        assertTrue(result.isFailure)
        assertEquals("Email and password cannot be empty", result.exceptionOrNull()?.message)
        coVerify(exactly = 0) { authRepository.login(any(), any()) }
    }

    @Test
    fun login_blankPassword_returnsFailureWithoutCallingRepository() = runTest {
        val useCase = LoginUseCase(authRepository)

        val result = useCase("user@example.com", "")

        assertTrue(result.isFailure)
        assertEquals("Email and password cannot be empty", result.exceptionOrNull()?.message)
        coVerify(exactly = 0) { authRepository.login(any(), any()) }
    }

    @Test
    fun login_validCredentials_delegatesAndReturnsSuccess() = runTest {
        val useCase = LoginUseCase(authRepository)
        coEvery { authRepository.login("user@example.com", "secret123") } returns Result.success(Unit)

        val result = useCase("user@example.com", "secret123")

        assertTrue(result.isSuccess)
        coVerify(exactly = 1) { authRepository.login("user@example.com", "secret123") }
    }

    @Test
    fun login_repositoryFailure_propagatesError() = runTest {
        val useCase = LoginUseCase(authRepository)
        val error = IllegalStateException("Invalid credentials")
        coEvery { authRepository.login("user@example.com", "wrong") } returns Result.failure(error)

        val result = useCase("user@example.com", "wrong")

        assertTrue(result.isFailure)
        assertSame(error, result.exceptionOrNull())
        coVerify(exactly = 1) { authRepository.login("user@example.com", "wrong") }
    }

    // endregion

    // region RegisterUseCase

    @Test
    fun register_blankFields_returnsFailureWithRequiredFieldsPriority() = runTest {
        val useCase = RegisterUseCase(authRepository)

        val blankEmail = useCase("", "secret123", "Alice", isAccepted = false)
        val blankPassword = useCase("not-an-email", "   ", "Alice", isAccepted = false)
        val blankName = useCase("not-an-email", "secret123", " ", isAccepted = false)

        listOf(blankEmail, blankPassword, blankName).forEach { result ->
            assertTrue(result.isFailure)
            assertEquals("All fields are required", result.exceptionOrNull()?.message)
        }
        coVerify(exactly = 0) { authRepository.register(any(), any(), any(), any()) }
    }

    @Test
    fun register_termsNotAccepted_returnsFailureBeforeEmailFormatCheck() = runTest {
        val useCase = RegisterUseCase(authRepository)

        val result = useCase("not-an-email", "secret123", "Alice", isAccepted = false)

        assertTrue(result.isFailure)
        assertEquals("Terms of service must be accepted", result.exceptionOrNull()?.message)
        coVerify(exactly = 0) { authRepository.register(any(), any(), any(), any()) }
    }

    @Test
    fun register_invalidEmailFormats_returnFailureWithoutCallingRepository() = runTest {
        val useCase = RegisterUseCase(authRepository)
        val invalidEmails = listOf(
            "not-an-email",
            "user@domain",
            "user@domain.c",
            "user name@domain.com",
            "@domain.com",
            "user@.com",
            "user@..com",
            ".user@example.com",
            "user.@example.com",
            "user@.example.com",
            "user@example.com.",
            "user..name@example.com"
        )

        invalidEmails.forEach { email ->
            val result = useCase(email, "secret123", "Alice", isAccepted = true)
            assertTrue("Expected failure for email=$email", result.isFailure)
            assertEquals("Invalid email format", result.exceptionOrNull()?.message)
        }
        coVerify(exactly = 0) { authRepository.register(any(), any(), any(), any()) }
    }

    @Test
    fun register_validInputWithSpecialEmailChars_delegatesAndReturnsSuccess() = runTest {
        val useCase = RegisterUseCase(authRepository)
        val email = "alice.dev+test_1-ok@sub.example.co"
        coEvery {
            authRepository.register(email, "secret123", "Alice", true)
        } returns Result.success("Verification sent")

        val result = useCase(email, "secret123", "Alice", isAccepted = true)

        assertTrue(result.isSuccess)
        assertEquals("Verification sent", result.getOrNull())
        coVerify(exactly = 1) { authRepository.register(email, "secret123", "Alice", true) }
    }

    @Test
    fun register_repositoryFailure_propagatesError() = runTest {
        val useCase = RegisterUseCase(authRepository)
        val error = IllegalStateException("Email already exists")
        coEvery {
            authRepository.register("alice@example.com", "secret123", "Alice", true)
        } returns Result.failure(error)

        val result = useCase("alice@example.com", "secret123", "Alice", isAccepted = true)

        assertTrue(result.isFailure)
        assertSame(error, result.exceptionOrNull())
    }

    // endregion

    // region LogoutUseCase

    @Test
    fun logout_delegatesAndPropagatesSuccessAndFailure() = runTest {
        val useCase = LogoutUseCase(authRepository)
        val error = RuntimeException("Logout failed")
        coEvery { authRepository.logout() } returnsMany listOf(
            Result.success(Unit),
            Result.failure(error)
        )

        assertTrue(useCase().isSuccess)
        val failureResult = useCase()
        assertTrue(failureResult.isFailure)
        assertSame(error, failureResult.exceptionOrNull())
        coVerify(exactly = 2) { authRepository.logout() }
    }

    // endregion

    // region OAuthLoginUseCase

    @Test
    fun oAuthLogin_delegatesIdTokenAndPropagatesSuccessAndFailure() = runTest {
        val useCase = OAuthLoginUseCase(authRepository)
        val error = RuntimeException("OAuth rejected")
        coEvery { authRepository.oAuthLogin("token-ok") } returns Result.success(Unit)
        coEvery { authRepository.oAuthLogin("token-bad") } returns Result.failure(error)

        assertTrue(useCase("token-ok").isSuccess)
        val failureResult = useCase("token-bad")
        assertTrue(failureResult.isFailure)
        assertSame(error, failureResult.exceptionOrNull())
        coVerify(exactly = 1) { authRepository.oAuthLogin("token-ok") }
        coVerify(exactly = 1) { authRepository.oAuthLogin("token-bad") }
    }

    // endregion

    // region ForgotPasswordUseCase

    @Test
    fun forgotPassword_delegatesEmailAndPropagatesSuccessAndFailure() = runTest {
        val useCase = ForgotPasswordUseCase(authRepository)
        val error = RuntimeException("User not found")
        coEvery { authRepository.forgotPassword("alice@example.com") } returns Result.success("Code sent")
        coEvery { authRepository.forgotPassword("missing@example.com") } returns Result.failure(error)

        val success = useCase("alice@example.com")
        val failure = useCase("missing@example.com")

        assertEquals("Code sent", success.getOrNull())
        assertSame(error, failure.exceptionOrNull())
        coVerify(exactly = 1) { authRepository.forgotPassword("alice@example.com") }
        coVerify(exactly = 1) { authRepository.forgotPassword("missing@example.com") }
    }

    // endregion

    // region ResetPasswordUseCase

    @Test
    fun resetPassword_delegatesArgumentsAndPropagatesSuccessAndFailure() = runTest {
        val useCase = ResetPasswordUseCase(authRepository)
        val error = RuntimeException("Expired code")
        coEvery {
            authRepository.resetPassword("alice@example.com", "123456", "NewPass1!")
        } returns Result.success("Password updated")
        coEvery {
            authRepository.resetPassword("alice@example.com", "000000", "NewPass1!")
        } returns Result.failure(error)

        val success = useCase("alice@example.com", "123456", "NewPass1!")
        val failure = useCase("alice@example.com", "000000", "NewPass1!")

        assertEquals("Password updated", success.getOrNull())
        assertSame(error, failure.exceptionOrNull())
        coVerify(exactly = 1) {
            authRepository.resetPassword("alice@example.com", "123456", "NewPass1!")
        }
        coVerify(exactly = 1) {
            authRepository.resetPassword("alice@example.com", "000000", "NewPass1!")
        }
    }

    // endregion

    // region VerifyEmailUseCase

    @Test
    fun verifyEmail_blankEmailOrCode_returnsFailureWithoutCallingRepository() = runTest {
        val useCase = VerifyEmailUseCase(authRepository)

        val blankEmail = useCase("   ", "123456")
        val blankCode = useCase("alice@example.com", "")

        assertTrue(blankEmail.isFailure)
        assertEquals("Email and code are required", blankEmail.exceptionOrNull()?.message)
        assertTrue(blankCode.isFailure)
        assertEquals("Email and code are required", blankCode.exceptionOrNull()?.message)
        coVerify(exactly = 0) { authRepository.verifyEmail(any(), any()) }
    }

    @Test
    fun verifyEmail_validInput_delegatesAndPropagatesResult() = runTest {
        val useCase = VerifyEmailUseCase(authRepository)
        val error = RuntimeException("Invalid code")
        coEvery { authRepository.verifyEmail("alice@example.com", "123456") } returns Result.success(Unit)
        coEvery { authRepository.verifyEmail("alice@example.com", "999999") } returns Result.failure(error)

        assertTrue(useCase("alice@example.com", "123456").isSuccess)
        val failure = useCase("alice@example.com", "999999")
        assertTrue(failure.isFailure)
        assertSame(error, failure.exceptionOrNull())
        coVerify(exactly = 1) { authRepository.verifyEmail("alice@example.com", "123456") }
        coVerify(exactly = 1) { authRepository.verifyEmail("alice@example.com", "999999") }
    }

    // endregion

    // region RefreshTokenUseCase

    @Test
    fun refreshToken_delegatesToAuthRepository() = runTest {
        val useCase = RefreshTokenUseCase(authRepository)
        coEvery { authRepository.refresh() } returns Unit

        useCase()

        coVerify(exactly = 1) { authRepository.refresh() }
    }

    @Test(expected = IllegalStateException::class)
    fun refreshToken_propagatesRepositoryException() = runTest {
        val useCase = RefreshTokenUseCase(authRepository)
        coEvery { authRepository.refresh() } throws IllegalStateException("Refresh failed")

        useCase()
    }

    // endregion

    // region GetAuthStateUseCase

    @Test
    fun getAuthState_delegatesAndEmitsRepositoryStatesInOrder() = runTest {
        val expected = listOf(
            AuthState.LOADING,
            AuthState.UNAUTHENTICATED,
            AuthState.NEEDS_ONBOARDING,
            AuthState.AUTHENTICATED
        )
        every { authRepository.getAuthState() } returns flowOf(*expected.toTypedArray())
        val useCase = GetAuthStateUseCase(authRepository)

        val actual = useCase().toList()

        assertEquals(expected, actual)
        verify(exactly = 1) { authRepository.getAuthState() }
    }

    // endregion

    // region Security passcode use cases

    @Test
    fun savePasscode_delegatesToSecurityRepository() = runTest {
        val useCase = SavePasscodeUseCase(securityRepository)
        coEvery { securityRepository.savePasscode("4829") } returns Unit

        useCase("4829")

        coVerify(exactly = 1) { securityRepository.savePasscode("4829") }
    }

    @Test(expected = IllegalStateException::class)
    fun savePasscode_propagatesRepositoryException() = runTest {
        val useCase = SavePasscodeUseCase(securityRepository)
        coEvery { securityRepository.savePasscode("4829") } throws IllegalStateException("Keystore error")

        useCase("4829")
    }

    @Test
    fun verifyPasscode_delegatesAndReturnsRepositoryMatchResult() = runTest {
        val useCase = VerifyPasscodeUseCase(securityRepository)
        coEvery { securityRepository.verifyPasscode("4829") } returns true
        coEvery { securityRepository.verifyPasscode("0000") } returns false

        assertTrue(useCase("4829"))
        assertFalse(useCase("0000"))
        coVerify(exactly = 1) { securityRepository.verifyPasscode("4829") }
        coVerify(exactly = 1) { securityRepository.verifyPasscode("0000") }
    }

    @Test
    fun clearPasscode_delegatesToSecurityRepository() = runTest {
        val useCase = ClearPasscodeUseCase(securityRepository)
        coEvery { securityRepository.clearPasscode() } returns Unit

        useCase()

        coVerify(exactly = 1) { securityRepository.clearPasscode() }
    }

    @Test(expected = IllegalStateException::class)
    fun clearPasscode_propagatesRepositoryException() = runTest {
        val useCase = ClearPasscodeUseCase(securityRepository)
        coEvery { securityRepository.clearPasscode() } throws IllegalStateException("Clear failed")

        useCase()
    }

    @Test
    fun getIsPasscodeEnabled_delegatesAndEmitsRepositoryUpdates() = runTest {
        every { authRepository.isPasscodeEnabled() } returns flowOf(false, true)
        val useCase = GetIsPasscodeEnabledUseCase(authRepository)

        val values = useCase().toList()

        assertEquals(listOf(false, true), values)
        verify(exactly = 1) { authRepository.isPasscodeEnabled() }
    }

    // endregion
}
