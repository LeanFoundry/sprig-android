package app.sprig.browser.ui

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.sprig.browser.AddressInput
import app.sprig.browser.BrowserActivity
import app.sprig.browser.Components
import app.sprig.browser.addons.AddonDetailScreen
import app.sprig.browser.addons.AddonsScreen
import mozilla.components.browser.state.selector.selectedTab
import mozilla.components.lib.state.ext.observeAsComposableState

/** Draws the current [Overlay] over the page. */
@Composable
fun BrowserOverlays(activity: BrowserActivity, components: Components, ui: UiState) {
    val actions = activity.actions
    val settings = components.settings
    val change by settings.changes.collectAsState()
    val close = { ui.overlay = Overlay.None }
    when (val overlay = ui.overlay) {
        Overlay.None -> Unit
        is Overlay.EditAddress -> AddressEditor(
            initial = overlay.text,
            atBottom = remember(change) { settings.toolbarAtBottom },
            browserState = { components.store.state },
            history = components.history,
            bookmarks = components.bookmarks,
            onGo = actions::go,
            onSwitchTab = actions::selectTab,
            onCopy = actions::copyAddress,
            onDismiss = close,
        )
        Overlay.Tabs -> {
            val tabs by components.store.observeAsComposableState { it.tabs }
            val selected by components.store.observeAsComposableState { it.selectedTab }
            TabSwitcher(
                tabs = tabs,
                selectedId = selected?.id,
                startPrivate = selected?.content?.private == true,
                thumbnails = components.thumbnailStorage,
                onSelect = actions::selectTab,
                onClose = actions::closeTab,
                onCloseAll = actions::closeAllTabs,
                onNewTab = actions::newTab,
                onDismiss = close,
            )
        }
        Overlay.Menu -> {
            val tab by components.store.observeAsComposableState { it.selectedTab }
            val extensions by components.store.observeAsComposableState { it.extensions }
            var bookmarked by remember { mutableStateOf(false) }
            val url = tab?.content?.url.orEmpty()
            LaunchedEffect(url) { bookmarked = url.isNotEmpty() && actions.isBookmarked(url) }
            var appName by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(url) { appName = withContext(Dispatchers.IO) { actions.appFor(url) } }
            val host = AddressInput.host(url)
            val configuration = LocalConfiguration.current
            val model = remember(tab, extensions, bookmarked, appName, change, configuration) {
                MenuModel(
                    tab = tab,
                    bookmarked = bookmarked,
                    desktopSite = tab?.content?.desktopMode == true,
                    tapToShow = host !in settings.tapDisabledHosts,
                    tapToShowGlobal = settings.tapToShow && host.isNotEmpty(),
                    actions = actions.extensionActions(tab),
                    pinned = settings.pinnedActions,
                    appName = appName,
                    zoom = settings.zoomPercent,
                    fullScreen = activity.fullScreenSetting,
                    landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
                )
            }
            MenuSheet(model, actions, onDismiss = { if (ui.overlay == Overlay.Menu) close() })
        }
        Overlay.Settings -> SettingsScreen(activity, components, onBack = close)
        Overlay.History -> HistoryScreen(components, onOpen = actions::go, onBack = close)
        Overlay.Bookmarks -> BookmarksScreen(components, onOpen = actions::go, onBack = close)
        Overlay.Downloads -> DownloadsScreen(activity, components, onBack = close)
        Overlay.Addons -> AddonsScreen(activity, components, onBack = close)
        is Overlay.AddonDetail -> AddonDetailScreen(activity, components, overlay.addonId,
            onBack = { ui.overlay = Overlay.Addons })
    }
}
