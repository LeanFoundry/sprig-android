package app.sprig.browser

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A site keyword: typing "w cats" in the address field searches Wikipedia for "cats". */
data class SiteSearch(val keyword: String, val url: String)

enum class Theme { SYSTEM, LIGHT, DARK }

/**
 * App settings in SharedPreferences. Reads are synchronous because the toolbar and engine need them at startup;
 * [changes] ticks after every write so Compose screens can recompose.
 */
class Settings(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes.asStateFlow()

    private fun bool(key: String, default: Boolean) = prefs.getBoolean(key, default)

    private fun setBool(key: String, value: Boolean) {
        prefs.edit { putBoolean(key, value) }
        _changes.value++
    }

    private fun setString(key: String, value: String) {
        prefs.edit { putString(key, value) }
        _changes.value++
    }

    private fun stringSet(key: String): Set<String> = prefs.getStringSet(key, emptySet()).orEmpty().toSet()

    private fun setStringSet(key: String, value: Set<String>) {
        prefs.edit { putStringSet(key, value) }
        _changes.value++
    }

    var toolbarAtBottom: Boolean
        get() = bool("toolbar_bottom", true)
        set(v) = setBool("toolbar_bottom", v)

    var showOnScrollUp: Boolean
        get() = bool("show_on_scroll_up", false)
        set(v) = setBool("show_on_scroll_up", v)

    var fullScreenLandscape: Boolean
        get() = bool("full_screen_landscape", true)
        set(v) = setBool("full_screen_landscape", v)

    var fullScreenPortrait: Boolean
        get() = bool("full_screen_portrait", false)
        set(v) = setBool("full_screen_portrait", v)

    var tapToShow: Boolean
        get() = bool("tap_to_show", true)
        set(v) = setBool("tap_to_show", v)

    /** Hosts where a tap on the page does not toggle the toolbar. */
    var tapDisabledHosts: Set<String>
        get() = stringSet("tap_disabled_hosts")
        set(v) = setStringSet("tap_disabled_hosts", v)

    /** Hosts that always get the desktop site. */
    var desktopHosts: Set<String>
        get() = stringSet("desktop_hosts")
        set(v) = setStringSet("desktop_hosts", v)

    var searchUrl: String
        get() = prefs.getString("search_url", null) ?: DEFAULT_SEARCH_URL
        set(v) {
            require(v.contains("%s")) { "The search address must contain %s" }
            setString("search_url", v)
        }

    var siteSearch: List<SiteSearch>
        get() {
            val raw = prefs.getString("site_search", null) ?: return DEFAULT_SITE_SEARCH
            return raw.lines().mapNotNull { line ->
                val parts = line.split(' ', limit = 2)
                if (parts.size == 2 && parts[1].contains("%s")) SiteSearch(parts[0], parts[1]) else null
            }
        }
        set(v) = setString("site_search", v.joinToString("\n") { "${it.keyword} ${it.url}" })

    var theme: Theme
        get() = runCatching { Theme.valueOf(prefs.getString("theme", null) ?: "SYSTEM") }.getOrDefault(Theme.SYSTEM)
        set(v) = setString("theme", v.name)

    /** Pinch zoom works even on pages that set user-scalable=no. */
    var forceZoom: Boolean
        get() = bool("force_zoom", false)
        set(v) = setBool("force_zoom", v)

    /** Page text size in percent of the system font size; one of [ZOOM_STEPS]. */
    var zoomPercent: Int
        get() = prefs.getInt("zoom_percent", 100).takeIf { it in ZOOM_STEPS } ?: 100
        set(v) {
            prefs.edit { putInt("zoom_percent", v) }
            _changes.value++
        }

    var restoreSession: Boolean
        get() = bool("restore_session", true)
        set(v) = setBool("restore_session", v)

    /** Set once uBlock Origin was offered, so removing it sticks. */
    var contentBlockerOffered: Boolean
        get() = bool("content_blocker_offered", false)
        set(v) = setBool("content_blocker_offered", v)

    var stripTrackingOnCopy: Boolean
        get() = bool("strip_tracking_on_copy", true)
        set(v) = setBool("strip_tracking_on_copy", v)

    var amoCollectionUser: String
        get() = prefs.getString("amo_collection_user", "").orEmpty()
        set(v) = setString("amo_collection_user", v.trim())

    var amoCollectionName: String
        get() = prefs.getString("amo_collection_name", "").orEmpty()
        set(v) = setString("amo_collection_name", v.trim())

    /** Extension ids whose toolbar button sits in the toolbar; at most [MAX_PINNED_ACTIONS]. */
    var pinnedActions: List<String>
        get() = prefs.getString("pinned_actions", "").orEmpty().split(',').filter { it.isNotBlank() }
        set(v) = setString("pinned_actions", v.take(MAX_PINNED_ACTIONS).joinToString(","))

    var remoteDebugging: Boolean
        get() = bool("remote_debugging", false)
        set(v) = setBool("remote_debugging", v)


    companion object {
        const val DEFAULT_SEARCH_URL = "https://www.google.com/search?q=%s"
        const val MAX_PINNED_ACTIONS = 2
        val ZOOM_STEPS = listOf(50, 67, 75, 80, 90, 100, 110, 125, 150, 175, 200, 250, 300)
        val DEFAULT_SITE_SEARCH = listOf(
            SiteSearch("w", "https://en.wikipedia.org/w/index.php?search=%s"),
            SiteSearch("yt", "https://www.youtube.com/results?search_query=%s"),
            SiteSearch("gh", "https://github.com/search?q=%s"),
        )
    }
}
