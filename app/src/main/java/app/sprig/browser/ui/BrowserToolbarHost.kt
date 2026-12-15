package app.sprig.browser.ui

import app.sprig.browser.AddressInput
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sprig.browser.BrowserActivity
import app.sprig.browser.Components
import app.sprig.browser.addons.ExtensionPrompts
import kotlinx.coroutines.delay
import mozilla.components.browser.state.selector.selectedTab
import mozilla.components.lib.state.ext.observeAsComposableState

/** The bottom (or top) bar: the toolbar, or the find-in-page bar while finding. */
@Composable
fun BrowserToolbarHost(activity: BrowserActivity, components: Components, ui: UiState) {
    val settings = components.settings
    val change by settings.changes.collectAsState()
    val atBottom = remember(change) { settings.toolbarAtBottom }
    val tab by components.store.observeAsComposableState { it.selectedTab }
    val tabCount by components.store.observeAsComposableState { s ->
        val private = s.selectedTab?.content?.private == true
        s.tabs.count { it.content.private == private }
    }
    val extensions by components.store.observeAsComposableState { it.extensions }
    val pinnedIds = remember(change) { settings.pinnedActions }
    val pinned = remember(tab, extensions, pinnedIds) {
        activity.actions.extensionActions(tab).filter { it.first.id in pinnedIds }
    }

    Column {
        val message = ui.message
        if (atBottom) MessageLine(message) { ui.message = null }
        if (ui.findInPage) {
            FindBar(activity, components, atBottom)
        } else {
            BrowserToolbar(
                model = ToolbarModel(tab, tabCount, pinned),
                atBottom = atBottom,
                onTabs = {
                    activity.thumbnails.requestScreenshot("tabs")
                    ui.overlay = Overlay.Tabs
                },
                onAddress = { ui.overlay = Overlay.EditAddress(tab?.content?.url?.takeIf { it != "about:blank" }?.let(AddressInput::display).orEmpty()) },
                onMenu = { ui.overlay = Overlay.Menu },
                onAction = { ext, action -> activity.actions.runAction(ext, action) },
            )
        }
        if (!atBottom) MessageLine(message) { ui.message = null }
    }
    ExtensionPrompts(activity, components)
}

@Composable
private fun MessageLine(message: String?, onDone: () -> Unit) {
    LaunchedEffect(message) {
        if (message != null) {
            delay(2500)
            onDone()
        }
    }
    AnimatedVisibility(visible = message != null) {
        Surface(
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(message.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
        }
    }
}

@Composable
private fun FindBar(activity: BrowserActivity, components: Components, atBottom: Boolean) {
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val results by components.store.observeAsComposableState { it.selectedTab?.content?.findResults.orEmpty() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query) { activity.actions.find(query) }
    val last = results.lastOrNull()
    val insets = if (atBottom) WindowInsets.navigationBars.only(WindowInsetsSides.Bottom) else WindowInsets(0)
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.windowInsetsPadding(insets).height(56.dp).padding(horizontal = 4.dp),
        ) {
            TextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Find in page") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { activity.actions.findNext(true) }),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                ),
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
            if (query.isNotEmpty() && last != null) {
                val text = if (last.numberOfMatches == 0) "0/0" else "${last.activeMatchOrdinal + 1}/${last.numberOfMatches}"
                Text(text, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 6.dp))
            }
            IconButton(onClick = { activity.actions.findNext(false) }) { Icon(Icons.Filled.KeyboardArrowUp, "Previous") }
            IconButton(onClick = { activity.actions.findNext(true) }) { Icon(Icons.Filled.KeyboardArrowDown, "Next") }
            IconButton(onClick = { activity.actions.closeFind() }) { Icon(Icons.Filled.Close, "Close find") }
        }
    }
}
