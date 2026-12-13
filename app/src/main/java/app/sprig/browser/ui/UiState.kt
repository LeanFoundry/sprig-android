package app.sprig.browser.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Full-screen or sheet UI drawn over the page. Only one at a time. */
sealed interface Overlay {
    data object None : Overlay
    data class EditAddress(val text: String) : Overlay
    data object Tabs : Overlay
    data object Menu : Overlay
    data object Settings : Overlay
    data object Addons : Overlay
    data class AddonDetail(val addonId: String) : Overlay
    data object History : Overlay
    data object Bookmarks : Overlay
    data object Downloads : Overlay
}

/** UI state shared by the toolbar, the overlays and the activity. */
class UiState {
    var overlay by mutableStateOf<Overlay>(Overlay.None)
    var findInPage by mutableStateOf(false)

    /** A short message shown above the toolbar. */
    var message by mutableStateOf<String?>(null)

    /** Shows the one-time uBlock Origin offer. */
    var offerContentBlocker by mutableStateOf(false)

    /** A newer release to offer. */
}
