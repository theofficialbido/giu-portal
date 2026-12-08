package app.giuportal.di

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import app.giuportal.BuildConfig
import app.giuportal.core.data.reminders.ReminderNotifier
import app.giuportal.core.data.sync.Notifier
import app.giuportal.core.data.update.UpdateConfig
import app.giuportal.core.data.update.UpdateNotifier
import app.giuportal.core.data.wipe.WipeHook
import app.giuportal.notify.AppNotifier
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    fun notifier(impl: AppNotifier): Notifier = impl

    @Provides
    fun reminderNotifier(impl: AppNotifier): ReminderNotifier = impl

    @Provides
    fun updateNotifier(impl: AppNotifier): UpdateNotifier = impl

    /** The updater reads this build's version and its release source from BuildConfig. */
    @Provides
    @Singleton
    fun updateConfig(): UpdateConfig =
        UpdateConfig(repo = BuildConfig.UPDATE_REPO, versionName = BuildConfig.VERSION_NAME, appName = "GIU-Portal")

    /** Logout removes pending notifications too ("New grade posted" shouldn't outlive the account). */
    @Provides
    @IntoSet
    fun notificationsWipeHook(
        @ApplicationContext context: Context,
    ): WipeHook = WipeHook { NotificationManagerCompat.from(context).cancelAll() }
}
