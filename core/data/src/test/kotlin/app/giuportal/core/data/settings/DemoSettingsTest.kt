package app.giuportal.core.data.settings

import androidx.datastore.core.DataStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DemoSettingsTest {
    private class FakeStore(
        initial: AppSettings,
    ) : DataStore<AppSettings> {
        val state = MutableStateFlow(initial)
        override val data = state

        override suspend fun updateData(transform: suspend (t: AppSettings) -> AppSettings): AppSettings =
            transform(state.value).also { state.value = it }
    }

    private val real = AppSettings(nickname = "Real", themePreset = "ocean")

    @Test
    fun `the demo starts from the real settings but never writes them`() =
        runTest {
            val store = FakeStore(real)
            val repo = SettingsRepository(store)

            repo.beginDemo { it.copy(nickname = "Nour") }
            assertThat(repo.settings.first().nickname).isEqualTo("Nour")
            assertThat(repo.settings.first().themePreset).isEqualTo("ocean")

            repo.update { it.copy(courseOrder = listOf("CSEN601"), readNotifications = listOf("demo-n1")) }
            assertThat(repo.settings.first().courseOrder).containsExactly("CSEN601")
            assertThat(store.state.value).isEqualTo(real)

            repo.endDemo()
            assertThat(repo.settings.first()).isEqualTo(real)
        }

    @Test
    fun `update preferences changed in the demo are kept`() =
        runTest {
            val store = FakeStore(real)
            val repo = SettingsRepository(store)

            repo.beginDemo { it }
            repo.update { it.copy(nickname = "Demo", updates = it.updates.copy(autoCheck = false)) }
            repo.endDemo()

            assertThat(store.state.value.updates.autoCheck).isFalse()
            assertThat(store.state.value.nickname).isEqualTo("Real")
        }
}
