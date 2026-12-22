package app.giuportal.core.data.auth

import app.giuportal.core.data.CmsEndpoints
import app.giuportal.core.data.session.Session
import app.giuportal.core.data.settings.SettingsRepository
import app.giuportal.core.data.sync.SyncScheduler
import app.giuportal.core.security.VaultSecrets
import app.giuportal.core.security.VaultStore
import app.giuportal.network.BlockedRequestException
import app.giuportal.network.CertificateProblem
import app.giuportal.network.HostPolicy
import app.giuportal.network.NtlmAuthenticator
import app.giuportal.network.PageFetcher
import app.giuportal.network.PageResult
import app.giuportal.network.certificateProblem
import app.giuportal.network.ntlm.NtlmCredentials
import app.giuportal.network.ntlm.NtlmCrypto
import app.giuportal.network.ntlm.NtlmException
import app.giuportal.parser.Pages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.inject.Inject
import javax.inject.Singleton

sealed interface LoginResult {
    data object Success : LoginResult

    data object InvalidCredentials : LoginResult

    /** The server's TLS certificate didn't match the pins: possible interception. */
    data object PinMismatch : LoginResult

    /** The server asked for something we refuse (no NTLMv2, a redirect off-allowlist...). */
    data class Refused(
        val reason: String,
    ) : LoginResult

    data class NetworkError(
        val reason: String,
    ) : LoginResult
}

/** The Windows domain GIU's IIS reports in its NTLM challenge (MsvAvNbDomainName). */
const val GIU_DOMAIN = "GIUAS"

@Singleton
class AuthRepository
    @Inject
    constructor(
        private val client: OkHttpClient,
        private val vault: VaultStore,
        private val session: Session,
        private val settings: SettingsRepository,
        private val scheduler: SyncScheduler,
    ) {
        /**
         * Hashes [password] (then zeroes it), proves the credentials against the CMS home page, and only then creates the
         * vault. Nothing is written if login fails.
         */
        suspend fun login(
            identity: String,
            password: CharArray,
            /** The release notes a new sign-in counts as read: someone new has nothing to catch up on. */
            whatsNewVersion: Int = 0,
        ): LoginResult =
            withContext(Dispatchers.Default) {
                // GIU accounts live in the GIUAS domain: a bare "name" means GIUAS\name. Anything with a
                // backslash or an @ is used as typed.
                val typed = identity.trim()
                val qualified = if ('\\' in typed || '@' in typed) typed else "$GIU_DOMAIN\\$typed"
                val (user, domain) = NtlmCredentials.parseIdentity(qualified)
                val ntHash = NtlmCrypto.ntHash(password)
                password.fill('\u0000')
                val candidate = NtlmCredentials(user, domain, ntHash)
                try {
                    if (user.isBlank()) return@withContext LoginResult.InvalidCredentials
                    // NTLM authenticates the TCP connection, so the probe gets its own pool: sharing the app's would let
                    // it ride a socket a previous session already signed in, and any password would then "verify".
                    val probePool = ConnectionPool()
                    val probe =
                        client
                            .newBuilder()
                            .connectionPool(probePool)
                            .authenticator(
                                NtlmAuthenticator({ candidate }, HostPolicy.Giu),
                            ).build()
                    val result =
                        try {
                            verify(PageFetcher(probe))
                        } finally {
                            probePool.evictAll()
                        }
                    if (result == LoginResult.Success) {
                        val dbKey = ByteArray(32).also(SecureRandom()::nextBytes)
                        val secrets = VaultSecrets(user, domain, ntHash.copyOf(), dbKey)
                        session.discardStaleDatabase()
                        vault.storeDevice(secrets)
                        settings.update {
                            it.copy(
                                appLock = false,
                                backgroundSync = false,
                                whatsNewSeen = maxOf(it.whatsNewSeen, whatsNewVersion),
                            )
                        }
                        session.unlock(secrets)
                    }
                    result
                } finally {
                    candidate.wipe()
                    ntHash.fill(0)
                }
            }

        @Suppress("SwallowedException") // each failure is mapped to a LoginResult the UI explains; nothing is lost
        private suspend fun verify(fetcher: PageFetcher): LoginResult =
            try {
                when (val page = fetcher.get(CmsEndpoints.HOME)) {
                    is PageResult.Page -> {
                        if (Pages.isSignedOut(Pages.parse(page.html, page.url.toString()))) {
                            LoginResult.InvalidCredentials
                        } else {
                            LoginResult.Success
                        }
                    }

                    PageResult.Unauthorized -> {
                        LoginResult.InvalidCredentials
                    }

                    is PageResult.HttpError -> {
                        LoginResult.NetworkError("Its server has a problem (HTTP ${page.code}). Try again later.")
                    }
                }
            } catch (e: NtlmException) {
                LoginResult.Refused(e.message ?: "NTLM error")
            } catch (e: BlockedRequestException) {
                LoginResult.Refused(e.message ?: "Blocked request")
            } catch (e: IOException) {
                when (e.certificateProblem()) {
                    CertificateProblem.UNTRUSTED -> {
                        LoginResult.PinMismatch
                    }

                    CertificateProblem.DATE -> {
                        LoginResult.Refused(
                            "GIU's certificate isn't valid today. Check this phone's date and time. " +
                                "If they're right, someone may be intercepting this network.",
                        )
                    }

                    null -> {
                        LoginResult.NetworkError(describe(e))
                    }
                }
            }

        private fun describe(e: IOException): String =
            when (e) {
                is UnknownHostException, is ConnectException, is NoRouteToHostException -> {
                    "Check your internet connection."
                }

                // Includes SocketTimeoutException.
                is InterruptedIOException -> {
                    "It took too long to answer. Try again."
                }

                else -> {
                    "The connection failed. Try again."
                }
            }

        /** Opens a device-protected vault (app lock off). */
        fun unlockDevice() = session.unlock(vault.openDevice())

        /** Unlock with app lock on: [userDecryptCipher] → BiometricPrompt → [completeUnlock]. */
        fun userDecryptCipher(): Cipher = vault.userDecryptCipher()

        fun completeUnlock(authenticated: Cipher) = session.unlock(vault.openUser(authenticated))

        /**
         * The vault is user-protected only when the lock is on AND background sync is off: unattended sync needs a key
         * that works without authentication. So whether a cipher is needed depends on both settings.
         */
        suspend fun lockNeedsCipher(): Boolean = !settings.settings.first().backgroundSync

        /** Turning the app lock on: [userEncryptCipher] → BiometricPrompt → [completeEnableLock]. */
        fun userEncryptCipher(): Cipher = vault.userEncryptCipher()

        /** [authenticated] is null when background sync is on (the lock then gates the UI, see Settings). */
        suspend fun completeEnableLock(authenticated: Cipher?) {
            val secrets = checkNotNull(session.secrets()) { "unlock first" }
            if (authenticated != null) vault.storeUser(authenticated, secrets)
            settings.update { it.copy(appLock = true) }
        }

        suspend fun disableLock() {
            val secrets = checkNotNull(session.secrets()) { "unlock first" }
            vault.storeDevice(secrets)
            settings.update { it.copy(appLock = false) }
        }

        /** Turning background sync on re-wraps the vault with the device key, even if the lock is on. */
        suspend fun enableBackgroundSync() {
            val secrets = checkNotNull(session.secrets()) { "unlock first" }
            vault.storeDevice(secrets)
            settings.update { it.copy(backgroundSync = true) }
            scheduler.schedule(settings.settings.first().syncIntervalHours)
        }

        /** Turning it off with the lock on moves the vault back to the user key, hence the authenticated cipher. */
        suspend fun disableBackgroundSync(authenticated: Cipher?) {
            val secrets = checkNotNull(session.secrets()) { "unlock first" }
            if (settings.settings.first().appLock) {
                vault.storeUser(
                    checkNotNull(authenticated) { "authenticate first" },
                    secrets,
                )
            }
            settings.update { it.copy(backgroundSync = false) }
            // Last: if a step above failed the setting still says sync is on, so the work must keep running.
            scheduler.cancel()
        }

        suspend fun setSyncInterval(hours: Int) {
            settings.update { it.copy(syncIntervalHours = hours.coerceIn(1, 24)) }
            if (settings.settings.first().backgroundSync) scheduler.schedule(hours)
        }
    }
