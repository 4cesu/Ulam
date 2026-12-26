package io.github.x4cesu.ulam.kit

import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.x4cesu.ulam.AppContainer
import io.github.x4cesu.ulam.AppPage
import io.github.x4cesu.ulam.Brand
import io.github.x4cesu.ulam.MESSAGE_BELOW
import io.github.x4cesu.ulam.SECURE_SCREEN
import io.github.x4cesu.ulam.StartScreen
import io.github.x4cesu.ulam.TABS
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest

/** A place in the bar. [addRoute] opens with the add button, when there is one. */
class Tab(val route: String, val title: String, val icon: ImageVector, val addRoute: String? = null, val addLabel: String = "")

private val WIDE_FROM = 700.dp

@Composable
fun AppRoot(container: AppContainer, link: MutableStateFlow<Page?>, onDarkChanged: @Composable (Boolean) -> Unit) {
    val app = viewModel<AppModel>(factory = viewModelFactory { initializer { AppModel(container, createSavedStateHandle()) } })
    val settings by container.settings.settings.collectAsStateWithLifecycle(null)
    val unlocked by container.lock.unlocked.collectAsStateWithLifecycle()
    val dark = when (settings?.theme) {
        ThemeChoice.LIGHT -> false
        ThemeChoice.DARK -> true
        else -> isSystemInDarkTheme()
    }
    onDarkChanged(dark)
    AppTheme(dark) {
        Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.ink) {
            SecureWindow(SECURE_SCREEN)
            // Nothing is drawn until the settings are known, so a locked app never shows its content.
            val loaded = settings ?: return@Surface
            // Keeps a half-filled form while the lock screen is shown.
            val shell = rememberSaveableStateHolder()
            BoxWithConstraints {
                CompositionLocalProvider(LocalApp provides app, LocalSettings provides loaded, LocalWide provides (with(LocalDensity.current) { constraints.maxWidth.toDp() } >= WIDE_FROM)) {
                    Messages {
                        when {
                            loaded.appLock && !unlocked -> LockScreen()
                            !loaded.started -> MessageHost { StartScreen() }
                            else -> {
                                FollowLinks(link)
                                shell.SaveableStateProvider("shell") { MainShell() }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Blocks screenshots and hides the preview in Recents. */
@Composable
private fun SecureWindow(secure: Boolean) {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window, secure) {
        if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {}
    }
}

/** Waits until the app is unlocked, because it is only used behind the lock. */
@Composable
private fun FollowLinks(links: MutableStateFlow<Page?>) {
    val app = LocalApp.current
    val link by links.collectAsStateWithLifecycle()
    LaunchedEffect(link) {
        link?.let { app.open(it.route, it.id) }
        links.value = null
    }
}

@Composable
private fun LockScreen() {
    val app = LocalApp.current
    val activity = LocalActivity.current as? FragmentActivity ?: return
    fun ask() {
        if (canUseAppLock(activity)) {
            askToUnlock(activity, "Unlock ${Brand.NAME}", app::say) { app.container.lock.unlock() }
        } else {
            app.set { it.copy(appLock = false) }
            app.say("App lock was turned off, because this device has no screen lock anymore.")
        }
    }
    LaunchedEffect(Unit) { ask() }
    BackHandler { activity.moveTaskToBack(true) }
    MessageHost {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
        ) {
            Icon(AppIcons.Lock, null, Modifier.size(56.dp), tint = colors.main)
            Text("${Brand.NAME} is locked", style = type.headlineMedium)
            Hint("Use your fingerprint, face or device PIN.")
            MainButton("Unlock") { ask() }
        }
    }
}

@Composable
private fun MainShell() {
    val app = LocalApp.current
    val pages by app.pages.collectAsStateWithLifecycle()
    val page = Page.decode(pages.last())
    val tab = TABS.firstOrNull { it.route == page.route }
    val saved = rememberSaveableStateHolder()
    BackHandler(pages.size > 1, app::goBack)

    val key = "${pages.size}/${pages.last()}"
    // A closed form must open empty next time. Rotation and the lock screen keep it, because its page is still open.
    if (tab == null) {
        DisposableEffect(key) {
            onDispose {
                val open = app.pages.value
                if (open.indices.none { "${it + 1}/${open[it]}" == key }) saved.removeState(key)
            }
        }
    }
    // The page keeps its place, and only the bars around it change. Moving it to another layout can break the screen.
    val wide = LocalWide.current
    // Forms have their Save button at the bottom, so their messages come at the top.
    val atTop = tab == null && page.route !in MESSAGE_BELOW
    Row(Modifier.fillMaxSize()) {
        if (tab != null && wide) SideBar(tab, app::open)
        Column(Modifier.weight(1f)) {
            MessageHost(Modifier.weight(1f).then(if (tab == null && !atTop) Modifier.navigationBarsPadding() else Modifier), atTop, aboveAddButton = !wide && tab?.addRoute != null) {
                val sides = if (tab != null && wide) WindowInsetsSides.Vertical + WindowInsetsSides.End else TOP_AND_SIDES
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(sides))) {
                    saved.SaveableStateProvider(key) { KitPage(page) }
                    if (tab != null && !wide) AddButton(tab, Modifier.align(Alignment.BottomEnd).padding(18.dp))
                }
            }
            if (tab != null && !wide) BottomBar(page.route, app::open)
        }
    }
}

@Composable
private fun KitPage(page: Page) = when (page.route) {
    "more" -> MoreScreen()
    "backup" -> BackupPage()
    "restore" -> RestorePage()
    "licenses" -> LicensesPage()
    else -> AppPage(page)
}

private val TOP_AND_SIDES = WindowInsetsSides.Top + WindowInsetsSides.Horizontal

@Composable
private fun BottomBar(current: String, onOpen: (String) -> Unit) = NavigationBar(containerColor = colors.bar) {
    TABS.forEach { tab ->
        NavigationBarItem(tab.route == current, { onOpen(tab.route) }, { Icon(tab.icon, null) }, label = { TabLabel(tab.title) })
    }
}

@Composable
private fun SideBar(current: Tab, onOpen: (String) -> Unit) = NavigationRail(Modifier.fillMaxHeight(), containerColor = colors.bar) {
    Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
        // Here it cannot cover the page. Its space stays, so the tabs do not move.
        Box(Modifier.size(56.dp).align(Alignment.CenterHorizontally)) {
            current.addRoute?.let { route ->
                FloatingActionButton({ onOpen(route) }, shape = RoundedCornerShape(18.dp), containerColor = colors.main, contentColor = colors.onMain) {
                    Icon(AppIcons.Plus, current.addLabel)
                }
            }
        }
        TABS.forEach { tab ->
            NavigationRailItem(tab == current, { onOpen(tab.route) }, { Icon(tab.icon, null) }, label = { TabLabel(tab.title) })
        }
    }
}

/** Grows less than other text, because four tabs share one row. */
@Composable
private fun TabLabel(text: String) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f))) { Text(text, maxLines = 1) }
}

@Composable
private fun AddButton(tab: Tab, modifier: Modifier) {
    val app = LocalApp.current
    val route = tab.addRoute ?: return
    ExtendedFloatingActionButton(
        { app.open(route) }, modifier, shape = RoundedCornerShape(18.dp), containerColor = colors.main, contentColor = colors.onMain,
    ) {
        Icon(AppIcons.Plus, null)
        Text(tab.addLabel, Modifier.padding(start = 8.dp), style = type.titleMedium)
    }
}

private val LocalSnackbars = staticCompositionLocalOf<SnackbarHostState> { error("No messages") }

/** Receives messages for the whole app, so one that arrives while a page closes is not lost. */
@Composable
private fun Messages(content: @Composable () -> Unit) {
    val app = LocalApp.current
    val snackbars = remember { SnackbarHostState() }
    LaunchedEffect(app) {
        app.messages.collectLatest { message ->
            val result = snackbars.showSnackbar(message.text, message.undo?.let { "Undo" }, duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) message.undo?.let { undo -> app.inTurn { undo.run(); null } }
        }
    }
    CompositionLocalProvider(LocalSnackbars provides snackbars, content = content)
}

/** Shows results and offers Undo above whatever is on screen. */
@Composable
private fun MessageHost(modifier: Modifier = Modifier, atTop: Boolean = false, aboveAddButton: Boolean = false, content: @Composable () -> Unit) {
    val place = when {
        atTop -> Alignment.TopCenter
        LocalWide.current -> Alignment.BottomEnd
        else -> Alignment.BottomCenter
    }
    Box(modifier.fillMaxSize()) {
        content()
        SnackbarHost(
            LocalSnackbars.current,
            Modifier.align(place).then(if (atTop) Modifier else Modifier.imePadding())
                .windowInsetsPadding(WindowInsets.safeDrawing.only(if (atTop) TOP_AND_SIDES else WindowInsetsSides.Horizontal)).padding(8.dp)
                .padding(bottom = if (aboveAddButton) 80.dp else 0.dp).widthIn(max = 420.dp),
        )
    }
}

@Composable
fun EmptyText(text: String, modifier: Modifier = Modifier) = Text(text, modifier.padding(vertical = 20.dp), color = colors.soft)

/** A tab's page: title on top, everything scrolls, and the last row stays clear of the add button. */
@Composable
fun TabPage(title: String, action: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = edge).padding(top = 20.dp, bottom = 100.dp)) {
        ScreenTitle(title, action = action)
        content()
    }
}
