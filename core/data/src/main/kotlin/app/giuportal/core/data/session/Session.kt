package app.giuportal.core.data.session

import android.content.Context
import app.giuportal.core.data.db.GiuDatabase
import app.giuportal.core.security.Protection
import app.giuportal.core.security.VaultSecrets
import app.giuportal.core.security.VaultStore
import app.giuportal.network.InMemoryCookieJar
import app.giuportal.network.ntlm.NtlmCredentialSource
import app.giuportal.network.ntlm.NtlmCredentials
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SessionState {
    data object LoggedOut : SessionState

    /** The vault exists but the UI is locked. [protection] says how to open it. */
    data class Locked(
        val protection: Protection,
    ) : SessionState

    data object Unlocked : SessionState
}

/** Thrown when data is requested while the vault is closed. */
class LockedException : IllegalStateException("The app is locked")

/**
 * Holds the decrypted secrets while they're needed, and nothing otherwise. Closing zeroes the NT hash, closes the
 * database (whose key is also zeroed) and drops the session cookies.
 *
 * Two kinds of holder: the UI ([unlock]/[lock]) and background sync ([acquireBackground]/[releaseBackground]). The
 * vault stays open while either needs it; background access only works with a device-protected vault, i.e. when the
 * user chose background sync (see Settings for that tradeoff).
 */
@Singleton
class Session
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val vault: VaultStore,
        private val cookieJar: InMemoryCookieJar,
    ) : NtlmCredentialSource {
        private val _state = MutableStateFlow(initialState())
        val state: StateFlow<SessionState> = _state.asStateFlow()

        private val databaseState = MutableStateFlow<GiuDatabase?>(null)

        /** The open database, or null while closed. Repositories observe this. */
        val databaseFlow: StateFlow<GiuDatabase?> = databaseState.asStateFlow()

        private var secrets: VaultSecrets? = null
        private var credentials: NtlmCredentials? = null
        private var backgroundUsers = 0

        private val demoState = MutableStateFlow(false)

        /**
         * True while the demo account is open: an in-memory database of invented data, no vault, no credentials, and
         * nothing fetched (the HTTP client refuses every request while this is true).
         */
        val demo: StateFlow<Boolean> = demoState.asStateFlow()

        @Synchronized
        override fun current(): NtlmCredentials? = credentials

        fun database(): GiuDatabase? = databaseState.value

        fun requireDatabase(): GiuDatabase = databaseState.value ?: throw LockedException()

        /** For re-wrapping the vault when lock or sync settings change. Only valid while open. */
        @Synchronized
        internal fun secrets(): VaultSecrets? = secrets

        @Synchronized
        fun unlock(opened: VaultSecrets) {
            if (secrets != null) {
                // Already open for background sync: keep that instance, drop the duplicate.
                opened.wipe()
            } else {
                open(opened)
            }
            _state.value = SessionState.Unlocked
        }

        /**
         * Opens the demo account on [database] (in memory, already filled). Only from the sign-in screen: never while a
         * real account is signed in or locked, so demo data can't mix with it.
         */
        @Synchronized
        fun startDemo(database: GiuDatabase): Boolean {
            if (_state.value != SessionState.LoggedOut || vault.exists() || databaseState.value != null) {
                database.close()
                return false
            }
            demoState.value = true
            databaseState.value = database
            _state.value = SessionState.Unlocked
            return true
        }

        /** Leaves the demo: the in-memory database and everything in it are gone, and sign-in shows again. */
        @Synchronized
        fun endDemo() {
            if (!demoState.value) return
            close()
            demoState.value = false
            _state.value = initialState()
        }

        @Synchronized
        fun lock() {
            // The demo has nothing to protect and no vault to reopen: it stays open until "Exit demo".
            if (demoState.value) return
            if (_state.value != SessionState.Unlocked) return
            if (backgroundUsers == 0) close()
            _state.value = initialState()
        }

        /** Opens a device-protected vault for a sync run without unlocking the UI. False if that isn't possible. */
        @Synchronized
        fun acquireBackground(): Boolean {
            if (demoState.value) return false
            if (secrets == null) {
                if (vault.protection() != Protection.DEVICE) return false
                open(vault.openDevice())
            }
            backgroundUsers++
            return true
        }

        @Synchronized
        fun releaseBackground() {
            backgroundUsers = (backgroundUsers - 1).coerceAtLeast(0)
            if (backgroundUsers == 0 && _state.value != SessionState.Unlocked) close()
        }

        /** Logout: closes everything regardless of holders. */
        @Synchronized
        fun forceClose() {
            backgroundUsers = 0
            demoState.value = false
            close()
            _state.value = initialState()
        }

        /**
         * Deletes a database left behind by an earlier session (a wipe that was interrupted between the vault and the
         * files). A new login makes a new database key, so that file could never be opened and every query would fail.
         */
        @Synchronized
        fun discardStaleDatabase() {
            if (databaseState.value != null) return
            val db = GiuDatabase.file(context)
            listOf("", "-wal", "-shm", "-journal").forEach { File(db.path + it).delete() }
        }

        /** Re-reads the vault state after it was created, re-wrapped or deleted. */
        @Synchronized
        fun refreshState() {
            if (!vault.exists()) close()
            if (_state.value != SessionState.Unlocked || !vault.exists()) _state.value = initialState()
        }

        private fun open(opened: VaultSecrets) {
            close()
            secrets = opened
            credentials = NtlmCredentials(opened.user, opened.domain, opened.ntHash)
            databaseState.value = GiuDatabase.open(context, opened.databaseKey.copyOf())
        }

        private fun close() {
            credentials?.wipe()
            credentials = null
            secrets?.wipe()
            secrets = null
            // Publish "no database" before closing it, so observers switch away first instead of re-querying a closed one.
            val db = databaseState.value
            databaseState.value = null
            db?.close()
            cookieJar.clear()
        }

        private fun initialState(): SessionState =
            vault.protection()?.let { SessionState.Locked(it) } ?: SessionState.LoggedOut
    }
