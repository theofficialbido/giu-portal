package app.giuportal.feature.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.giuportal.core.data.settings.AppSettings
import app.giuportal.core.data.settings.NotificationPrefs
import app.giuportal.core.data.settings.UpdatePrefs
import app.giuportal.core.data.update.AppVersion
import app.giuportal.core.data.update.CheckResult
import app.giuportal.core.data.update.UpdateStatus
import app.giuportal.core.security.AuthResult
import app.giuportal.core.security.BiometricGate
import app.giuportal.core.ui.Banner
import app.giuportal.core.ui.DetailTopBar
import app.giuportal.core.ui.GlassDialog
import app.giuportal.core.ui.GlassFieldShape
import app.giuportal.core.ui.ListGroup
import app.giuportal.core.ui.ListRow
import app.giuportal.core.ui.PillChip
import app.giuportal.core.ui.PrimaryButton
import app.giuportal.core.ui.ScreenHeader
import app.giuportal.core.ui.SecondaryButton
import app.giuportal.core.ui.SectionHeader
import app.giuportal.core.ui.TonalButton
import app.giuportal.core.ui.Tone
import app.giuportal.core.ui.WhatsNew
import app.giuportal.core.ui.WhatsNewSheet
import app.giuportal.core.ui.findActivity
import app.giuportal.core.ui.glassSwitchColors
import app.giuportal.core.ui.glassTextFieldColors
import app.giuportal.core.ui.hostOf
import app.giuportal.core.ui.relativeTime
import app.giuportal.core.ui.rememberFeedback
import app.giuportal.core.ui.theme.GiuTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import javax.crypto.Cipher

private const val MAX_URL_LENGTH = 300
private val GRACE_OPTIONS = listOf(0 to "Immediately", 30 to "After 30 s", 300 to "After 5 min")
private val SYNC_HOURS = listOf(1, 3, 6, 12, 24)
private val REMIND_MINUTES = listOf(5, 10, 15, 30, 60)
private val EXAM_DAYS = listOf(0 to "Morning of", 1 to "Day before", 2 to "2 days before", 3 to "3 days before")
private const val MAX_NICKNAME = 30

/** The sheets and dialogs Settings opens; one at a time. */
private enum class Open {
    None,
    CustomTheme,
    Nickname,
    LockGrace,
    LockInfo,
    Alerts,
    NotificationsInfo,
    ClassReminders,
    ExamReminders,
    SlotTimings,
    Webmail,
    SyncInfo,
    SyncInterval,
    WhatsNew,
    About,
}

/**
 * Settings, grouped in the order a student reaches for them: Appearance, Account & security, Notifications,
 * Schedule & mail, Data & sync, About. Rows are one line with the current value; longer or rarer options open in a
 * sheet, and the long explanations in an info dialog.
 */
@Composable
fun SettingsScreen(
    onWiped: () -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val demo by viewModel.demo.collectAsStateWithLifecycle()
    val updateStatus by viewModel.updateStatus.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Keystore lookups are IPC calls: off the main thread, and only again when the lock or sync setting changes the key.
    val keyLocation by produceState("…", settings.appLock, settings.backgroundSync) {
        value = withContext(Dispatchers.IO) { viewModel.keyLocation() }
    }
    val scope = rememberCoroutineScope()
    val feedback = rememberFeedback()
    var open by rememberSaveable { mutableStateOf(Open.None) }
    var confirmWipe by remember { mutableStateOf(false) }
    var confirmSync by remember { mutableStateOf(false) }

    // What Android allows, re-read on return from its settings: the app's own switch alone can't post anything.
    fun allowedByAndroid() = NotificationManagerCompat.from(context).areNotificationsEnabled()
    var notificationsAllowed by remember { mutableStateOf(allowedByAndroid()) }
    LifecycleResumeEffect(Unit) {
        notificationsAllowed = allowedByAndroid()
        onPauseOrDispose { }
    }
    val notificationsOn = settings.notifications && notificationsAllowed

    /** The way back once Android no longer shows its permission dialog. */
    fun openNotificationSettings() {
        viewModel.setNotifications(true)
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
        )
    }

    val notificationPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            notificationsAllowed = allowedByAndroid()
            viewModel.setNotifications(granted)
            if (!granted) {
                viewModel.showMessage("Notifications stay off because Android denied the permission.")
                val activity = context.findActivity()
                val permission = Manifest.permission.POST_NOTIFICATIONS
                if (activity != null && !ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)) {
                    openNotificationSettings()
                }
            }
        }

    LaunchedEffect(message) {
        message?.let {
            val tone = if (it.startsWith("Couldn't") || it.contains("denied")) Tone.Danger else Tone.Info
            // Lock and sync failures answer a switch the user just flipped: they show even with error messages off.
            if (tone != Tone.Danger || settings.showErrors || it.startsWith("Couldn't turn")) feedback.show(it, tone)
            viewModel.clearMessage()
        }
    }

    /** Turning notifications on asks Android for the permission first (Android 13+). */
    fun setNotifications(enable: Boolean) {
        when {
            !enable || allowedByAndroid() -> {
                viewModel.setNotifications(enable)
            }

            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED -> {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }

            else -> {
                openNotificationSettings()
            }
        }
    }

    /** A reminder switch also turns notifications on when they are off. */
    fun setReminder(transform: (NotificationPrefs) -> NotificationPrefs) {
        viewModel.setNotify(transform)
        if (!notificationsOn) setNotifications(true)
    }

    /** Runs a BiometricPrompt (with [cipher] if given) and hands the authenticated cipher to [then]. */
    fun authenticate(
        title: String,
        cipher: Cipher?,
        then: (Cipher?) -> Unit,
    ) {
        val activity = context.findActivity() as? FragmentActivity ?: return
        BiometricGate.availability(activity)?.let {
            viewModel.showMessage(it)
            return
        }
        scope.launch {
            when (val r = BiometricGate.authenticate(activity, title, "Confirm it's you", cipher)) {
                is AuthResult.Success -> then(r.cipher)
                is AuthResult.Error -> viewModel.showMessage(r.message)
                AuthResult.Cancelled -> Unit
            }
        }
    }

    fun onAppLockChange(enable: Boolean) {
        if (!enable) {
            viewModel.disableLock()
            return
        }
        scope.launch {
            viewModel
                .cipherForEnableLock()
                .onSuccess { cipher ->
                    authenticate("Turn on app lock", cipher) { viewModel.completeEnableLock(it) }
                }.onFailure { viewModel.showMessage("Couldn't create the lock key: ${it.message}") }
        }
    }

    fun onSyncChange(enable: Boolean) {
        if (enable) {
            confirmSync = true
            return
        }
        viewModel
            .cipherForDisableSync()
            .onSuccess { cipher ->
                if (cipher == null) {
                    viewModel.disableBackgroundSync(null)
                } else {
                    authenticate("Turn off background sync", cipher) { viewModel.disableBackgroundSync(it) }
                }
            }.onFailure { viewModel.showMessage("Couldn't prepare the lock key: ${it.message}") }
    }

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            if (onBack != null) DetailTopBar("Settings", onBack) else ScreenHeader("Settings")
            Column(Modifier.padding(horizontal = 16.dp)) {
                if (viewModel.rootIndicators.isNotEmpty()) {
                    Banner(
                        "This device looks rooted, so the protections below are weaker. Root can read any app's " +
                            "memory and storage. Signs found: ${viewModel.rootIndicators.joinToString()}.",
                        Tone.Danger,
                        essential = true,
                    )
                }

                SectionHeader("Appearance")
                ListGroup {
                    AppearanceRows(
                        settings = settings,
                        onMode = viewModel::setThemeMode,
                        onPreset = viewModel::setThemePreset,
                        onCustom = { open = Open.CustomTheme },
                        onWallpaper = viewModel::setWallpaperColors,
                    )
                }

                if (demo) {
                    DemoSection(
                        nickname = settings.nickname,
                        onNickname = { open = Open.Nickname },
                        onExit = viewModel::exitDemo,
                    )
                } else {
                    AccountSections(
                        settings = settings,
                        notificationsOn = notificationsOn,
                        keyLocation = keyLocation,
                        onOpen = { open = it },
                        onAppLockChange = ::onAppLockChange,
                        onNotifications = ::setNotifications,
                        onReminder = ::setReminder,
                    )
                }

                SectionHeader("Schedule & mail")
                ListGroup {
                    SettingRow(
                        Icons.Rounded.Schedule,
                        "Slot timings",
                        value = if (settings.slotTimingsAuto) "From the portal" else "Custom",
                        onClick = { open = Open.SlotTimings },
                    )
                    if (!demo) {
                        SwitchSettingRow(
                            Icons.Rounded.Widgets,
                            "Next slot widget",
                            settings.widget,
                            viewModel::setWidget,
                            supporting = "Only your schedule, never grades or money. Works while the app is locked.",
                        )
                    }
                    SettingRow(
                        Icons.Rounded.Mail,
                        "Webmail",
                        value = hostOf(settings.mailUrl),
                        onClick = { open = Open.Webmail },
                    )
                }

                if (!demo) {
                    SectionHeader("Data & sync")
                    ListGroup {
                        SwitchSettingRow(
                            Icons.Rounded.Sync,
                            "Background sync",
                            settings.backgroundSync,
                            ::onSyncChange,
                            supporting = "Off by default. Signs in by itself to check for changes.",
                            onInfo = { open = Open.SyncInfo },
                        )
                        if (settings.backgroundSync) {
                            SettingRow(
                                Icons.Rounded.Update,
                                "Check every",
                                value = "${settings.syncIntervalHours} h",
                                onClick = { open = Open.SyncInterval },
                            )
                        }
                        SwitchSettingRow(
                            Icons.Rounded.ErrorOutline,
                            "Show error messages",
                            settings.showErrors,
                            viewModel::setShowErrors,
                            supporting =
                                "Off hides sync and download errors. Sign-in, lock and security warnings show.",
                        )
                    }
                }

                SectionHeader("Updates")
                UpdateRows(
                    current = viewModel.currentVersion,
                    prefs = settings.updates,
                    status = updateStatus,
                    demo = demo,
                    onAutoCheck = viewModel::setAutoUpdateCheck,
                    onCheckNow = viewModel::checkForUpdates,
                )

                SectionHeader("About")
                ListGroup {
                    SettingRow(Icons.Rounded.NewReleases, "What's new", onClick = { open = Open.WhatsNew })
                    SettingRow(
                        Icons.Rounded.VerifiedUser,
                        "Unofficial app",
                        value = "No tracking",
                        onClick = { open = Open.About },
                    )
                }

                Spacer(Modifier.height(32.dp))
                if (demo) {
                    PrimaryButton(text = "Exit demo", onClick = viewModel::exitDemo, modifier = Modifier.fillMaxWidth())
                } else {
                    TonalButton(
                        text = "Log out and wipe all data",
                        onClick = { confirmWipe = true },
                        color = GiuTheme.colors.danger,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    SettingsSheets(
        open = open,
        settings = settings,
        keyLocation = keyLocation,
        viewModel = viewModel,
        onClose = { open = Open.None },
        onSaved = { feedback.show(it) },
    )

    if (confirmSync) {
        GlassDialog(
            onDismissRequest = { confirmSync = false },
            title = { Text("Turn on background sync?") },
            text = {
                Text(
                    "To sync while you're not using the app, your credentials will be encrypted with a key that " +
                        "doesn't need your fingerprint. The app lock (if on) then protects the screens only: someone " +
                        "who can run modified code on your phone could read your data without unlocking.",
                )
            },
            confirmButton = {
                PrimaryButton(
                    text = "Turn on",
                    onClick = {
                        confirmSync = false
                        viewModel.enableBackgroundSync()
                    },
                )
            },
            dismissButton = { SecondaryButton(text = "Cancel", onClick = { confirmSync = false }) },
        )
    }

    if (confirmWipe) {
        GlassDialog(
            onDismissRequest = { confirmWipe = false },
            title = { Text("Log out and wipe this phone's data?") },
            text = {
                Text(
                    "This deletes everything the app stored on this phone: your saved sign-in, the encrypted " +
                        "database and settings, downloads, caches, scheduled work, widget and notifications. " +
                        "Nothing is deleted from the portal. You'll need to sign in again, and this can't be undone.",
                )
            },
            confirmButton = {
                TonalButton(
                    text = "Log out and wipe",
                    color = GiuTheme.colors.danger,
                    onClick = {
                        confirmWipe = false
                        scope.launch {
                            // The wipe locks the session first, which swaps this screen out and cancels this scope:
                            // it must still finish, and the restart after it must still run.
                            withContext(NonCancellable) { viewModel.wipeEverything() }
                            onWiped()
                        }
                    },
                )
            },
            dismissButton = { SecondaryButton(text = "Cancel", onClick = { confirmWipe = false }) },
        )
    }
}

/** Account & security and Notifications: what a signed-in account has (the demo shows [DemoSection] instead). */
@Composable
private fun AccountSections(
    settings: AppSettings,
    /** The app's switch and Android's permission together. */
    notificationsOn: Boolean,
    keyLocation: String,
    onOpen: (Open) -> Unit,
    onAppLockChange: (Boolean) -> Unit,
    onNotifications: (Boolean) -> Unit,
    onReminder: ((NotificationPrefs) -> NotificationPrefs) -> Unit,
) {
    SectionHeader("Account & security")
    ListGroup {
        SettingRow(
            Icons.Rounded.Badge,
            "Nickname",
            value = settings.nickname.ifBlank { "Not set" },
            onClick = { onOpen(Open.Nickname) },
        )
        SwitchSettingRow(
            Icons.Rounded.Fingerprint,
            "App lock",
            settings.appLock,
            onAppLockChange,
            supporting = "Fingerprint, face or PIN. Key in $keyLocation.",
            onInfo = { onOpen(Open.LockInfo) },
        )
        if (settings.appLock) {
            SettingRow(
                Icons.Rounded.Timer,
                "Lock again",
                value = GRACE_OPTIONS.firstOrNull { it.first == settings.lockGraceSeconds }?.second,
                onClick = { onOpen(Open.LockGrace) },
            )
        }
    }

    SectionHeader("Notifications")
    ListGroup {
        SwitchSettingRow(
            Icons.Rounded.Notifications,
            "Notifications",
            notificationsOn,
            { enable -> onNotifications(enable) },
            onInfo = { onOpen(Open.NotificationsInfo) },
        )
        if (notificationsOn) {
            SettingRow(
                Icons.Rounded.NotificationsActive,
                "Alert me about",
                value = alertsSummary(settings.notify),
                onClick = { onOpen(Open.Alerts) },
            )
        }
        val n = settings.notify
        val classOn = n.classReminders && notificationsOn
        SwitchSettingRow(
            Icons.Rounded.Alarm,
            "Class reminders",
            classOn,
            { v -> onReminder { it.copy(classReminders = v) } },
            supporting = if (classOn) classReminderSummary(n) else "Before each class, none on exam days",
        )
        if (classOn) {
            SettingRow(
                Icons.Rounded.Tune,
                "Class reminder options",
                onClick = { onOpen(Open.ClassReminders) },
            )
        }
        val examOn = n.examReminders && notificationsOn
        SwitchSettingRow(
            Icons.Rounded.Event,
            "Exam reminders",
            examOn,
            { v -> onReminder { it.copy(examReminders = v) } },
            supporting = "With the time, hall and seat from the portal",
        )
        if (examOn) {
            SettingRow(
                Icons.Rounded.Schedule,
                "Remind me",
                value = EXAM_DAYS.firstOrNull { it.first == n.examDaysBefore }?.second,
                onClick = { onOpen(Open.ExamReminders) },
            )
        }
    }
}

/** The demo account's own section: what it is, its nickname, and the way out. */
@Composable
private fun DemoSection(
    nickname: String,
    onNickname: () -> Unit,
    onExit: () -> Unit,
) {
    SectionHeader("Demo account")
    ListGroup {
        SettingRow(
            Icons.Rounded.Explore,
            "You're exploring the demo",
            supporting =
                "A made-up student with invented data. Nothing is fetched or saved, and sign-in, app lock, sync and " +
                    "alerts are off. Changes you make here are dropped when you leave.",
        )
        SettingRow(Icons.Rounded.Badge, "Nickname", value = nickname.ifBlank { "Not set" }, onClick = onNickname)
        SettingRow(Icons.AutoMirrored.Rounded.Logout, "Exit demo", supporting = "Back to sign-in", onClick = onExit)
    }
}

/** Settings, Updates: this version, the daily check, and "Check now" with its result. */
@Composable
private fun UpdateRows(
    current: String,
    prefs: UpdatePrefs,
    status: UpdateStatus,
    demo: Boolean,
    onAutoCheck: (Boolean) -> Unit,
    onCheckNow: () -> Unit,
) {
    val lastChecked =
        prefs.lastChecked
            .takeIf { it > 0 }
            ?.let { "Last checked ${relativeTime(Instant.ofEpochMilli(it))}." }
            ?: "Not checked yet."
    val known = prefs.available?.takeIf { AppVersion.isNewer(it.version, current) }
    val result =
        if (status.checking) {
            "Checking…"
        } else {
            when (val r = status.lastResult) {
                CheckResult.UpToDate -> "You're up to date."
                is CheckResult.Available -> "Version ${r.release.version} is available."
                is CheckResult.Failed -> r.message
                null -> known?.let { "Version ${it.version} is available." }
            }
        }
    ListGroup {
        SettingRow(Icons.Rounded.Info, "Current version", value = current)
        SwitchSettingRow(
            Icons.Rounded.Update,
            "Check for updates automatically",
            prefs.autoCheck,
            onAutoCheck,
            supporting = "Once a day, from GitHub. Sends nothing about you.",
        )
        SettingRow(
            Icons.Rounded.SystemUpdate,
            "Check now",
            supporting =
                if (demo) {
                    "Off in the demo, which works offline."
                } else {
                    listOfNotNull(
                        result,
                        lastChecked,
                    ).joinToString(" ")
                },
            onClick = if (demo || status.checking) null else onCheckNow,
        )
    }
}

/** The sheet or info dialog for [open], if any. */
@Composable
private fun SettingsSheets(
    open: Open,
    settings: AppSettings,
    keyLocation: String,
    viewModel: SettingsViewModel,
    onClose: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val n = settings.notify
    when (open) {
        Open.None -> {
            Unit
        }

        Open.CustomTheme -> {
            CustomThemeSheet(current = settings.themeAccent, onSave = viewModel::setCustomAccent, onDismiss = onClose)
        }

        Open.Nickname -> {
            SettingsSheet("Nickname", onClose) {
                NicknameField(settings.nickname) {
                    viewModel.setNickname(it)
                    onClose()
                }
            }
        }

        Open.LockGrace -> {
            OptionSheet(
                "Lock again",
                GRACE_OPTIONS,
                settings.lockGraceSeconds,
                viewModel::setLockGrace,
                onClose,
                footnote = "How long the app may sit in the background before it asks again.",
            )
        }

        Open.LockInfo -> {
            InfoDialog(
                "App lock",
                if (settings.backgroundSync) {
                    "Asks for fingerprint, face or PIN. With background sync on, the lock protects the screens " +
                        "only; your credentials use a key that works without it. Key stored in: $keyLocation."
                } else {
                    "Asks for fingerprint, face or PIN. Your credentials are encrypted with a key that only works " +
                        "right after you unlock. Key stored in: $keyLocation."
                },
                onClose,
            )
        }

        Open.Alerts -> {
            AlertsSheet(n, viewModel::setNotify, onClose)
        }

        Open.NotificationsInfo -> {
            InfoDialog(
                "Notifications",
                "Alerts say only what changed, never a grade or an amount, and are hidden on the lock screen. " +
                    "Change alerts need background sync; reminders don't.",
                onClose,
            )
        }

        Open.ClassReminders -> {
            ClassReminderSheet(n, viewModel::setNotify, onClose)
        }

        Open.ExamReminders -> {
            OptionSheet(
                "Exam reminders",
                EXAM_DAYS,
                n.examDaysBefore,
                { days -> viewModel.setNotify { it.copy(examDaysBefore = days) } },
                onClose,
            )
        }

        Open.SlotTimings -> {
            SlotTimingsSheet(
                current = settings.slotTimings,
                custom = !settings.slotTimingsAuto,
                onSave = {
                    viewModel.setSlotTimings(it)
                    onSaved("Custom slot timings saved")
                    onClose()
                },
                onReset = {
                    viewModel.resetSlotTimings()
                    onSaved("Back to the portal's times")
                    onClose()
                },
                onDismiss = onClose,
            )
        }

        Open.Webmail -> {
            SettingsSheet("Webmail", onClose) {
                WebmailField(settings.mailUrl) {
                    viewModel.setMailUrl(it)
                    onClose()
                }
            }
        }

        Open.SyncInfo -> {
            InfoDialog(
                "Background sync",
                "Off by default. When on, the app signs in by itself to check for new grades, exams and " +
                    "announcements, so your credentials must be readable without you.",
                onClose,
            )
        }

        Open.SyncInterval -> {
            OptionSheet(
                "Check every",
                SYNC_HOURS.map { it to "$it h" },
                settings.syncIntervalHours,
                viewModel::setSyncInterval,
                onClose,
            )
        }

        Open.WhatsNew -> {
            WhatsNewSheet {
                viewModel.markWhatsNewSeen(WhatsNew.VERSION)
                onClose()
            }
        }

        Open.About -> {
            InfoDialog(
                "Unofficial app",
                "GIU Portal is an independent, unofficial app. It is not affiliated with, endorsed by, or sponsored " +
                    "by the German International University. It talks only to portal.giu-uni.de and " +
                    "cms.giu-uni.de, and to GitHub to check for and download new versions of itself (nothing about " +
                    "you is sent). No analytics, no crash reporting, no remote code: an update is a whole new app " +
                    "that Android installs only after you confirm, and only if it is signed by the same developer.",
                onClose,
            )
        }
    }
}

private fun alertsSummary(n: NotificationPrefs): String {
    val on = listOf(n.grades, n.exams, n.financials, n.announcements, n.attendance, n.courseContent).count { it }
    return when (on) {
        0 -> "None"
        6 -> "Everything"
        else -> "$on of 6"
    }
}

private fun classReminderSummary(n: NotificationPrefs): String {
    val kinds =
        listOfNotNull(
            "lectures".takeIf { n.lectures },
            "tutorials".takeIf { n.tutorials },
            "labs".takeIf { n.labs },
            "other".takeIf { n.otherClasses },
        )
    val which =
        when (kinds.size) {
            0 -> "no classes"
            4 -> "all classes"
            else -> kinds.joinToString()
        }
    return "${n.classMinutesBefore} min before, $which"
}

/** Which portal changes alert you, each its own switch. */
@Composable
private fun AlertsSheet(
    n: NotificationPrefs,
    setNotify: ((NotificationPrefs) -> NotificationPrefs) -> Unit,
    onDismiss: () -> Unit,
) {
    SettingsSheet("Alert me about", onDismiss) {
        ListGroup {
            SheetSwitch("New grades", n.grades) { v -> setNotify { it.copy(grades = v) } }
            SheetSwitch("New exams", n.exams) { v -> setNotify { it.copy(exams = v) } }
            SheetSwitch("New payments", n.financials) { v -> setNotify { it.copy(financials = v) } }
            SheetSwitch("Portal announcements", n.announcements) { v -> setNotify { it.copy(announcements = v) } }
            SheetSwitch("Attendance warnings", n.attendance) { v -> setNotify { it.copy(attendance = v) } }
            SheetSwitch("New course content", n.courseContent) { v -> setNotify { it.copy(courseContent = v) } }
        }
        Text(
            "Change alerts come from background sync. They say only what changed, never a grade or an amount.",
            style = MaterialTheme.typography.bodySmall,
            color = GiuTheme.colors.inkMuted,
        )
    }
}

@Composable
private fun SheetSwitch(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    ListRow(
        title,
        modifier = Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        trailing = { Switch(checked = checked, onCheckedChange = null, colors = glassSwitchColors()) },
    )
}

/** How long before each class, and for which kinds of class. */
@Composable
private fun ClassReminderSheet(
    n: NotificationPrefs,
    setNotify: ((NotificationPrefs) -> NotificationPrefs) -> Unit,
    onDismiss: () -> Unit,
) {
    SettingsSheet("Class reminders", onDismiss) {
        ChoiceBlock("How long before") {
            REMIND_MINUTES.forEach { m ->
                PillChip(
                    label = "$m min",
                    selected = n.classMinutesBefore == m,
                    onClick = { setNotify { it.copy(classMinutesBefore = m) } },
                )
            }
        }
        ChoiceBlock("For") {
            ToggleChip("Lectures", n.lectures) { setNotify { it.copy(lectures = !it.lectures) } }
            ToggleChip("Tutorials", n.tutorials) { setNotify { it.copy(tutorials = !it.tutorials) } }
            ToggleChip("Labs", n.labs) { setNotify { it.copy(labs = !it.labs) } }
            ToggleChip("Other", n.otherClasses) { setNotify { it.copy(otherClasses = !it.otherClasses) } }
        }
        Text(
            "Your edits to the timetable apply, and there are none on exam days. To ring while the app is locked, " +
                "the next two weeks of reminders are kept with their own key, like the widget.",
            style = MaterialTheme.typography.bodySmall,
            color = GiuTheme.colors.inkMuted,
        )
    }
}

@Composable
private fun ChoiceBlock(
    label: String,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { content() }
    }
}

@Composable
private fun ToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    PillChip(label = label, selected = selected, onClick = onClick, role = Role.Checkbox)
}

/** What Home greets you with. Stays in the encrypted settings on this phone. */
@Composable
private fun NicknameField(
    saved: String,
    onSave: (String) -> Unit,
) {
    var name by rememberSaveable(saved) { mutableStateOf(saved) }
    val changed = name.trim() != saved
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            name,
            { name = it.take(MAX_NICKNAME) },
            Modifier.fillMaxWidth(),
            label = { Text("Nickname") },
            singleLine = true,
            shape = GlassFieldShape,
            colors = glassTextFieldColors(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            supportingText = { Text("Home greets you with it. Leave empty for no name.") },
        )
        PrimaryButton(text = "Save", onClick = { onSave(name) }, enabled = changed, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun WebmailField(
    saved: String,
    onSave: (String) -> Unit,
) {
    var mail by rememberSaveable(saved) { mutableStateOf(saved) }
    val trimmed = mail.trim()
    val valid = trimmed.startsWith("https://") && trimmed.length < MAX_URL_LENGTH
    val changed = trimmed != saved
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            mail,
            { mail = it },
            Modifier.fillMaxWidth(),
            label = { Text("Webmail address") },
            singleLine = true,
            isError = changed && !valid,
            shape = GlassFieldShape,
            colors = glassTextFieldColors(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            supportingText = {
                Text(
                    if (changed && !valid) {
                        "The address must start with https://"
                    } else {
                        "Mail opens in your browser; this app never sees your mail password."
                    },
                )
            },
        )
        PrimaryButton(
            text = "Save",
            onClick = { onSave(trimmed) },
            enabled = changed && valid,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
