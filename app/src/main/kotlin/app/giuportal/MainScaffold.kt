package app.giuportal

import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.HowToReg
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Grade
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.HowToReg
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.giuportal.core.data.demo.DemoMode
import app.giuportal.core.data.settings.AppSettings
import app.giuportal.core.data.settings.SettingsRepository
import app.giuportal.core.ui.AmbientBackground
import app.giuportal.core.ui.FeedbackHost
import app.giuportal.core.ui.FeedbackState
import app.giuportal.core.ui.GlassDefaults
import app.giuportal.core.ui.LocalFeedback
import app.giuportal.core.ui.LocalFloatingBarPadding
import app.giuportal.core.ui.LocalGlassBackdrop
import app.giuportal.core.ui.LocalOpenMail
import app.giuportal.core.ui.LocalOpenMenu
import app.giuportal.core.ui.LocalShowErrors
import app.giuportal.core.ui.Tone
import app.giuportal.core.ui.WhatsNew
import app.giuportal.core.ui.WhatsNewSheet
import app.giuportal.core.ui.glass
import app.giuportal.core.ui.glassSource
import app.giuportal.core.ui.openCustomTab
import app.giuportal.core.ui.rememberGlassBackdrop
import app.giuportal.core.ui.rememberHaptics
import app.giuportal.core.ui.theme.GiuTheme
import app.giuportal.core.ui.theme.Overline
import app.giuportal.feature.cms.CmsScreen
import app.giuportal.feature.home.HomeScreen
import app.giuportal.feature.portal.AttendanceScreen
import app.giuportal.feature.portal.PortalSectionScreen
import app.giuportal.feature.portal.ScheduleScreen
import app.giuportal.feature.settings.SettingsScreen
import app.giuportal.model.PortalSection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.BreakIterator
import javax.inject.Inject
import kotlin.math.roundToInt

private const val ROUTE_TABS = "tabs"
private const val ROUTE_SETTINGS = "settings"
private const val DRAWER_FRACTION = 0.8f
private const val ROUTE_SECTION = "section"
private const val ARG_SECTION = "name"
private const val PAGE_BACK_DIVISOR = 3
private const val TAB_MS = 280
private const val PAGE_MS = 300
private const val INDICATOR_DARK = 0.13f
private const val INDICATOR_LIGHT = 0.07f
private const val ACTIVE_TINT = 0.14f
private const val PREBUILD_AFTER_FRAMES = 2

/** The four floating-bar tabs, left to right. Home sits third and is the start destination. */
private enum class Tab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    ATTENDANCE("attendance", "Attendance", Icons.Outlined.HowToReg, Icons.Filled.HowToReg),
    SCHEDULE("schedule", "Schedule", Icons.Outlined.CalendarMonth, Icons.Filled.CalendarMonth),
    HOME("home", "Home", Icons.Outlined.Home, Icons.Filled.Home),
    CMS("cms", "Courses", Icons.Outlined.School, Icons.Filled.School),
}

/** Order of the tabs in the menu, Home first. */
private val DRAWER_TABS = listOf(Tab.HOME, Tab.SCHEDULE, Tab.ATTENDANCE, Tab.CMS)

private val DRAWER_MAX_WIDTH = 300.dp
private val DrawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp)
private val BAR_HEIGHT = 64.dp
private val BAR_MAX_WIDTH = 340.dp
private val BAR_SIDE = 20.dp
private val BAR_GAP = 12.dp
private val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)

private class DrawerEntry(
    val label: String,
    val icon: ImageVector,
    val section: PortalSection,
)

private val RESULTS =
    listOf(
        DrawerEntry("Grades", Icons.Outlined.Grade, PortalSection.GRADES),
        DrawerEntry("Transcript", Icons.Outlined.Description, PortalSection.TRANSCRIPT),
    )
private val ADMIN =
    listOf(
        DrawerEntry("Exams", Icons.Outlined.Quiz, PortalSection.EXAMS),
        DrawerEntry("Financials", Icons.Outlined.Payments, PortalSection.FINANCIALS),
        DrawerEntry("Evaluate", Icons.Outlined.RateReview, PortalSection.EVALUATE),
        DrawerEntry("Notifications", Icons.Outlined.Notifications, PortalSection.NOTIFICATIONS),
    )

@HiltViewModel
class MainViewModel
    @Inject
    constructor(
        private val repository: SettingsRepository,
        private val demoMode: DemoMode,
    ) : ViewModel() {
        /** True while the invented demo account is open (labelled, with Exit demo). */
        val demo: StateFlow<Boolean> = demoMode.active

        fun exitDemo() = viewModelScope.launch { demoMode.exit() }

        /** Null until the settings have loaded, so the first frame can wait for the user's theme (see MainActivity). */
        val settings: StateFlow<AppSettings?> =
            repository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

        /** True once settings have loaded and this version's What's New hasn't been seen (false until then). */
        val showWhatsNew =
            repository.settings
                .map { it.whatsNewSeen < WhatsNew.VERSION }
                .stateIn(viewModelScope, SharingStarted.Eagerly, false)

        fun whatsNewSeen() =
            viewModelScope.launch {
                repository.update {
                    it.copy(
                        whatsNewSeen = maxOf(it.whatsNewSeen, WhatsNew.VERSION),
                    )
                }
            }
    }

private fun NavHostController.openSection(section: PortalSection) {
    navigate("$ROUTE_SECTION/${section.name}") { launchSingleTop = true }
}

private fun NavHostController.openSettings() {
    navigate(ROUTE_SETTINGS) { launchSingleTop = true }
}

@Composable
fun MainScaffold(
    onWiped: () -> Unit,
    viewModel: MainViewModel = hiltViewModel(),
) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val settings = viewModel.settings.collectAsStateWithLifecycle().value ?: AppSettings()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    // Shut, the menu sits off screen: it skips its backdrop blur and shadow (and ignores tab swipes) until it opens.
    val drawerShown by remember {
        derivedStateOf {
            drawer.currentValue == DrawerValue.Open ||
                drawer.targetValue == DrawerValue.Open ||
                drawer.isAnimationRunning
        }
    }
    val pager = rememberPagerState(initialPage = Tab.HOME.ordinal) { Tab.entries.size }
    val onTab = backStack?.destination?.route == ROUTE_TABS
    val feedback = remember { FeedbackState() }
    val showWhatsNew by viewModel.showWhatsNew.collectAsStateWithLifecycle()
    val demo by viewModel.demo.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    val backdrop = rememberGlassBackdrop()
    // One tick per tab change, whether it came from a tap or a swipe.
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.drop(1).collect { haptics.tick() } }
    // The neighbouring tabs are built ahead of a swipe, but only once Home is on screen, not in its first frames.
    var prebuildNeighbours by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        repeat(PREBUILD_AFTER_FRAMES) { withFrameNanos { } }
        prebuildNeighbours = true
    }

    // Webmail in Custom Tabs: the browser handles the mail sign-in, this app never sees it.
    val showErrors = LocalShowErrors.current
    val openMail: () -> Unit = {
        if (!openCustomTab(context, settings.mailUrl) && showErrors) {
            feedback.show("Couldn't open webmail. Check that a browser is installed.", Tone.Danger)
        }
    }
    val openMenu: () -> Unit = { scope.launch { drawer.open() } }
    val readReduceMotion = {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    var reduceMotion by remember { mutableStateOf(readReduceMotion()) }
    // Re-read on every return: "Remove animations" can be changed while the app sits in the background, and that
    // doesn't recreate the activity.
    LifecycleResumeEffect(Unit) {
        reduceMotion = readReduceMotion()
        onPauseOrDispose { }
    }
    val goTo: (Tab) -> Unit = { tab ->
        scope.launch {
            if (reduceMotion) pager.scrollToPage(tab.ordinal) else pager.animateScrollToPage(tab.ordinal)
        }
    }

    // Back: close the menu first, then return to Home, then exit.
    BackHandler(enabled = onTab && pager.currentPage != Tab.HOME.ordinal) { goTo(Tab.HOME) }
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }

    val density = LocalDensity.current
    val bottomInset = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
    val barPadding = BAR_HEIGHT + BAR_GAP * 2 + bottomInset

    ModalNavigationDrawer(
        drawerState = drawer,
        // Horizontal swipes belong to the tab pager; the menu opens from its button and swipes closed.
        gesturesEnabled = drawer.isOpen,
        scrimColor = MaterialTheme.colorScheme.scrim,
        drawerContent = {
            CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                AppDrawer(
                    nickname = settings.nickname,
                    demo = demo,
                    onExitDemo = {
                        scope.launch { drawer.close() }
                        viewModel.exitDemo()
                    },
                    shown = drawerShown,
                    current = if (onTab && drawerShown) Tab.entries[pager.targetPage] else null,
                    onTab = { tab ->
                        scope.launch { drawer.close() }
                        if (!onTab) nav.popBackStack(ROUTE_TABS, inclusive = false)
                        goTo(tab)
                    },
                    onSection = {
                        scope.launch { drawer.close() }
                        nav.openSection(it)
                    },
                    onMail = {
                        scope.launch { drawer.close() }
                        openMail()
                    },
                    onSettings = {
                        scope.launch { drawer.close() }
                        nav.openSettings()
                    },
                )
            }
        },
    ) {
        Box(Modifier.fillMaxSize()) {
            // Everything that scrolls is recorded here, so the floating glass above it can blur it.
            AmbientBackground(Modifier.glassSource(backdrop)) {
                CompositionLocalProvider(
                    LocalOpenMail provides openMail,
                    LocalOpenMenu provides openMenu,
                    LocalFeedback provides feedback,
                ) {
                    // The demo account is labelled on every screen: a strip under the status bar, which the screens
                    // below then don't pad for again.
                    Column(Modifier.fillMaxSize()) {
                        if (demo) DemoStrip(onExit = viewModel::exitDemo)
                        NavHost(
                            nav,
                            startDestination = ROUTE_TABS,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .then(
                                        if (demo) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier,
                                    ),
                            enterTransition = { enterFor(reduceMotion) },
                            exitTransition = { exitFor(reduceMotion) },
                            popEnterTransition = { popEnterFor(reduceMotion) },
                            popExitTransition = { popExitFor(reduceMotion) },
                        ) {
                            composable(ROUTE_TABS) {
                                val tabModifier = Modifier.statusBarsPadding()
                                CompositionLocalProvider(LocalFloatingBarPadding provides barPadding) {
                                    HorizontalPager(
                                        state = pager,
                                        modifier = Modifier.fillMaxSize(),
                                        // Build the neighbouring tabs ahead of the swipe instead of during it.
                                        beyondViewportPageCount = if (prebuildNeighbours) 1 else 0,
                                        key = { Tab.entries[it].route },
                                    ) { page ->
                                        when (Tab.entries[page]) {
                                            Tab.SCHEDULE -> {
                                                ScheduleScreen(
                                                    tabModifier,
                                                    active = pager.settledPage == Tab.SCHEDULE.ordinal,
                                                )
                                            }

                                            Tab.ATTENDANCE -> {
                                                AttendanceScreen(tabModifier)
                                            }

                                            Tab.HOME -> {
                                                HomeScreen(
                                                    modifier = tabModifier,
                                                    onSignInAgain = { nav.openSettings() },
                                                    onOpenExams = { nav.openSection(PortalSection.EXAMS) },
                                                    onOpenSchedule = { goTo(Tab.SCHEDULE) },
                                                    onOpenAttendance = { goTo(Tab.ATTENDANCE) },
                                                    onOpenCourses = { goTo(Tab.CMS) },
                                                )
                                            }

                                            Tab.CMS -> {
                                                CmsScreen(
                                                    tabModifier,
                                                    active = pager.settledPage == Tab.CMS.ordinal && !drawer.isOpen,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            composable(
                                "$ROUTE_SECTION/{$ARG_SECTION}",
                                arguments = listOf(navArgument(ARG_SECTION) { type = NavType.StringType }),
                            ) { entry ->
                                val section =
                                    PortalSection.entries.firstOrNull {
                                        it.name ==
                                            entry.arguments?.getString(ARG_SECTION)
                                    }
                                        ?: PortalSection.GRADES
                                Box(Modifier.navigationBarsPadding()) {
                                    PortalSectionScreen(section = section, onBack = { nav.popBackStack() })
                                }
                            }
                            composable(ROUTE_SETTINGS) {
                                Box(Modifier.navigationBarsPadding()) {
                                    SettingsScreen(onWiped = onWiped, onBack = { nav.popBackStack() })
                                }
                            }
                        }
                    }
                }
            }
            CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                AnimatedVisibility(
                    visible = onTab,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    enter =
                        if (reduceMotion) {
                            EnterTransition.None
                        } else {
                            fadeIn(tween(PAGE_MS)) + slideInVertically(tween(PAGE_MS, easing = Emphasized)) { it }
                        },
                    exit =
                        if (reduceMotion) {
                            ExitTransition.None
                        } else {
                            fadeOut(tween(TAB_MS)) + slideOutVertically(tween(TAB_MS, easing = Emphasized)) { it }
                        },
                ) {
                    FloatingTabBar(
                        position = { pager.currentPage + pager.currentPageOffsetFraction },
                        onSelect = goTo,
                        modifier =
                            Modifier
                                .navigationBarsPadding()
                                .padding(start = BAR_SIDE, end = BAR_SIDE, bottom = BAR_GAP),
                    )
                }
                FeedbackHost(feedback, Modifier.align(Alignment.TopCenter))
            }
            if (showWhatsNew) WhatsNewSheet(onDismiss = viewModel::whatsNewSeen)
        }
    }
}

// region transitions

private fun enterFor(reduce: Boolean): EnterTransition =
    if (reduce) {
        EnterTransition.None
    } else {
        slideInHorizontally(tween(PAGE_MS, easing = Emphasized)) { it } +
            fadeIn(tween(PAGE_MS, easing = Emphasized))
    }

private fun exitFor(reduce: Boolean): ExitTransition =
    if (reduce) {
        ExitTransition.None
    } else {
        slideOutHorizontally(tween(PAGE_MS, easing = Emphasized)) { -it / PAGE_BACK_DIVISOR } +
            fadeOut(tween(PAGE_MS, easing = Emphasized))
    }

private fun popEnterFor(reduce: Boolean): EnterTransition =
    if (reduce) {
        EnterTransition.None
    } else {
        slideInHorizontally(tween(PAGE_MS, easing = Emphasized)) { -it / PAGE_BACK_DIVISOR } +
            fadeIn(tween(PAGE_MS, easing = Emphasized))
    }

private fun popExitFor(reduce: Boolean): ExitTransition =
    if (reduce) {
        ExitTransition.None
    } else {
        slideOutHorizontally(tween(PAGE_MS, easing = Emphasized)) { it } +
            fadeOut(tween(PAGE_MS, easing = Emphasized))
    }

// endregion

/**
 * The floating tab bar: a centred glass pill that blurs the tab scrolling under it. A lighter pill slides with
 * the pager to the current tab, whose icon turns marigold and shows its name.
 */
@Composable
private fun FloatingTabBar(
    position: () -> Float,
    onSelect: (Tab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = Tab.entries
    // Only the rounded index is read here, so a swipe recomposes the bar when the selection flips, not every frame.
    val selectedIndex by remember { derivedStateOf { position().coerceIn(0f, tabs.lastIndex.toFloat()).roundToInt() } }
    val selected = tabs[selectedIndex]
    val indicator =
        if (GiuTheme.isDark) {
            Color.White.copy(alpha = INDICATOR_DARK)
        } else {
            Color.Black.copy(alpha = INDICATOR_LIGHT)
        }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .widthIn(max = BAR_MAX_WIDTH)
                .fillMaxWidth()
                .height(BAR_HEIGHT)
                .glass(CircleShape, GlassDefaults.chrome())
                .padding(6.dp),
        ) {
            // The pill follows the pager, read in the layout phase, so a swipe moves it without recomposing.
            Box(
                Modifier
                    .fillMaxSize()
                    .layout { measurable, constraints ->
                        val pos = position().coerceIn(0f, tabs.lastIndex.toFloat())
                        val unit = constraints.maxWidth / tabs.size.toFloat()
                        val placeable = measurable.measure(Constraints.fixed(unit.roundToInt(), constraints.maxHeight))
                        layout(
                            constraints.maxWidth,
                            constraints.maxHeight,
                        ) { placeable.place((unit * pos).roundToInt(), 0) }
                    }.background(indicator, CircleShape),
            )
            Row(Modifier.fillMaxSize().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
                tabs.forEach { tab ->
                    val isSelected = tab == selected
                    val tint = if (isSelected) GiuTheme.colors.signalText else GiuTheme.colors.inkMuted
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(tab) }),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            if (isSelected) tab.selectedIcon else tab.icon,
                            contentDescription = if (isSelected) null else tab.label,
                            tint = tint,
                            modifier = Modifier.size(24.dp),
                        )
                        if (isSelected) {
                            Text(tab.label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** The side menu: who you are, every place in the app (the current one marked), then Mail and Settings. */
@Composable
private fun AppDrawer(
    nickname: String,
    demo: Boolean,
    onExitDemo: () -> Unit,
    shown: Boolean,
    current: Tab?,
    onTab: (Tab) -> Unit,
    onSection: (PortalSection) -> Unit,
    onMail: () -> Unit,
    onSettings: () -> Unit,
) {
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val chrome = GlassDefaults.chrome()
    ModalDrawerSheet(
        Modifier
            .width(minOf(screenWidth * DRAWER_FRACTION, DRAWER_MAX_WIDTH))
            .glass(DrawerShape, if (shown) chrome else chrome.copy(blur = 0.dp, elevation = 0.dp)),
        drawerShape = DrawerShape,
        drawerContainerColor = Color.Transparent,
        drawerTonalElevation = 0.dp,
        windowInsets = WindowInsets(0),
    ) {
        Column(
            Modifier
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 12.dp),
        ) {
            ProfileHeader(nickname, demo)
            DRAWER_TABS.forEach { tab ->
                DrawerItem(tab.label, tab.icon, selected = tab == current) { onTab(tab) }
            }
            DrawerGroup("Results", RESULTS, onSection)
            DrawerGroup("Exams & admin", ADMIN, onSection)
            HorizontalDivider(
                Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                color = GiuTheme.colors.glassBorder,
            )
            DrawerItem("Mail", Icons.Outlined.Mail, onClick = onMail)
            DrawerItem("Settings", Icons.Outlined.Settings, onClick = onSettings)
            if (demo) DrawerItem("Exit demo", Icons.AutoMirrored.Outlined.Logout, onClick = onExitDemo)
        }
    }
}

/**
 * "Demo account" across the top of every screen while the demo is open, with the way out. Pads for the status bar
 * itself; the screens below it don't.
 */
@Composable
private fun DemoStrip(onExit: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(GiuTheme.colors.signal)
            .statusBarsPadding()
            .heightIn(min = 36.dp)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.Explore,
            contentDescription = null,
            tint = GiuTheme.colors.onSignal,
            modifier = Modifier.size(18.dp),
        )
        Text(
            "Demo · invented data, offline",
            style = MaterialTheme.typography.labelLarge,
            color = GiuTheme.colors.onSignal,
            maxLines = 1,
            modifier = Modifier.padding(start = 8.dp).weight(1f),
        )
        TextButton(onClick = onExit) {
            Text("Exit demo", style = MaterialTheme.typography.labelLarge, color = GiuTheme.colors.onSignal)
        }
    }
}

@Composable
private fun ProfileHeader(
    nickname: String,
    demo: Boolean = false,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                avatarLetter(nickname),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }
        Column(Modifier.padding(start = 12.dp)) {
            Text(
                if (nickname.isBlank()) "GIU student" else "👋 $nickname",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
            )
            Text(
                if (demo) "Demo account" else "GIU Portal",
                style = MaterialTheme.typography.bodySmall,
                color = GiuTheme.colors.signalText,
            )
        }
    }
}

@Composable
private fun DrawerGroup(
    title: String,
    entries: List<DrawerEntry>,
    onSection: (PortalSection) -> Unit,
) {
    Text(
        title.uppercase(),
        style = Overline,
        color = GiuTheme.colors.inkMuted,
        modifier = Modifier.padding(start = 24.dp, top = 16.dp, bottom = 4.dp),
    )
    entries.forEach { e -> DrawerItem(e.label, e.icon) { onSection(e.section) } }
}

/** One menu row. The current place gets a marigold tint, a bar at its left edge and a dot. */
@Composable
private fun DrawerItem(
    label: String,
    icon: ImageVector,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .heightIn(min = 48.dp)
            .clip(MaterialTheme.shapes.small)
            .then(
                if (selected) {
                    Modifier
                        .background(accent.copy(alpha = ACTIVE_TINT))
                        .drawBehind { drawRect(accent, Offset.Zero, Size(3.dp.toPx(), size.height)) }
                } else {
                    Modifier
                },
            ).clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (selected) GiuTheme.colors.signalText else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp),
        )
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (selected) Box(Modifier.size(6.dp).background(accent, CircleShape))
    }
}

/** The first whole character of [nickname] (an emoji is two or more Chars), or "G" without a name. */
internal fun avatarLetter(nickname: String): String {
    if (nickname.isBlank()) return "G"
    val name = nickname.trim()
    val characters = BreakIterator.getCharacterInstance().apply { setText(name) }
    return name.substring(0, characters.next()).uppercase()
}
