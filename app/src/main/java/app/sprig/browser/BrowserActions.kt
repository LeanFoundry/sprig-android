package app.sprig.browser

import android.content.Intent
import androidx.lifecycle.lifecycleScope
import app.sprig.browser.ui.MenuActions
import app.sprig.browser.ui.Overlay
import app.sprig.browser.ui.UiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mozilla.components.browser.state.selector.selectedTab
import mozilla.components.browser.state.state.TabSessionState
import mozilla.components.browser.state.state.WebExtensionState
import mozilla.components.concept.engine.webextension.Action

/** Commands shared by the toolbar, the menu and the overlays. */
class BrowserActions(
    private val activity: BrowserActivity,
    private val components: Components,
    private val ui: UiState,
) : MenuActions {
    private val store get() = components.store
    private val settings get() = components.settings
    private val tab get() = store.state.selectedTab

    fun toUrl(text: String) = AddressInput.toUrl(text, settings.searchUrl, settings.siteSearch)

    /** Loads what the user typed in the selected tab. */
    fun go(text: String) {
        ui.overlay = Overlay.None
        val url = toUrl(text)
        val current = tab
        if (current == null) {
            components.tabsUseCases.addTab(url, selectTab = true)
        } else {
            components.sessionUseCases.loadUrl(url, current.id)
        }
        activity.engineView.asView().requestFocus()
    }

    fun openInNewTab(url: String, private: Boolean = false) {
        components.tabsUseCases.addTab(url, selectTab = true, private = private)
    }

    override fun newTab(private: Boolean) {
        components.tabsUseCases.addTab("about:blank", selectTab = true, private = private)
        ui.overlay = Overlay.EditAddress("")
    }

    fun selectTab(id: String) {
        components.tabsUseCases.selectTab(id)
        ui.overlay = Overlay.None
    }

    fun closeTab(id: String) = components.tabsUseCases.removeTab(id)

    fun closeAllTabs(private: Boolean) {
        if (private) components.tabsUseCases.removePrivateTabs() else components.tabsUseCases.removeNormalTabs()
    }

    override fun back() = components.sessionUseCases.goBack()
    override fun forward() = components.sessionUseCases.goForward()
    override fun reload() = components.sessionUseCases.reload()
    override fun stop() = components.sessionUseCases.stopLoading()

    override fun share() {
        val t = tab ?: return
        val url = if (settings.stripTrackingOnCopy) AddressInput.stripTracking(t.content.url) else t.content.url
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
            putExtra(Intent.EXTRA_SUBJECT, t.content.title)
        }
        activity.startActivity(Intent.createChooser(send, null))
    }

    fun copyAddress(url: String) {
        activity.copyToClipboard(if (settings.stripTrackingOnCopy) AddressInput.stripTracking(url) else url)
        ui.overlay = Overlay.None
        ui.message = "Address copied"
    }

    suspend fun isBookmarked(url: String): Boolean = withContext(Dispatchers.IO) {
        components.bookmarks.getBookmarksWithUrl(url).getOrNull().orEmpty().isNotEmpty()
    }

    override fun toggleBookmark() {
        val t = tab ?: return
        val url = t.content.url
        activity.lifecycleScope.launch {
            val existing = withContext(Dispatchers.IO) {
                components.bookmarks.getBookmarksWithUrl(url).getOrNull().orEmpty()
            }
            withContext(Dispatchers.IO) {
                if (existing.isEmpty()) {
                    components.bookmarks.addItem(Places.MOBILE_ROOT, url, t.content.title.ifBlank { url }, null)
                } else {
                    existing.forEach { components.bookmarks.deleteNode(it.guid) }
                }
            }
            ui.message = if (existing.isEmpty()) "Bookmarked" else "Bookmark removed"
        }
    }

    override fun findInPage() {
        ui.findInPage = true
    }

    /** Name of the installed app that handles [url], such as Teams for a meeting link. Call off the main thread. */
    fun appFor(url: String): String? {
        if (!url.startsWith("http")) return null
        val redirect = components.appLinksUseCases.appLinkRedirect(url)
        return if (redirect.hasExternalApp()) redirect.appName ?: "app" else null
    }

    override fun openInApp() {
        val url = tab?.content?.url ?: return
        activity.lifecycleScope.launch {
            val intent = withContext(Dispatchers.IO) { components.appLinksUseCases.appLinkRedirect(url).appIntent }
            if (intent != null) components.appLinksUseCases.openAppLink(intent)
        }
    }

    fun find(text: String) {
        val session = tab?.engineState?.engineSession ?: return
        if (text.isEmpty()) session.clearFindMatches() else session.findAll(text)
    }

    fun findNext(forward: Boolean) {
        tab?.engineState?.engineSession?.findNext(forward)
    }

    fun closeFind() {
        tab?.engineState?.engineSession?.clearFindMatches()
        ui.findInPage = false
    }

    override fun setDesktopSite(on: Boolean) {
        val t = tab ?: return
        val host = AddressInput.host(t.content.url)
        if (host.isNotEmpty()) settings.desktopHosts = if (on) settings.desktopHosts + host else settings.desktopHosts - host
        components.sessionUseCases.requestDesktopSite(on, t.id)
    }

    /** Sites the user switched to desktop mode keep it in every tab. */
    fun applyDesktopModeFor(tabId: String, host: String) {
        if (host.isEmpty()) return
        val t = store.state.tabs.firstOrNull { it.id == tabId } ?: return
        val want = host in settings.desktopHosts
        if (want != t.content.desktopMode) components.sessionUseCases.requestDesktopSite(want, tabId)
    }

    override fun setTapToShow(on: Boolean) {
        val host = AddressInput.host(tab?.content?.url)
        if (host.isEmpty()) return
        settings.tapDisabledHosts = if (on) settings.tapDisabledHosts - host else settings.tapDisabledHosts + host
    }

    override fun setZoom(percent: Int) {
        settings.zoomPercent = percent
        components.applyZoom()
    }

    override fun setFullScreen(on: Boolean) = activity.setFullScreen(on)

    override fun open(overlay: Overlay) {
        ui.overlay = overlay
    }

    override fun runAction(ext: WebExtensionState, action: Action) {
        ui.overlay = Overlay.None
        action.onClick()
    }

    override fun togglePinned(extId: String) {
        val pinned = settings.pinnedActions
        settings.pinnedActions = if (extId in pinned) {
            pinned - extId
        } else {
            (pinned + extId).takeLast(Settings.MAX_PINNED_ACTIONS)
        }
    }

    /** Toolbar buttons of enabled extensions, with the selected tab's overrides applied. */
    fun extensionActions(tab: TabSessionState?): List<Pair<WebExtensionState, Action>> =
        store.state.extensions.values
            .filter { it.enabled && (tab?.content?.private != true || it.allowedInPrivateBrowsing) }
            .mapNotNull { ext ->
                val global = ext.browserAction ?: return@mapNotNull null
                val override = tab?.extensionState?.get(ext.id)?.browserAction
                ext to global.copyWithOverride(override)
            }
            .sortedBy { it.first.name?.lowercase() ?: it.first.id }
}
