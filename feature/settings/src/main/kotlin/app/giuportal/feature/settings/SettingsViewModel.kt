package app.giuportal.feature.settings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.giuportal.core.data.auth.AuthRepository
import app.giuportal.core.data.demo.DemoMode
import app.giuportal.core.data.settings.AppSettings
import app.giuportal.core.data.settings.NotificationPrefs
import app.giuportal.core.data.settings.SettingsRepository
import app.giuportal.core.data.settings.ThemeMode
import app.giuportal.core.data.sync.WidgetRefresher
import app.giuportal.core.data.update.UpdateRepository
import app.giuportal.core.data.update.UpdateStatus
import app.giuportal.core.data.wipe.WipeManager
import app.giuportal.core.security.KeyAliases
import app.giuportal.core.security.KeystoreKeys
import app.giuportal.core.security.RootCheck
import app.giuportal.model.SlotTimings
import app.giuportal.model.theme.Themes
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.crypto.Cipher
import javax.inject.Inject
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED as DISABLED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED as ENABLED

private const val MAX_URL_LENGTH = 300
private const val MAX_NICKNAME = 30

/** The widget receiver ships disabled; this toggles it. Named by string so :feature:settings doesn't depend on :widget. */
private const val WIDGET_RECEIVER = "app.giuportal.widget.NextSlotWidgetReceiver"

@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val settingsRepository: SettingsRepository,
        private val auth: AuthRepository,
        private val wipe: WipeManager,
        private val keys: KeystoreKeys,
        private val widgets: Set<@JvmSuppressWildcards WidgetRefresher>,
        private val updates: UpdateRepository,
        private val demoMode: DemoMode,
    ) : ViewModel() {
        val settings: StateFlow<AppSettings> =
            settingsRepository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

        // ---- Demo account ------------------------------------------------------------------------------------------

        /** True while the invented demo account is open: account, lock, sync and alert settings don't apply. */
        val demo: StateFlow<Boolean> = demoMode.active

        fun exitDemo() = viewModelScope.launch { demoMode.exit() }

        // ---- Updates -----------------------------------------------------------------------------------------------

        val updateStatus: StateFlow<UpdateStatus> = updates.status
        val currentVersion: String get() = updates.currentVersion

        fun checkForUpdates() = viewModelScope.launch { updates.check(manual = true) }

        fun setAutoUpdateCheck(enabled: Boolean) = viewModelScope.launch { updates.setAutoCheck(enabled) }

        private val _message = MutableStateFlow<String?>(null)
        val message: StateFlow<String?> = _message.asStateFlow()

        val rootIndicators: List<String> = RootCheck.indicators()

        // ---- Appearance: colour theme -------------------------------------------------------------------------
        // Saved at once and drawn at once (MainActivity reads the settings flow); the widget redraws in the new accent.

        /** A preset (Marigold, Ocean, …); picking one turns wallpaper colours off. */
        fun setThemePreset(id: String) =
            viewModelScope.launch {
                settingsRepository.update { it.copy(themePreset = id, wallpaperColors = false) }
                refreshWidgets()
            }

        /** The Custom theme with [accent]; contrast is enforced when it is derived ([Themes.custom]). */
        fun setCustomAccent(accent: Int) =
            viewModelScope.launch {
                settingsRepository.update {
                    it.copy(themePreset = Themes.CUSTOM, themeAccent = accent, wallpaperColors = false)
                }
                refreshWidgets()
            }

        fun setWallpaperColors(enabled: Boolean) =
            viewModelScope.launch {
                settingsRepository.update { it.copy(wallpaperColors = enabled) }
                refreshWidgets()
            }

        private suspend fun refreshWidgets() = widgets.forEach { runCatching { it.refresh() } }

        // ---- everything else ------------------------------------------------------------------------------------

        fun keyLocation(): String {
            val alias = if (keys.exists(KeyAliases.VAULT_USER)) KeyAliases.VAULT_USER else KeyAliases.VAULT_DEVICE
            return runCatching { keys.securityLevel(alias) }.getOrDefault("unknown")
        }

        /** A cipher for the prompt when the vault will move to the user key; null means a plain confirmation. */
        suspend fun cipherForEnableLock(): Result<Cipher?> =
            runCatching { if (auth.lockNeedsCipher()) auth.userEncryptCipher() else null }

        fun completeEnableLock(authenticated: Cipher?) =
            viewModelScope.launch {
                runCatching { auth.completeEnableLock(authenticated) }
                    .onFailure { _message.value = "Couldn't turn the lock on: ${it.message}" }
            }

        fun disableLock() =
            viewModelScope.launch {
                runCatching { auth.disableLock() }.onFailure {
                    _message.value =
                        "Couldn't turn the lock off: ${it.message}"
                }
            }

        fun enableBackgroundSync() =
            viewModelScope.launch {
                runCatching { auth.enableBackgroundSync() }.onFailure {
                    _message.value =
                        "Couldn't turn sync on: ${it.message}"
                }
            }

        /** With the lock on, turning sync off moves the vault back to the user key: needs an authenticated cipher. */
        fun cipherForDisableSync(): Result<Cipher?> =
            runCatching { if (settings.value.appLock) auth.userEncryptCipher() else null }

        fun disableBackgroundSync(authenticated: Cipher?) =
            viewModelScope.launch {
                runCatching { auth.disableBackgroundSync(authenticated) }
                    .onFailure { _message.value = "Couldn't turn sync off: ${it.message}" }
            }

        fun setSyncInterval(hours: Int) = viewModelScope.launch { auth.setSyncInterval(hours) }

        fun setNotifications(enabled: Boolean) =
            viewModelScope.launch { settingsRepository.update { it.copy(notifications = enabled) } }

        fun setWidget(enabled: Boolean) =
            viewModelScope.launch {
                settingsRepository.update { it.copy(widget = enabled) }
                context.packageManager.setComponentEnabledSetting(
                    ComponentName(context.packageName, WIDGET_RECEIVER),
                    if (enabled) ENABLED else DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
                widgets.forEach { runCatching { it.refresh() } }
                if (enabled) {
                    _message.value =
                        "Widget is on. To add it, long-press your home screen, then choose Widgets and GIU Portal."
                }
            }

        fun setNickname(name: String) =
            viewModelScope.launch { settingsRepository.update { it.copy(nickname = name.trim().take(MAX_NICKNAME)) } }

        fun setNotify(transform: (NotificationPrefs) -> NotificationPrefs) =
            viewModelScope.launch { settingsRepository.update { it.copy(notify = transform(it.notify)) } }

        /** Custom timings (Ramadan, a moved period); syncs stop overwriting them until [resetSlotTimings]. */
        fun setSlotTimings(timings: SlotTimings) =
            viewModelScope.launch {
                settingsRepository.update { it.copy(slotTimings = timings, slotTimingsAuto = false) }
                refreshWidgets()
            }

        /** Back to the portal's own timings (or the defaults until the first sync). */
        fun resetSlotTimings() =
            viewModelScope.launch {
                settingsRepository.update {
                    it.copy(slotTimings = it.portalSlotTimings ?: SlotTimings.Default, slotTimingsAuto = true)
                }
                refreshWidgets()
            }

        fun markWhatsNewSeen(version: Int) =
            viewModelScope.launch {
                settingsRepository.update { it.copy(whatsNewSeen = maxOf(it.whatsNewSeen, version)) }
            }

        fun setThemeMode(mode: ThemeMode) =
            viewModelScope.launch { settingsRepository.update { it.copy(themeMode = mode) } }

        fun setShowErrors(show: Boolean) =
            viewModelScope.launch { settingsRepository.update { it.copy(showErrors = show) } }

        fun setLockGrace(seconds: Int) =
            viewModelScope.launch { settingsRepository.update { it.copy(lockGraceSeconds = seconds) } }

        fun setMailUrl(url: String) =
            viewModelScope.launch {
                if (url.startsWith("https://") && url.length < MAX_URL_LENGTH) {
                    settingsRepository.update { it.copy(mailUrl = url) }
                } else {
                    _message.value = "The webmail address must start with https://"
                }
            }

        fun showMessage(text: String) {
            _message.value = text
        }

        fun clearMessage() {
            _message.value = null
        }

        /** Wipes everything; the caller restarts the app afterwards. */
        suspend fun wipeEverything() = wipe.wipeEverything()
    }
