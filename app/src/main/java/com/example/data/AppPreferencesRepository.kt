package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "ubuntudroid_prefs")

enum class UbuntuRelease(
    val id: String,
    val codename: String,
    val displayName: String,
    val version: String,
    val baseReleaseDir: String
) {
    NOBLE_24_04(
        id = "noble",
        codename = "noble",
        displayName = "Ubuntu 24.04 LTS Noble Numbat",
        version = "24.04",
        baseReleaseDir = "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/"
    ),
    JAMMY_22_04(
        id = "jammy",
        codename = "jammy",
        displayName = "Ubuntu 22.04 LTS Jammy Jellyfish",
        version = "22.04",
        baseReleaseDir = "https://cdimage.ubuntu.com/ubuntu-base/releases/jammy/release/"
    )
}

enum class PreferredBackendMode {
    AUTO,
    CHROOT,
    PROOT
}

data class AppPreferences(
    val setupCompleted: Boolean = false,
    val selectedRelease: UbuntuRelease = UbuntuRelease.NOBLE_24_04,
    val preferredBackendMode: PreferredBackendMode = PreferredBackendMode.AUTO,
    val defaultLinuxUser: String = "ubuntu",
    val terminalFontSizeSp: Int = 13,
    val restoreSessionsOnLaunch: Boolean = true,
    val httpProxy: String = "",
    val httpsProxy: String = "",
    val noProxy: String = "localhost,127.0.0.1",
    val safTreeUri: String = ""
)

class AppPreferencesRepository(private val context: Context) {
    private object Keys {
        val SETUP_COMPLETED = booleanPreferencesKey("setup_completed")
        val SELECTED_RELEASE = stringPreferencesKey("selected_release")
        val PREFERRED_BACKEND = stringPreferencesKey("preferred_backend")
        val DEFAULT_LINUX_USER = stringPreferencesKey("default_linux_user")
        val TERMINAL_FONT_SIZE = intPreferencesKey("terminal_font_size")
        val RESTORE_SESSIONS = booleanPreferencesKey("restore_sessions")
        val HTTP_PROXY = stringPreferencesKey("http_proxy")
        val HTTPS_PROXY = stringPreferencesKey("https_proxy")
        val NO_PROXY = stringPreferencesKey("no_proxy")
        val SAF_TREE_URI = stringPreferencesKey("saf_tree_uri")
    }

    val preferences: Flow<AppPreferences> = context.dataStore.data.map { prefs ->
        val releaseId = prefs[Keys.SELECTED_RELEASE] ?: UbuntuRelease.NOBLE_24_04.id
        val backendName = prefs[Keys.PREFERRED_BACKEND] ?: PreferredBackendMode.AUTO.name
        AppPreferences(
            setupCompleted = prefs[Keys.SETUP_COMPLETED] ?: false,
            selectedRelease = UbuntuRelease.entries.firstOrNull { it.id == releaseId }
                ?: UbuntuRelease.NOBLE_24_04,
            preferredBackendMode = runCatching { PreferredBackendMode.valueOf(backendName) }
                .getOrDefault(PreferredBackendMode.AUTO),
            defaultLinuxUser = prefs[Keys.DEFAULT_LINUX_USER] ?: "ubuntu",
            terminalFontSizeSp = (prefs[Keys.TERMINAL_FONT_SIZE] ?: 13).coerceIn(9, 24),
            restoreSessionsOnLaunch = prefs[Keys.RESTORE_SESSIONS] ?: true,
            httpProxy = prefs[Keys.HTTP_PROXY] ?: "",
            httpsProxy = prefs[Keys.HTTPS_PROXY] ?: "",
            noProxy = prefs[Keys.NO_PROXY] ?: "localhost,127.0.0.1",
            safTreeUri = prefs[Keys.SAF_TREE_URI] ?: ""
        )
    }

    suspend fun setSetupCompleted(completed: Boolean) {
        context.dataStore.edit { it[Keys.SETUP_COMPLETED] = completed }
    }

    suspend fun setSelectedRelease(release: UbuntuRelease) {
        context.dataStore.edit { it[Keys.SELECTED_RELEASE] = release.id }
    }

    suspend fun setPreferredBackendMode(mode: PreferredBackendMode) {
        context.dataStore.edit { it[Keys.PREFERRED_BACKEND] = mode.name }
    }

    suspend fun setDefaultLinuxUser(username: String) {
        val clean = username.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "")
        if (clean.isNotEmpty()) {
            context.dataStore.edit { it[Keys.DEFAULT_LINUX_USER] = clean }
        }
    }

    suspend fun setTerminalFontSizeSp(sizeSp: Int) {
        context.dataStore.edit { it[Keys.TERMINAL_FONT_SIZE] = sizeSp.coerceIn(9, 24) }
    }

    suspend fun setRestoreSessions(restore: Boolean) {
        context.dataStore.edit { it[Keys.RESTORE_SESSIONS] = restore }
    }

    suspend fun setProxyConfig(httpProxy: String, httpsProxy: String, noProxy: String) {
        context.dataStore.edit {
            it[Keys.HTTP_PROXY] = httpProxy.trim()
            it[Keys.HTTPS_PROXY] = httpsProxy.trim()
            it[Keys.NO_PROXY] = noProxy.trim().ifEmpty { "localhost,127.0.0.1" }
        }
    }

    suspend fun setSafTreeUri(uri: String) {
        context.dataStore.edit { it[Keys.SAF_TREE_URI] = uri }
    }
}
