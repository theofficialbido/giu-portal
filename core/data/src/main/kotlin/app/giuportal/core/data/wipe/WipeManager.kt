package app.giuportal.core.data.wipe

import android.content.Context
import androidx.work.WorkManager
import app.giuportal.core.data.session.Session
import app.giuportal.core.security.KeystoreKeys
import app.giuportal.core.security.VaultStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Other modules (notifications, widget) register what they need cleared on logout. */
fun interface WipeHook {
    suspend fun onWipe()
}

/**
 * Logout = wipe. Removes, in order: pending work, everything registered as a [WipeHook] (notifications, widget state),
 * the in-memory session, the vault and every Keystore key, the database, settings, downloads and caches.
 * The app restarts afterwards so no in-memory singleton survives.
 */
@Singleton
class WipeManager
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val session: Session,
        private val vault: VaultStore,
        private val keys: KeystoreKeys,
        private val hooks: Set<@JvmSuppressWildcards WipeHook>,
    ) {
        suspend fun wipeEverything() =
            withContext(Dispatchers.IO) {
                WorkManager.getInstance(context).run {
                    cancelAllWork()
                    pruneWork()
                }
                hooks.forEach { runCatching { it.onWipe() } }
                session.forceClose()
                vault.delete()
                keys.deleteAll()
                listOf(context.noBackupFilesDir, context.filesDir, context.cacheDir, context.codeCacheDir)
                    .forEach(::deleteContents)
                File(context.applicationInfo.dataDir, "databases").let(::deleteContents)
                session.refreshState()
            }

        /** Lists whatever is left, for the wipe test and the Settings "verify" row. */
        fun leftovers(): List<String> =
            listOf(context.noBackupFilesDir, context.filesDir, context.cacheDir)
                .flatMap { dir ->
                    dir
                        .walkTopDown()
                        .filter { it.isFile }
                        .map { it.relativeTo(context.dataDir).path }
                        .toList()
                }

        private fun deleteContents(dir: File) {
            dir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }
