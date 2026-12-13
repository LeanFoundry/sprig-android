package app.sprig.browser.addons

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.lifecycle.lifecycleScope
import app.sprig.browser.BrowserActivity
import app.sprig.browser.Components
import app.sprig.browser.ui.UiState
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import mozilla.components.browser.state.action.WebExtensionAction
import mozilla.components.browser.state.state.WebExtensionState
import mozilla.components.concept.engine.EngineView
import mozilla.components.lib.state.ext.flow
import mozilla.components.support.webextensions.WebExtensionPopupObserver

/** Shows extension popups (browser action / page action) in a bottom sheet over the page. */
class ExtensionPopups(
    private val activity: BrowserActivity,
    private val components: Components,
    private val ui: UiState,
) {
    private var dialog: BottomSheetDialog? = null
    private var engineView: EngineView? = null
    private var extensionId: String? = null
    private var watch: Job? = null

    val observer = WebExtensionPopupObserver(components.store, ::open)

    val isOpen get() = dialog?.isShowing == true

    private fun open(ext: WebExtensionState) {
        val session = ext.popupSession ?: return
        if (extensionId == ext.id && isOpen) return
        close()
        extensionId = ext.id
        val view = components.engine.createView(activity)
        engineView = view
        val height = (activity.resources.displayMetrics.heightPixels * 0.6f).toInt()
        val container = FrameLayout(activity).apply {
            addView(view.asView(), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height))
        }
        view.render(session)
        activity.toolbar.pin("popup")
        dialog = BottomSheetDialog(activity).apply {
            setContentView(container)
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
            behavior.skipCollapsed = true
            // A popup scrolls its own content; dragging the sheet would steal those gestures.
            behavior.isDraggable = false
            setOnDismissListener { onDismissed(ext.id) }
            show()
        }
        // The popup closes itself (window.close) or opens a page in a tab (uBlock's dashboard): drop the sheet too.
        watch = activity.lifecycleScope.launch {
            components.store.flow()
                .map { Triple(it.selectedTabId, it.tabs.size, it.extensions[ext.id]?.popupSession) }
                .distinctUntilChanged()
                .drop(1)
                .collect { close() }
        }
    }

    private fun onDismissed(id: String) {
        watch?.cancel()
        watch = null
        engineView?.release()
        engineView = null
        dialog = null
        extensionId = null
        activity.toolbar.unpin("popup")
        components.store.dispatch(WebExtensionAction.UpdatePopupSessionAction(id, popupSession = null))
    }

    fun close() {
        dialog?.dismiss()
    }
}
