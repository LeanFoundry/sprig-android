package app.sprig.browser.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.sprig.browser.Settings
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mozilla.components.browser.state.state.TabSessionState
import mozilla.components.browser.state.state.WebExtensionState
import mozilla.components.concept.engine.webextension.Action

/** Everything the ⋮ menu can do. Implemented by the activity. */
interface MenuActions {
    fun back()
    fun forward()
    fun reload()
    fun stop()
    fun share()
    fun toggleBookmark()
    fun newTab(private: Boolean)
    fun findInPage()
    fun openInApp()
    fun setDesktopSite(on: Boolean)
    fun setTapToShow(on: Boolean)
    fun setZoom(percent: Int)
    fun setFullScreen(on: Boolean)
    fun open(overlay: Overlay)
    fun runAction(ext: WebExtensionState, action: Action)
    fun togglePinned(extId: String)
}

data class MenuModel(
    val tab: TabSessionState?,
    val bookmarked: Boolean,
    val desktopSite: Boolean,
    val tapToShow: Boolean,
    val tapToShowGlobal: Boolean,
    val actions: List<Pair<WebExtensionState, Action>>,
    val pinned: List<String>,
    /** Installed app that handles the page address, or null. */
    val appName: String? = null,
    /** Page text zoom in percent; one of [Settings.ZOOM_STEPS]. */
    val zoom: Int = 100,
    /** Full screen setting for the current orientation; null hides the button (split screen). */
    val fullScreen: Boolean? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MenuSheet(model: MenuModel, actions: MenuActions, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    fun run(block: () -> Unit) {
        onDismiss()
        block()
    }
    val content = model.tab?.content
    var extensionsPage by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        if (extensionsPage) {
            BackHandler { extensionsPage = false }
            ExtensionsPage(model, actions, onBack = { extensionsPage = false }, run = ::run)
            return@ModalBottomSheet
        }
        Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState())) {
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            ) {
                IconButton(onClick = { run(actions::back) }, enabled = content?.canGoBack == true) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                }
                IconButton(onClick = { run(actions::forward) }, enabled = content?.canGoForward == true) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, "Forward")
                }
                if (content?.loading == true) {
                    IconButton(onClick = { run(actions::stop) }) { Icon(Icons.Filled.Close, "Stop") }
                } else {
                    IconButton(onClick = { run(actions::reload) }, enabled = content != null) {
                        Icon(Icons.Filled.Refresh, "Reload")
                    }
                }
                IconButton(onClick = { run(actions::toggleBookmark) }, enabled = content != null) {
                    Icon(if (model.bookmarked) Icons.Filled.Star else Icons.Filled.StarBorder,
                        if (model.bookmarked) "Remove bookmark" else "Bookmark")
                }
                IconButton(onClick = { run(actions::share) }, enabled = content != null) {
                    Icon(Icons.Filled.Share, "Share")
                }
            }
            HorizontalDivider()
            ListRow("New tab", icon = Icons.Filled.Add, onClick = { run { actions.newTab(false) } })
            ListRow("New private tab", icon = Icons.Filled.VisibilityOff, onClick = { run { actions.newTab(true) } })
            model.appName?.let { app ->
                ListRow("Open in $app", icon = Icons.AutoMirrored.Filled.OpenInNew, onClick = { run(actions::openInApp) })
            }
            ListRow("Find in page", icon = Icons.Filled.FindInPage, onClick = { run(actions::findInPage) })
            SwitchRow("Desktop site", checked = model.desktopSite, onChange = { run { actions.setDesktopSite(it) } })
            ZoomRow(model.zoom, actions::setZoom, model.fullScreen) { on -> run { actions.setFullScreen(on) } }
            if (model.tapToShowGlobal) {
                SwitchRow(
                    "Tap shows toolbar on this site",
                    checked = model.tapToShow,
                    onChange = { run { actions.setTapToShow(it) } },
                )
            }
            if (model.actions.isNotEmpty()) {
                ListRow(
                    "Extensions",
                    icon = Icons.Filled.Extension,
                    trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                    onClick = { extensionsPage = true },
                )
            }
            HorizontalDivider()
            ListRow("Bookmarks", icon = Icons.Filled.Bookmarks, onClick = { run { actions.open(Overlay.Bookmarks) } })
            ListRow("History", icon = Icons.Filled.History, onClick = { run { actions.open(Overlay.History) } })
            ListRow("Downloads", icon = Icons.Filled.Download, onClick = { run { actions.open(Overlay.Downloads) } })
            ListRow("Add-ons", icon = Icons.Filled.Extension, onClick = { run { actions.open(Overlay.Addons) } })
            ListRow("Settings", icon = Icons.Filled.Settings, onClick = { run { actions.open(Overlay.Settings) } })
        }
    }
}

/** The enabled add-ons' buttons. A tap runs one; the pin puts its button in the toolbar. */
@Composable
private fun ExtensionsPage(model: MenuModel, actions: MenuActions, onBack: () -> Unit, run: (() -> Unit) -> Unit) {
    Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to menu") }
            Text("Extensions", fontSize = 18.sp, fontWeight = FontWeight.Medium)
        }
        Text(
            "Pinned extensions get a toolbar button, up to ${Settings.MAX_PINNED_ACTIONS}.",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        HorizontalDivider()
        model.actions.forEach { (ext, action) ->
            val icon = rememberActionIcon(action)
            val pinned = ext.id in model.pinned
            ListRow(
                title = action.title ?: ext.name ?: ext.id,
                subtitle = action.badgeText?.takeIf { it.isNotEmpty() },
                leading = {
                    if (icon != null) {
                        Image(icon.asImageBitmap(), null, Modifier.size(22.dp))
                    } else {
                        Icon(Icons.Filled.Extension, null, Modifier.size(22.dp))
                    }
                },
                trailing = {
                    IconButton(onClick = { actions.togglePinned(ext.id) }) {
                        Icon(
                            if (pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            if (pinned) "Unpin from toolbar" else "Pin to toolbar",
                        )
                    }
                },
                onClick = { run { actions.runAction(ext, action) } },
            )
        }
    }
}

/**
 * Steps the zoom level through [Settings.ZOOM_STEPS]; the percentage resets it to 100%. Keeps the menu open.
 * The last button toggles full screen for the current orientation; null [fullScreen] hides it.
 */
@Composable
private fun ZoomRow(percent: Int, onChange: (Int) -> Unit, fullScreen: Boolean?, onFullScreen: (Boolean) -> Unit) {
    val steps = Settings.ZOOM_STEPS
    val i = steps.indexOf(percent).takeIf { it >= 0 } ?: steps.indexOf(100)
    ListRow(
        title = "Zoom",
        icon = Icons.Filled.ZoomIn,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onChange(steps[i - 1]) }, enabled = i > 0) {
                    Icon(Icons.Filled.Remove, "Zoom out")
                }
                TextButton(onClick = { onChange(100) }, enabled = percent != 100) { Text("$percent%") }
                IconButton(onClick = { onChange(steps[i + 1]) }, enabled = i < steps.lastIndex) {
                    Icon(Icons.Filled.Add, "Zoom in")
                }
                if (fullScreen != null) {
                    IconButton(onClick = { onFullScreen(!fullScreen) }) {
                        Icon(
                            if (fullScreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                            if (fullScreen) "Exit full screen" else "Full screen",
                        )
                    }
                }
            }
        },
    )
}
