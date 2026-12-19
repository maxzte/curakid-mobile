package com.misterio.curakid.core.common

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.misterio.curakid.core.common.log.AppLogger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Serializable
enum class PasscodeMode {
    SETUP,
    UNLOCK,
    DISABLE
}

@Singleton
open class SecurityManager @Inject constructor(
    @param:Named("SecurityDataStore") private val dataStore: DataStore<Preferences>
) {
    private val passcodeKey = stringPreferencesKey("encrypted_passcode")
    private val biometricsEnabledKey = booleanPreferencesKey("biometrics_enabled")
    private val lockoutUntilKey = longPreferencesKey("passcode_lockout_until")
    private val failedAttemptsKey = intPreferencesKey("passcode_failed_attempts")
    private val alias = "passcode_key"
    private val transformation = "AES/GCM/NoPadding"
    private val provider = "AndroidKeyStore"
    private val keyLock = Any()

    val isPasscodeEnabled: Flow<Boolean> = dataStore.data.map {
        !it[passcodeKey].isNullOrEmpty()
    }

    val isBiometricsEnabled: Flow<Boolean> = dataStore.data.map {
        it[biometricsEnabledKey] ?: true // enabled by default if hardware supports
    }

    val lockoutUntilMillis: Flow<Long> = dataStore.data.map {
        it[lockoutUntilKey] ?: 0L
    }

    val failedAttempts: Flow<Int> = dataStore.data.map {
        it[failedAttemptsKey] ?: 0
    }

    suspend fun setLockout(untilMillis: Long, attempts: Int) {
        dataStore.edit {
            it[lockoutUntilKey] = untilMillis
            it[failedAttemptsKey] = attempts
        }
    }

    suspend fun resetLockout() {
        dataStore.edit {
            it.remove(lockoutUntilKey)
            it.remove(failedAttemptsKey)
        }
    }

    suspend fun setBiometricsEnabled(enabled: Boolean) {
        dataStore.edit { it[biometricsEnabledKey] = enabled }
    }

    suspend fun savePasscode(passcode: String) {
        val encrypted = encrypt(passcode)
        dataStore.edit { it[passcodeKey] = encrypted }
    }

    suspend fun clearPasscode() {
        dataStore.edit {
            it.remove(passcodeKey)
            it.remove(lockoutUntilKey)
            it.remove(failedAttemptsKey)
        }
    }

    suspend fun verifyPasscode(enteredPasscode: String): Boolean {
        val storedEncrypted = dataStore.data.map { it[passcodeKey] }.first() ?: return false
        return try {
            val decrypted = decrypt(storedEncrypted)
            MessageDigest.isEqual(
                decrypted.toByteArray(Charsets.UTF_8),
                enteredPasscode.toByteArray(Charsets.UTF_8)
            )
        } catch (e: GeneralSecurityException) {
            AppLogger.w("SecurityManager", "Passcode verification failed", e)
            false
        } catch (e: ProviderException) {
            AppLogger.w("SecurityManager", "Passcode verification failed", e)
            false
        } catch (e: IllegalArgumentException) {
            AppLogger.w("SecurityManager", "Passcode verification failed", e)
            false
        } catch (e: IOException) {
            AppLogger.w("SecurityManager", "Passcode verification failed", e)
            false
        }
    }

    open fun encrypt(data: String): String = synchronized(keyLock) {
        try {
            encryptOnce(data)
        } catch (e: UnrecoverableKeyException) {
            recoverAndRetryEncrypt(data, e)
        } catch (e: KeyPermanentlyInvalidatedException) {
            recoverAndRetryEncrypt(data, e)
        } catch (e: InvalidKeyException) {
            recoverAndRetryEncrypt(data, e)
        }
    }

    private fun recoverAndRetryEncrypt(data: String, cause: Exception): String {
        AppLogger.w("SecurityManager", "KeyStore key unusable during encrypt; deleting and retrying once", cause)
        deleteKey()
        return encryptOnce(data)
    }

    private fun encryptOnce(data: String): String {
        val cipher = Cipher.getInstance(transformation)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encryptedBytes = cipher.doFinal(data.toByteArray())
        val iv = cipher.iv

        // Combine IV and encrypted data for storage
        val combined = iv + encryptedBytes
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    open fun decrypt(encryptedData: String): String {
        val combined = try {
            Base64.decode(encryptedData, Base64.NO_WRAP)
        } catch (_: IllegalArgumentException) {
            // Fallback for cases where it was encoded with DEFAULT or is not base64
            Base64.decode(encryptedData, Base64.DEFAULT)
        }

        require(combined.size >= 12) { "Invalid encrypted data" }

        val iv = combined.sliceArray(0 until 12) // GCM IV is 12 bytes
        val encryptedBytes = combined.sliceArray(12 until combined.size)

        return synchronized(keyLock) {
            val cipher = Cipher.getInstance(transformation)
            val spec = GCMParameterSpec(128, iv)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), spec)
            String(cipher.doFinal(encryptedBytes))
        }
    }

    protected open fun getOrCreateKey(): SecretKey = synchronized(keyLock) {
        val keyStore = KeyStore.getInstance(provider)
        keyStore.load(null)

        keyStore.getKey(alias, null)?.let { return@synchronized it as SecretKey }

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, provider)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()

        keyGenerator.init(spec)
        keyGenerator.generateKey()
    }

    protected open fun deleteKey() = synchronized(keyLock) {
        val keyStore = KeyStore.getInstance(provider)
        keyStore.load(null)
        if (keyStore.containsAlias(alias)) {
            keyStore.deleteEntry(alias)
        }
    }
}
