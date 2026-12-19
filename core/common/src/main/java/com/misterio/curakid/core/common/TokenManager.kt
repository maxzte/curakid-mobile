package com.misterio.curakid.core.common

import com.misterio.curakid.core.common.log.AppLogger
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Singleton
class TokenManager @Inject constructor(
    @param:Named("TokenDataStore") private val dataStore: DataStore<Preferences>,
    private val securityManager: SecurityManager,
    scope: CoroutineScope,
) {

    private val refreshTokenKey = stringPreferencesKey("refresh_token")

    private val _accessToken = MutableStateFlow<String?>(null)

    private val _refreshToken = MutableStateFlow<String?>(null)
    val refreshToken: StateFlow<String?> = _refreshToken.asStateFlow()

    private val _isInitialized = MutableStateFlow(false)
    val isInitialized: StateFlow<Boolean> = _isInitialized.asStateFlow()

    val currentToken: String?
        get() = _accessToken.value

    val currentRefreshToken: String?
        get() = _refreshToken.value


    val tokenState: StateFlow<TokenState> = combine(
        _accessToken,
        _refreshToken,
        _isInitialized
    ) { accessToken, refreshToken, initialized ->
        when {
            !initialized -> TokenState.Loading
            !accessToken.isNullOrEmpty() -> TokenState.Available(accessToken)
            !refreshToken.isNullOrEmpty() -> TokenState.Available("") // Temporary state while refreshing
            else -> TokenState.Empty
        }
    }.stateIn(scope, SharingStarted.Eagerly, TokenState.Loading)

    init {
        AppLogger.d(TAG, "init: Starting DataStore collection")
        scope.launch {
            dataStore.data
                .catch {
                    AppLogger.e(TAG, "init: Error collecting DataStore", it)
                    emit(emptyPreferences())
                }
                .collect { prefs ->
                    val rt = prefs[refreshTokenKey]
                    val decryptedRt = try {
                        rt?.let { securityManager.decrypt(it) }
                    } catch (e: GeneralSecurityException) {
                        AppLogger.e(TAG, "Failed to decrypt refresh token. Clearing tokens.", e)
                        // If decryption fails (e.g. migration from plain text), clear tokens
                        scope.launch { clearTokens() }
                        null
                    } catch (e: ProviderException) {
                        AppLogger.e(TAG, "Failed to decrypt refresh token. Clearing tokens.", e)
                        scope.launch { clearTokens() }
                        null
                    } catch (e: IllegalArgumentException) {
                        AppLogger.e(TAG, "Failed to decrypt refresh token. Clearing tokens.", e)
                        scope.launch { clearTokens() }
                        null
                    } catch (e: IOException) {
                        AppLogger.e(TAG, "Failed to decrypt refresh token. Clearing tokens.", e)
                        scope.launch { clearTokens() }
                        null
                    }
                    AppLogger.d(TAG, "init: Tokens state updated (hasRefreshToken=${decryptedRt != null})")
                    _refreshToken.value = decryptedRt
                    _isInitialized.value = true
                }
        }
    }

    suspend fun waitForInitialization() {
        if (_isInitialized.value) {
            AppLogger.d(TAG, "waitForInitialization: Already initialized")
            return
        }
        AppLogger.d(TAG, "waitForInitialization: Waiting...")
        isInitialized.filter { it }.first()
        AppLogger.d(TAG, "waitForInitialization: Done")
    }

    suspend fun save(accessToken: String, refreshToken: String) {
        AppLogger.d(TAG, "Tokens saved securely")
        _accessToken.value = accessToken
        _refreshToken.value = refreshToken

        val encryptedRt = securityManager.encrypt(refreshToken)

        dataStore.edit { prefs ->
            prefs[refreshTokenKey] = encryptedRt
        }
    }

    suspend fun clearTokens() {
        AppLogger.i(TAG, "clearing tokens")
        _accessToken.value = null
        _refreshToken.value = null
        dataStore.edit { prefs ->
            prefs.remove(refreshTokenKey)
        }
    }

    private companion object {
        private const val TAG = "TokenManager"
    }
}

sealed class TokenState {
    data object Loading : TokenState()
    data object Empty : TokenState()
    data class Available(val token: String) : TokenState()
}