package app.giuportal.core.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import app.giuportal.core.data.reminders.ReminderStore
import app.giuportal.core.data.reminders.Reminders
import app.giuportal.core.data.session.Session
import app.giuportal.core.data.settings.AppSettings
import app.giuportal.core.data.settings.EncryptedJsonSerializer
import app.giuportal.core.data.settings.replacementSettings
import app.giuportal.core.data.sync.WidgetRefresher
import app.giuportal.core.data.update.UpdateClient
import app.giuportal.core.data.update.UpdateConfig
import app.giuportal.core.data.wipe.WipeHook
import app.giuportal.core.security.BiometricGate
import app.giuportal.core.security.KeyAliases
import app.giuportal.core.security.KeystoreKeys
import app.giuportal.core.security.VaultStore
import app.giuportal.network.GiuHttpClient
import app.giuportal.network.HostPolicy
import app.giuportal.network.InMemoryCookieJar
import app.giuportal.network.NetworkConfig
import app.giuportal.network.PageFetcher
import app.giuportal.network.UpdateFetcher
import app.giuportal.network.UpdateHttpClient
import app.giuportal.network.UpdateNetworkConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import dagger.multibindings.Multibinds
import okhttp3.OkHttpClient
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides @Singleton
    fun keystoreKeys(
        @ApplicationContext context: Context,
    ) = KeystoreKeys(context)

    @Provides @Singleton
    fun vaultStore(
        @ApplicationContext context: Context,
        keys: KeystoreKeys,
    ) = VaultStore(File(context.noBackupFilesDir, "vault.bin"), keys)

    @Provides @Singleton
    fun cookieJar() = InMemoryCookieJar(HostPolicy.Giu)

    @Provides @Singleton
    fun okHttpClient(
        session: Session,
        cookieJar: InMemoryCookieJar,
    ): OkHttpClient =
        GiuHttpClient.create(
            credentials = session,
            cookieJar = cookieJar,
            // The demo account never contacts GIU: every request is refused while it is open.
            config = NetworkConfig(offline = { session.demo.value }),
        )

    @Provides @Singleton
    fun pageFetcher(client: OkHttpClient) = PageFetcher(client)

    /** The updater's own client and allowlist (GitHub only); it shares nothing with the portal client above. */
    @Provides @Singleton @UpdateClient
    fun updateFetcher(config: UpdateConfig): UpdateFetcher =
        UpdateFetcher(UpdateHttpClient.create(UpdateNetworkConfig(userAgent = config.userAgent)))

    @Provides @Singleton
    fun settingsStore(
        @ApplicationContext context: Context,
        keys: KeystoreKeys,
        vault: VaultStore,
    ): DataStore<AppSettings> =
        DataStoreFactory.create(
            serializer =
                EncryptedJsonSerializer(
                    serializer = AppSettings.serializer(),
                    defaultValue = AppSettings(),
                    key = { keys.getOrCreate(KeyAliases.SETTINGS, requireUserAuth = false) },
                    aad = "giu.settings.v1".encodeToByteArray(),
                ),
            corruptionHandler =
                ReplaceFileCorruptionHandler {
                    replacementSettings(
                        signedIn = vault.exists(),
                        canAuthenticate = BiometricGate.availability(context) == null,
                    )
                },
            produceFile = { File(context.noBackupFilesDir, "settings.enc") },
        )
}

@Module
@InstallIn(SingletonComponent::class)
abstract class WipeHooksModule {
    @Multibinds
    abstract fun wipeHooks(): Set<WipeHook>

    @Multibinds
    abstract fun widgetRefreshers(): Set<WidgetRefresher>
}

@Module
@InstallIn(SingletonComponent::class)
object RemindersModule {
    /** Logout cancels the pending reminder alarm and deletes the plan (the key goes with KeyAliases.ALL). */
    @Provides
    @IntoSet
    fun remindersWipeHook(
        reminders: Reminders,
        store: ReminderStore,
    ): WipeHook =
        WipeHook {
            reminders.cancel()
            store.clear()
        }
}
