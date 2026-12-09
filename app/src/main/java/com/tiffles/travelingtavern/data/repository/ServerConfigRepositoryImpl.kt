package com.tiffles.travelingtavern.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.tiffles.travelingtavern.data.settings.CredentialCipher
import com.tiffles.travelingtavern.data.settings.ServerCredentials
import com.tiffles.travelingtavern.data.settings.SettingsKeys
import com.tiffles.travelingtavern.domain.model.connection.PasswordUpdate
import com.tiffles.travelingtavern.domain.model.connection.ServerConfig
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ServerConfigRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val cipher: CredentialCipher
) : ServerConfigRepository {

    override fun observe(): Flow<ServerConfig?> = dataStore.data.map { prefs ->
        val baseUrl = prefs[SettingsKeys.SERVER_BASE_URL] ?: return@map null
        ServerConfig(
            baseUrl = baseUrl,
            username = prefs[SettingsKeys.SERVER_USERNAME_ENCRYPTED]?.let(cipher::decrypt),
            hasPassword = prefs[SettingsKeys.SERVER_PASSWORD_ENCRYPTED] != null
        )
    }

    private val _saves = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * Fires after every [save], even one that wrote the same values. [observe] stays quiet then
     * (DataStore only emits changes), but a save is still the user saying "use this server
     * now" — e.g. the same address again once the server is reachable.
     */
    val saves: SharedFlow<Unit> = _saves.asSharedFlow()

    override suspend fun save(baseUrl: String, username: String?, password: PasswordUpdate) {
        dataStore.edit { prefs ->
            val sameLogin = prefs[SettingsKeys.SERVER_BASE_URL] == baseUrl && !username.isNullOrEmpty() &&
                prefs[SettingsKeys.SERVER_USERNAME_ENCRYPTED]?.let(cipher::decrypt) == username
            prefs[SettingsKeys.SERVER_BASE_URL] = baseUrl
            prefs.putEncrypted(SettingsKeys.SERVER_USERNAME_ENCRYPTED, username)
            when (password) {
                // Checked here as well as on Connect: a kept password never moves to another server or login.
                PasswordUpdate.Keep -> if (!sameLogin || !prefs.passwordDecrypts()) {
                    prefs.remove(SettingsKeys.SERVER_PASSWORD_ENCRYPTED)
                }
                is PasswordUpdate.Replace -> prefs.putEncrypted(SettingsKeys.SERVER_PASSWORD_ENCRYPTED, password.password)
                PasswordUpdate.Clear -> prefs.remove(SettingsKeys.SERVER_PASSWORD_ENCRYPTED)
            }
        }
        _saves.tryEmit(Unit)
    }

    override suspend fun savedPasswordFor(baseUrl: String, username: String): String? {
        val prefs = dataStore.data.first()
        if (prefs[SettingsKeys.SERVER_BASE_URL] != baseUrl) return null
        if (prefs[SettingsKeys.SERVER_USERNAME_ENCRYPTED]?.let(cipher::decrypt) != username) return null
        return prefs[SettingsKeys.SERVER_PASSWORD_ENCRYPTED]?.let(cipher::decrypt)
    }

    override suspend fun clear() {
        dataStore.edit { prefs ->
            prefs.remove(SettingsKeys.SERVER_BASE_URL)
            prefs.remove(SettingsKeys.SERVER_USERNAME_ENCRYPTED)
            prefs.remove(SettingsKeys.SERVER_PASSWORD_ENCRYPTED)
        }
    }

    /**
     * The saved login, decrypted, for the network layer (basic-auth interceptor, WebView).
     * Null when no server is saved or no username/password is stored.
     */
    suspend fun credentials(): ServerCredentials? {
        val prefs = dataStore.data.first()
        val username = prefs[SettingsKeys.SERVER_USERNAME_ENCRYPTED]?.let(cipher::decrypt) ?: return null
        val password = prefs[SettingsKeys.SERVER_PASSWORD_ENCRYPTED]?.let(cipher::decrypt) ?: return null
        return ServerCredentials(username, password)
    }

    /** The saved base URL, for host matching in the network layer. */
    suspend fun baseUrl(): String? = dataStore.data.first()[SettingsKeys.SERVER_BASE_URL]

    /** False when the stored password can't be decrypted (e.g. the keystore key was lost): keeping it is useless. */
    private fun MutablePreferences.passwordDecrypts(): Boolean =
        this[SettingsKeys.SERVER_PASSWORD_ENCRYPTED]?.let(cipher::decrypt) != null

    private fun MutablePreferences.putEncrypted(key: Preferences.Key<String>, value: String?) {
        if (value.isNullOrEmpty()) remove(key) else this[key] = cipher.encrypt(value)
    }
}
