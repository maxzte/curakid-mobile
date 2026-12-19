package com.misterio.curakid.core.common

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.security.ProviderException

@OptIn(ExperimentalCoroutinesApi::class)
class TokenManagerTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = CoroutineScope(testDispatcher + Job())
    private val securityManager: SecurityManager = mockk()
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var tokenManager: TokenManager
    private val testFile = File("test_auth_prefs.preferences_pb")

    @Before
    fun setup() {
        if (testFile.exists()) testFile.delete()
        dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { testFile }
        )
        
        coEvery { securityManager.decrypt(any()) } answers { it.invocation.args[0] as String }
        coEvery { securityManager.encrypt(any()) } answers { it.invocation.args[0] as String }

        tokenManager = TokenManager(dataStore, securityManager, testScope)
    }

    @After
    fun cleanup() {
        testScope.cancel()
        if (testFile.exists()) testFile.delete()
    }

    @Test
    fun `save should update currentToken and dataStore`() = runTest(testDispatcher) {
        val accessToken = "access"
        val refreshToken = "refresh"
        
        tokenManager.save(accessToken, refreshToken)

        assertEquals(accessToken, tokenManager.currentToken)
        assertEquals(refreshToken, tokenManager.currentRefreshToken)
    }

    @Test
    fun `clearTokens should reset values`() = runTest(testDispatcher) {
        tokenManager.save("a", "r")
        
        tokenManager.clearTokens()

        assertEquals(null, tokenManager.currentToken)
        assertEquals(null, tokenManager.currentRefreshToken)
    }

    @Test
    fun `init initializes and clears tokens when decrypt throws ProviderException`() = runTest(testDispatcher) {
        val isolatedFile = File("test_auth_provider_exception.preferences_pb")
        if (isolatedFile.exists()) isolatedFile.delete()
        val isolatedScope = CoroutineScope(testDispatcher + Job())
        try {
            val isolatedDataStore = PreferenceDataStoreFactory.create(
                scope = isolatedScope,
                produceFile = { isolatedFile }
            )
            val refreshKey = stringPreferencesKey("refresh_token")
            isolatedDataStore.edit { it[refreshKey] = "corrupted-ciphertext" }
            coEvery { securityManager.decrypt("corrupted-ciphertext") } throws ProviderException("Keystore error")

            val manager = TokenManager(isolatedDataStore, securityManager, isolatedScope)
            manager.waitForInitialization()

            assertTrue(manager.isInitialized.value)
            assertNull(manager.currentRefreshToken)
            assertNull(isolatedDataStore.data.first()[refreshKey])
        } finally {
            isolatedScope.cancel()
            if (isolatedFile.exists()) isolatedFile.delete()
        }
    }
}
