package app.giuportal.core.data

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.giuportal.core.data.session.Session
import app.giuportal.core.data.session.SessionState
import app.giuportal.core.data.wipe.WipeManager
import app.giuportal.core.security.KeyAliases
import app.giuportal.core.security.KeystoreKeys
import app.giuportal.core.security.VaultSecrets
import app.giuportal.core.security.VaultStore
import app.giuportal.network.HostPolicy
import app.giuportal.network.InMemoryCookieJar
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** On a real device, with the real Keystore: logout leaves no file and no key behind. */
@RunWith(AndroidJUnit4::class)
class WipeInstrumentedTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun wipeRemovesVaultKeysDatabaseAndFiles() =
        runBlocking {
            val keys = KeystoreKeys(context)
            val vault = VaultStore(File(context.noBackupFilesDir, "vault.bin"), keys)
            val session = Session(context, vault, InMemoryCookieJar(HostPolicy.Giu))
            val secrets = VaultSecrets("student", "GIU", ByteArray(16) { 1 }, ByteArray(32) { 2 })
            vault.storeDevice(secrets)
            session.unlock(vault.openDevice())
            keys.getOrCreate(KeyAliases.SETTINGS)
            File(context.noBackupFilesDir, "downloads").apply { mkdirs() }.resolve("lecture.pdf").writeText("%PDF")
            File(context.cacheDir, "tmp").writeText("x")

            WipeManager(context, session, vault, keys, emptySet()).wipeEverything()

            assertThat(session.state.value).isEqualTo(SessionState.LoggedOut)
            assertThat(session.current()).isNull()
            KeyAliases.ALL.forEach { assertThat(keys.exists(it)).isFalse() }
            assertThat(WipeManager(context, session, vault, keys, emptySet()).leftovers()).isEmpty()
            assertThat(context.databaseList().toList()).isEmpty()
        }

    @Test
    fun databaseFileIsCiphertext() {
        val keys = KeystoreKeys(context)
        val vault = VaultStore(File(context.noBackupFilesDir, "vault.bin"), keys)
        val session = Session(context, vault, InMemoryCookieJar(HostPolicy.Giu))
        vault.storeDevice(VaultSecrets("student", "GIU", ByteArray(16), ByteArray(32) { 9 }))
        session.unlock(vault.openDevice())
        runBlocking {
            session.database()!!.cache().put(
                app.giuportal.core.data.db
                    .PageCacheEntity("grades", "{\"secret\":\"A+\"}", 0, "h", 1),
            )
        }
        session.lock()

        val header = File(context.noBackupFilesDir, "giu.db").readBytes().copyOfRange(0, 16)
        // A plain SQLite file starts with "SQLite format 3\0"; SQLCipher's first page is random-looking.
        assertThat(String(header, Charsets.US_ASCII)).isNotEqualTo("SQLite format 3\u0000")
        runBlocking { WipeManager(context, session, vault, keys, emptySet()).wipeEverything() }
    }
}
