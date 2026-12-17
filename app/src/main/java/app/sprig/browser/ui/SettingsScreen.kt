package app.sprig.browser.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.sprig.browser.BrowserActivity
import app.sprig.browser.BuildConfig
import app.sprig.browser.Components
import app.sprig.browser.SiteSearch
import app.sprig.browser.Theme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mozilla.components.concept.engine.Engine
import org.mozilla.geckoview.BuildConfig as GeckoBuildConfig

@Composable
fun SettingsScreen(activity: BrowserActivity, components: Components, onBack: () -> Unit) {
    val s = components.settings
    val change by s.changes.collectAsState()
    var dialog by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    fun refresh() = change

    ScreenScaffold("Settings", onBack) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            refresh()
            SectionHeader("Toolbar")
            SwitchRow("Toolbar at the bottom", "Off puts it at the top", s.toolbarAtBottom) {
                activity.setToolbarAtBottom(it)
            }
            SwitchRow("Show on scroll up", "Scrolling back up shows the toolbar", s.showOnScrollUp) {
                s.showOnScrollUp = it
            }
            SwitchRow("Tap on the page shows the toolbar", "A tap on text or empty space; links and buttons work as usual",
                s.tapToShow) { s.tapToShow = it }
            if (s.tapDisabledHosts.isNotEmpty()) {
                ListRow("Sites where taps don't show the toolbar", s.tapDisabledHosts.sorted().joinToString(", "),
                    onClick = { dialog = { HostListDialog(s.tapDisabledHosts, { s.tapDisabledHosts = it }) { dialog = null } } })
            }
            SwitchRow("Full screen in landscape", "Hides the status and navigation bars", s.fullScreenLandscape) {
                s.fullScreenLandscape = it
                activity.applyScreenMode()
            }
            SwitchRow("Full screen in portrait", null, s.fullScreenPortrait) {
                s.fullScreenPortrait = it
                activity.applyScreenMode()
            }

            SectionHeader("Search")
            ListRow("Search address", s.searchUrl, onClick = {
                dialog = {
                    TextDialog("Search address", "Use %s where the search words go", s.searchUrl,
                        validate = { it.contains("%s") }, onSave = { s.searchUrl = it.trim() }) { dialog = null }
                }
            })
            ListRow("Site keywords", s.siteSearch.joinToString("  ") { it.keyword }, onClick = {
                dialog = { SiteSearchDialog(s.siteSearch, { s.siteSearch = it }) { dialog = null } }
            })

            SectionHeader("General")
            ListRow("Theme", s.theme.name.lowercase().replaceFirstChar { it.uppercase() }, onClick = {
                dialog = {
                    ChoiceDialog("Theme", Theme.entries.map { it.name.lowercase().replaceFirstChar { c -> c.uppercase() } },
                        s.theme.ordinal, onPick = {
                            s.theme = Theme.entries[it]
                            components.engine.settings.preferredColorScheme = Components.colorScheme(s.theme)
                            activity.applyBarColors()
                        }) { dialog = null }
                }
            })
            SwitchRow("Enable force zoom", "Pinch zoom works on sites that block it", s.forceZoom) {
                s.forceZoom = it
                components.engine.settings.forceUserScalableContent = it
            }
            SwitchRow("Reopen tabs on start", null, s.restoreSession) { s.restoreSession = it }
            SwitchRow("Remove tracking from copied links", "Strips utm_ and similar parameters when copying or sharing",
                s.stripTrackingOnCopy) { s.stripTrackingOnCopy = it }
            ListRow("Clear browsing data", "History, cookies, cache, site permissions", onClick = {
                dialog = { ClearDataDialog(components) { dialog = null; activity.ui.message = "Browsing data cleared" } }
            })

            SectionHeader("Add-ons")
            ListRow("Custom add-on collection",
                if (s.amoCollectionUser.isEmpty()) "Not set; shows Mozilla's recommended list"
                else "${s.amoCollectionUser} / ${s.amoCollectionName}",
                onClick = { dialog = { CollectionDialog(components) { dialog = null } } })

            SectionHeader("Developer")
            SwitchRow("Remote debugging", "Lets desktop Firefox debug pages over USB (applies after restart)",
                s.remoteDebugging) {
                s.remoteDebugging = it
                components.engine.settings.remoteDebuggingEnabled = it
            }

            SectionHeader("About")
            ListRow("Sprig ${BuildConfig.VERSION_NAME}", "GeckoView ${GeckoBuildConfig.MOZ_APP_VERSION}")
        }
    }
    dialog?.invoke()
}

@Composable
fun TextDialog(
    title: String,
    hint: String?,
    initial: String,
    validate: (String) -> Boolean = { true },
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                if (hint != null) Text(hint, Modifier.padding(bottom = 8.dp))
                OutlinedTextField(text, { text = it }, singleLine = true, isError = !validate(text))
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text); onDismiss() }, enabled = validate(text)) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ChoiceDialog(title: String, options: List<String>, selected: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEachIndexed { i, label ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        RadioButton(selected = i == selected, onClick = { onPick(i); onDismiss() })
                        Text(label)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun HostListDialog(hosts: Set<String>, onChange: (Set<String>) -> Unit, onDismiss: () -> Unit) {
    var current by remember { mutableStateOf(hosts) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Taps don't show the toolbar on") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                current.sorted().forEach { host ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(host, Modifier.weight(1f))
                        IconButton(onClick = { current = current - host; onChange(current) }) {
                            Icon(Icons.Filled.Delete, "Remove $host")
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

@Composable
private fun SiteSearchDialog(list: List<SiteSearch>, onChange: (List<SiteSearch>) -> Unit, onDismiss: () -> Unit) {
    var current by remember { mutableStateOf(list) }
    var keyword by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Site keywords") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Type a keyword, a space and your search: \"w cats\" searches Wikipedia.")
                current.forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                            Text(item.keyword)
                            Text(item.url, maxLines = 1)
                        }
                        IconButton(onClick = { current = current - item; onChange(current) }) {
                            Icon(Icons.Filled.Delete, "Remove ${item.keyword}")
                        }
                    }
                }
                OutlinedTextField(keyword, { keyword = it.trim() }, label = { Text("Keyword") }, singleLine = true)
                OutlinedTextField(url, { url = it.trim() }, label = { Text("Address with %s") }, singleLine = true)
                TextButton(
                    enabled = keyword.isNotEmpty() && url.contains("%s"),
                    onClick = {
                        current = current.filter { it.keyword != keyword } + SiteSearch(keyword, url)
                        onChange(current)
                        keyword = ""
                        url = ""
                    },
                ) { Text("Add") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

@Composable
private fun CollectionDialog(components: Components, onDismiss: () -> Unit) {
    val s = components.settings
    var user by remember { mutableStateOf(s.amoCollectionUser) }
    var name by remember { mutableStateOf(s.amoCollectionName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom add-on collection") },
        text = {
            Column {
                Text("From the collection's address on addons.mozilla.org: …/collections/USER/NAME/. " +
                    "Applies after Sprig restarts.")
                OutlinedTextField(user, { user = it }, label = { Text("User ID or name") }, singleLine = true)
                OutlinedTextField(name, { name = it }, label = { Text("Collection name") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                s.amoCollectionUser = user
                s.amoCollectionName = name
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = {
                s.amoCollectionUser = ""
                s.amoCollectionName = ""
                onDismiss()
            }) { Text("Reset") }
        },
    )
}

@Composable
private fun ClearDataDialog(components: Components, onDone: () -> Unit) {
    var history by remember { mutableStateOf(true) }
    var cookies by remember { mutableStateOf(true) }
    var cache by remember { mutableStateOf(true) }
    var permissions by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Clear browsing data") },
        text = {
            Column {
                CheckRow("History", history) { history = it }
                CheckRow("Cookies and site data", cookies) { cookies = it }
                CheckRow("Cached images and files", cache) { cache = it }
                CheckRow("Site permissions", permissions) { permissions = it }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    if (history) withContext(Dispatchers.IO) { components.history.deleteEverything() }
                    var types = 0
                    if (cookies) types = types or Engine.BrowsingData.COOKIES or Engine.BrowsingData.DOM_STORAGES
                    if (cache) types = types or Engine.BrowsingData.ALL_CACHES
                    if (permissions) types = types or Engine.BrowsingData.PERMISSIONS
                    if (types != 0) components.engine.clearData(Engine.BrowsingData.select(types))
                    onDone()
                }
            }) { Text("Clear") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onChange)
        Text(label)
    }
}
