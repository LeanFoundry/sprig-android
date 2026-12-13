package app.sprig.browser.addons

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sprig.browser.BrowserActivity
import app.sprig.browser.Components
import app.sprig.browser.ui.EmptyText
import app.sprig.browser.ui.ListRow
import app.sprig.browser.ui.Overlay
import app.sprig.browser.ui.ScreenScaffold
import app.sprig.browser.ui.SectionHeader
import app.sprig.browser.ui.SwitchRow
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mozilla.components.browser.state.action.WebExtensionAction
import mozilla.components.browser.state.state.extension.WebExtensionPromptRequest
import mozilla.components.concept.engine.webextension.InstallationMethod
import mozilla.components.concept.engine.webextension.PermissionPromptResponse
import mozilla.components.feature.addons.Addon
import mozilla.components.feature.addons.ui.displayName
import mozilla.components.feature.addons.ui.translateSummary
import mozilla.components.lib.state.ext.observeAsComposableState

object AddonsUi {
    const val UBLOCK_ID = "uBlock0@raymondhill.net"
    const val UBLOCK_XPI = "https://addons.mozilla.org/firefox/downloads/latest/ublock-origin/latest.xpi"
    const val AMO = "addons.mozilla.org"

    /**
     * WebExtension APIs GeckoView doesn't implement on Android. An add-on that asks for one installs, but
     * the features built on it won't work.
     */
    val DESKTOP_ONLY = setOf(
        "bookmarks", "history", "menus", "contextMenus", "sessions", "tabHide", "topSites", "find",
        "pkcs11", "theme", "devtools", "search", "browserSettings", "captivePortal", "userScripts",
    )

    /** Offers uBlock Origin once, on first run, like Sprig for Windows offers its content blocker. */
    fun maybeOfferContentBlocker(activity: BrowserActivity) {
        val s = activity.components.settings
        if (s.contentBlockerOffered) return
        activity.ui.offerContentBlocker = true
    }

    fun installUblock(activity: BrowserActivity) {
        XpiInstaller.install(activity, activity.components.addons, UBLOCK_XPI, InstallationMethod.MANAGER)
    }

    /** Opens AMO's desktop site, where every add-on (not just the Android-tagged ones) has an install button. */
    fun browseAmo(activity: BrowserActivity) {
        val s = activity.components.settings
        s.desktopHosts = s.desktopHosts + AMO
        activity.ui.overlay = Overlay.None
        activity.actions.openInNewTab("https://$AMO/firefox/extensions/")
    }
}

@Composable
private fun AddonIcon(addon: Addon) {
    var bitmap by remember(addon.id) { mutableStateOf<Bitmap?>(addon.provideIcon()) }
    LaunchedEffect(addon.id, addon.iconUrl) {
        if (bitmap == null && addon.iconUrl.startsWith("https://")) {
            bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    URL(addon.iconUrl).openStream().use { android.graphics.BitmapFactory.decodeStream(it) }
                }.getOrNull()
            }
        }
    }
    val b = bitmap
    if (b != null) {
        Image(b.asImageBitmap(), null, Modifier.size(32.dp))
    } else {
        Icon(Icons.Filled.Extension, null, Modifier.size(32.dp))
    }
}

@Composable
fun AddonsScreen(activity: BrowserActivity, components: Components, onBack: () -> Unit) {
    val context = LocalContext.current
    var addons by remember { mutableStateOf<List<Addon>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    // Re-read the list whenever an extension is installed, removed, enabled or disabled.
    val extensions by components.store.observeAsComposableState { it.extensions }
    LaunchedEffect(extensions) {
        runCatching { components.addons.manager.getAddons() }
            .onSuccess { addons = it; error = null }
            .onFailure { error = it.message ?: "Couldn't load add-ons" }
    }
    ScreenScaffold("Add-ons", onBack, actions = {
        IconButton(onClick = { XpiInstaller.pickFile() }) { Icon(Icons.Filled.FolderOpen, "Install from file") }
    }) {
        val list = addons
        when {
            list == null && error == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            list == null -> EmptyText(error.orEmpty())
            else -> LazyColumn {
                // Our own built-in extension is an implementation detail.
                val visible = list.filter { it.id != app.sprig.browser.toolbar.TapExtension.ID }
                val installed = visible.filter { it.isInstalled() }
                val available = visible.filter { !it.isInstalled() }
                item { SectionHeader("Installed") }
                if (installed.isEmpty()) item { ListRow("No add-ons installed yet") }
                items(installed, key = { "i" + it.id }) { addon ->
                    ListRow(
                        title = addon.displayName(context),
                        subtitle = if (addon.isEnabled()) addon.translateSummary(context) else "Off",
                        leading = { AddonIcon(addon) },
                        onClick = { activity.ui.overlay = Overlay.AddonDetail(addon.id) },
                    )
                }
                if (available.isNotEmpty()) item { SectionHeader("Recommended") }
                items(available, key = { "a" + it.id }) { addon ->
                    ListRow(
                        title = addon.displayName(context),
                        subtitle = addon.translateSummary(context),
                        leading = { AddonIcon(addon) },
                        trailing = {
                            IconButton(onClick = {
                                XpiInstaller.install(activity, components.addons, addon.downloadUrl, InstallationMethod.MANAGER)
                            }) { Icon(Icons.Filled.Add, "Install") }
                        },
                        onClick = { activity.ui.overlay = Overlay.AddonDetail(addon.id) },
                    )
                }
                item { SectionHeader("More") }
                item {
                    ListRow("Find more on addons.mozilla.org", "Opens the desktop site; tap “Add to Firefox”",
                        icon = Icons.Filled.Public, onClick = { AddonsUi.browseAmo(activity) })
                }
                item {
                    ListRow("Install from file", "A signed .xpi file", icon = Icons.Filled.FolderOpen,
                        onClick = { XpiInstaller.pickFile() })
                }
            }
        }
    }
}

@Composable
fun AddonDetailScreen(activity: BrowserActivity, components: Components, addonId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    var addon by remember { mutableStateOf<Addon?>(null) }
    var reloads by remember { mutableIntStateOf(0) }
    val extensions by components.store.observeAsComposableState { it.extensions }
    LaunchedEffect(addonId, extensions, reloads) {
        addon = runCatching { components.addons.manager.getAddons() }.getOrNull()?.firstOrNull { it.id == addonId }
    }
    val manager = components.addons.manager
    val a = addon
    ScreenScaffold(a?.displayName(context) ?: "Add-on", onBack) {
        if (a == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@ScreenScaffold
        }
        val failed: (Throwable) -> Unit = { activity.runOnUiThread { activity.ui.message = it.message ?: "Failed" } }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                AddonIcon(a)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(a.displayName(context), fontSize = 18.sp)
                    val by = a.author?.name
                    Text(listOfNotNull(by?.let { "by $it" }, a.version.ifEmpty { null }).joinToString(" · "),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                }
            }
            Text(a.translateSummary(context), Modifier.padding(horizontal = 16.dp))
            if (!a.isInstalled()) {
                Button(
                    onClick = { XpiInstaller.install(activity, components.addons, a.downloadUrl, InstallationMethod.MANAGER) },
                    modifier = Modifier.padding(16.dp),
                ) { Text("Install") }
                return@Column
            }
            if (a.isDisabledAsUnsupported() || a.isDisabledAsBlocklisted() || a.isDisabledAsNotCorrectlySigned() ||
                a.isDisabledAsIncompatible()
            ) {
                Text("Firefox turned this add-on off: it is unsupported, blocked, unsigned or incompatible.",
                    color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
            }
            SwitchRow("On", null, a.isEnabled()) { on ->
                if (on) manager.enableAddon(a, onSuccess = { reloads++ }, onError = failed)
                else manager.disableAddon(a, onSuccess = { reloads++ }, onError = failed)
            }
            SwitchRow("Run in private tabs", null, a.isAllowedInPrivateBrowsing()) { on ->
                manager.setAddonAllowedInPrivateBrowsing(a, on, onSuccess = { reloads++ }, onError = failed)
            }
            val ext = extensions[a.id]
            if (ext?.browserAction != null) {
                val pinned = components.settings.pinnedActions
                SwitchRow("Button in the toolbar", "Up to 2 add-ons; the rest are in ⋮", a.id in pinned) {
                    activity.actions.togglePinned(a.id)
                    reloads++
                }
            }
            val options = a.installedState?.optionsPageUrl
            if (!options.isNullOrEmpty()) {
                ListRow("Settings", "Opens the add-on's settings in a tab", onClick = {
                    activity.ui.overlay = Overlay.None
                    activity.actions.openInNewTab(options)
                })
            }
            val desktopOnly = a.permissions.filter { it in AddonsUi.DESKTOP_ONLY }
            if (desktopOnly.isNotEmpty()) {
                Text("Uses features Firefox for Android lacks (${desktopOnly.joinToString()}); parts may not work.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
            }
            OutlinedButton(
                onClick = { manager.uninstallAddon(a, onSuccess = { activity.runOnUiThread(onBack) }, onError = { _, e -> failed(e) }) },
                modifier = Modifier.padding(16.dp),
            ) { Text("Remove") }
        }
    }
}

/** Dialogs GeckoView asks for while installing: permissions, failures, done. Always composed. */
@Composable
fun ExtensionPrompts(activity: BrowserActivity, components: Components) {
    val request by components.store.observeAsComposableState { it.webExtensionPromptRequest }
    val consume = { components.store.dispatch(WebExtensionAction.ConsumePromptRequestWebExtensionAction) }
    when (val r = request) {
        is WebExtensionPromptRequest.AfterInstallation.Permissions.Required -> {
            var privateOk by remember(r.instanceId) { mutableStateOf(false) }
            val name = r.extension.getMetadata()?.name ?: r.extension.id
            val described = Addon.localizePermissions(r.permissions, activity) + OriginText.describe(r.origins)
            val desktopOnly = r.permissions.filter { it in AddonsUi.DESKTOP_ONLY }
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Add $name?") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        if (described.isNotEmpty()) {
                            Text("It will be able to:")
                            described.forEach { Text("• $it", Modifier.padding(top = 4.dp)) }
                        }
                        if (desktopOnly.isNotEmpty()) {
                            Text("Firefox for Android lacks some features it uses (${desktopOnly.joinToString()}); " +
                                "parts may not work.", color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 12.dp))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            Checkbox(privateOk, { privateOk = it })
                            Text("Run in private tabs")
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        r.onConfirm(PermissionPromptResponse(isPermissionsGranted = true, isPrivateModeGranted = privateOk))
                        consume()
                    }) { Text("Add") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        r.onConfirm(PermissionPromptResponse(isPermissionsGranted = false))
                        consume()
                    }) { Text("Cancel") }
                },
            )
        }
        is WebExtensionPromptRequest.AfterInstallation.Permissions.Optional -> {
            val name = r.extension.getMetadata()?.name ?: r.extension.id
            val described = Addon.localizePermissions(r.permissions, activity) + OriginText.describe(r.origins)
            AlertDialog(
                onDismissRequest = {},
                title = { Text("$name asks for more access") },
                text = { Column { described.forEach { Text("• $it") } } },
                confirmButton = { TextButton(onClick = { r.onConfirm(true); consume() }) { Text("Allow") } },
                dismissButton = { TextButton(onClick = { r.onConfirm(false); consume() }) { Text("Deny") } },
            )
        }
        is WebExtensionPromptRequest.AfterInstallation.PostInstallation -> {
            val name = r.extension.getMetadata()?.name ?: r.extension.id
            LaunchedEffect(r) {
                activity.ui.message = "$name added"
                consume()
            }
        }
        is WebExtensionPromptRequest.BeforeInstallation.InstallationFailed -> {
            LaunchedEffect(r) {
                activity.ui.message = "Add-on not installed: " + (r.exception.message ?: "error")
                consume()
            }
        }
        else -> Unit
    }

    if (activity.ui.offerContentBlocker) {
        val done = {
            components.settings.contentBlockerOffered = true
            activity.ui.offerContentBlocker = false
        }
        AlertDialog(
            onDismissRequest = done,
            title = { Text("Block ads and trackers?") },
            text = { Text("uBlock Origin is a free, open-source content blocker. You can remove it in ⋮ → Add-ons.") },
            confirmButton = {
                TextButton(onClick = { done(); AddonsUi.installUblock(activity) }) { Text("Install") }
            },
            dismissButton = { TextButton(onClick = done) { Text("Not now") } },
        )
    }
}
