package com.misterio.curakid.core.common

import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.security.InvalidKeyException
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import java.util.Base64.getDecoder
import java.util.Base64.getEncoder
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

@OptIn(ExperimentalCoroutinesApi::class)
class SecurityManagerTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = CoroutineScope(testDispatcher + Job())
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var securityManager: SecurityManager
    private val testFile = File("test_security_prefs.preferences_pb")

    @Before
    fun setup() {
        mockkStatic(Base64::class)
        every { Base64.encodeToString(any(), any()) } answers {
            getEncoder().encodeToString(it.invocation.args[0] as ByteArray)
        }
        every { Base64.decode(any<String>(), any()) } answers {
            getDecoder().decode(it.invocation.args[0] as String)
        }

        if (testFile.exists()) testFile.delete()
        dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { testFile }
        )

        securityManager = object : SecurityManager(dataStore) {
            // Override encryption to avoid AndroidKeyStore dependency
            override fun encrypt(data: String): String = data
            override fun decrypt(encryptedData: String): String = encryptedData
        }
    }

    @After
    fun cleanup() {
        testScope.cancel()
        if (testFile.exists()) testFile.delete()
        unmockkStatic(Base64::class)
    }

    @Test
    fun `savePasscode should update isPasscodeEnabled`() = runTest(testDispatcher) {
        assertFalse(securityManager.isPasscodeEnabled.first())

        securityManager.savePasscode("1234")
        assertTrue(securityManager.isPasscodeEnabled.first())
    }

    @Test
    fun `clearPasscode should update isPasscodeEnabled`() = runTest(testDispatcher) {
        securityManager.savePasscode("1234")
        assertTrue(securityManager.isPasscodeEnabled.first())

        securityManager.clearPasscode()
        assertFalse(securityManager.isPasscodeEnabled.first())
    }

    @Test
    fun `verifyPasscode should return true for correct passcode`() = runTest(testDispatcher) {
        val passcode = "1234"
        securityManager.savePasscode(passcode)

        assertTrue(securityManager.verifyPasscode(passcode))
        assertFalse(securityManager.verifyPasscode("wrong"))
    }

    private fun generateAes256Key(): SecretKey {
        val keyGenerator = KeyGenerator.getInstance("AES")
        keyGenerator.init(256)
        return keyGenerator.generateKey()
    }

    @Test
    fun `encrypt recovers once when getOrCreateKey throws UnrecoverableKeyException`() {
        val validKey = generateAes256Key()
        var getKeyCalls = 0
        var deleteKeyCalls = 0

        val recoveryManager = object : SecurityManager(dataStore) {
            override fun getOrCreateKey(): SecretKey {
                getKeyCalls++
                if (getKeyCalls == 1) {
                    throw UnrecoverableKeyException("Corrupted key")
                }
                return validKey
            }

            override fun deleteKey() {
                deleteKeyCalls++
            }
        }

        val plaintext = "1234"
        val encrypted = recoveryManager.encrypt(plaintext)
        val decrypted = recoveryManager.decrypt(encrypted)

        assertEquals(plaintext, decrypted)
        assertEquals(1, deleteKeyCalls)
        assertEquals(3, getKeyCalls) // 2 during encrypt (fail + retry) + 1 during decrypt
    }

    @Test
    fun `encrypt recovers once when cipher init throws InvalidKeyException`() {
        val invalidKey: SecretKey = SecretKeySpec(ByteArray(7), "AES")
        val validKey = generateAes256Key()
        var getKeyCalls = 0
        var deleteKeyCalls = 0

        val recoveryManager = object : SecurityManager(dataStore) {
            override fun getOrCreateKey(): SecretKey {
                getKeyCalls++
                return if (getKeyCalls == 1) invalidKey else validKey
            }

            override fun deleteKey() {
                deleteKeyCalls++
            }
        }

        val plaintext = "secret-passcode"
        val encrypted = recoveryManager.encrypt(plaintext)
        val decrypted = recoveryManager.decrypt(encrypted)

        assertEquals(plaintext, decrypted)
        assertEquals(1, deleteKeyCalls)
        assertEquals(3, getKeyCalls)
    }

    @Test
    fun `encrypt does not loop infinitely when retry also fails`() {
        var getKeyCalls = 0
        var deleteKeyCalls = 0

        val failingManager = object : SecurityManager(dataStore) {
            override fun getOrCreateKey(): SecretKey {
                getKeyCalls++
                throw UnrecoverableKeyException("Persistent failure")
            }

            override fun deleteKey() {
                deleteKeyCalls++
            }
        }

        try {
            failingManager.encrypt("1234")
            fail("Expected UnrecoverableKeyException to be thrown")
        } catch (_: UnrecoverableKeyException) {
            // expected
        }

        assertEquals(1, deleteKeyCalls)
        assertEquals(2, getKeyCalls)
    }

    @Test
    fun `verifyPasscode returns false when decrypt throws ProviderException`() = runTest(testDispatcher) {
        val providerFailureManager = object : SecurityManager(dataStore) {
            override fun encrypt(data: String): String = data
            override fun decrypt(encryptedData: String): String {
                throw ProviderException("Keystore error")
            }
        }
        providerFailureManager.savePasscode("1234")

        assertFalse(providerFailureManager.verifyPasscode("1234"))
    }

    @Test
    fun `decrypt throws IllegalArgumentException when payload is shorter than GCM IV`() {
        val realDecryptManager = object : SecurityManager(dataStore) {
            override fun getOrCreateKey(): SecretKey = generateAes256Key()
        }
        val shortPayload = getEncoder().encodeToString(ByteArray(11))

        try {
            realDecryptManager.decrypt(shortPayload)
            fail("Expected IllegalArgumentException to be thrown")
        } catch (e: IllegalArgumentException) {
            assertEquals("Invalid encrypted data", e.message)
        }
    }
}
