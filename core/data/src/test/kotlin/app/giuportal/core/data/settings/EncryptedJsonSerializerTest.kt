package app.giuportal.core.data.settings

import androidx.datastore.core.CorruptionException
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import javax.crypto.KeyGenerator

class EncryptedJsonSerializerTest {
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val serializer =
        EncryptedJsonSerializer(AppSettings.serializer(), AppSettings(), { key }, "aad".toByteArray())

    private suspend fun write(settings: AppSettings) =
        ByteArrayOutputStream()
            .also {
                serializer.writeTo(settings, it)
            }.toByteArray()

    @Test
    fun `round-trips settings`() =
        runTest {
            val settings = AppSettings(appLock = true, lockGraceSeconds = 300, mailUrl = "https://mail.example/")
            assertThat(serializer.readFrom(write(settings).inputStream())).isEqualTo(settings)
        }

    @Test
    fun `file is ciphertext`() =
        runTest {
            val bytes = write(AppSettings(mailUrl = "https://very-identifiable.example/"))
            assertThat(String(bytes, Charsets.ISO_8859_1)).doesNotContain("identifiable")
            assertThat(String(bytes, Charsets.ISO_8859_1)).doesNotContain("appLock")
        }

    @Test
    fun `empty file reads as defaults`() =
        runTest {
            assertThat(serializer.readFrom(ByteArray(0).inputStream())).isEqualTo(AppSettings())
        }

    @Test
    fun `tampered file is reported as corruption (and replaced with defaults by DataStore)`() =
        runTest {
            val bytes = write(AppSettings()).also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
            assertThrows(CorruptionException::class.java) {
                kotlinx.coroutines.runBlocking { serializer.readFrom(bytes.inputStream()) }
            }
        }

    @Test
    fun `a different key can't read it`() =
        runTest {
            val other = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
            val reader =
                EncryptedJsonSerializer(AppSettings.serializer(), AppSettings(), { other }, "aad".toByteArray())
            val bytes = write(AppSettings())
            assertThrows(CorruptionException::class.java) {
                kotlinx.coroutines.runBlocking { reader.readFrom(bytes.inputStream()) }
            }
        }
}
