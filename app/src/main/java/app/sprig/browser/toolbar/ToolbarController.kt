package app.sprig.browser.toolbar

import android.animation.ValueAnimator
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import mozilla.components.concept.engine.EngineView

/**
 * Moves the toolbar with page scrolls. The toolbar overlaps the page instead of resizing it: Gecko's dynamic toolbar
 * keeps the layout still, and the vertical clipping tells Gecko how much of the page the bar covers, so fixed page
 * elements stay visible. Rules: local/android-browser-plan.html, "Toolbar states".
 *
 * [offset] is how far the bar is pushed off screen: 0 = fully shown, [height] = fully hidden.
 */
class ToolbarController(
    private val bar: View,
    private val engineView: EngineView,
    private val scope: CoroutineScope,
    private val showOnScrollUp: () -> Boolean,
) {
    var height = 0
        private set
    var atBottom = true
        set(value) {
            field = value
            apply()
        }

    /** False while a page element (video) is full screen: no bar, no dynamic toolbar. */
    var enabled = true
        private set

    /**
     * The keyboard is up for a page field. Gecko places the field just above the keyboard without knowing about a bar
     * lifted onto it, so the bar stays hidden unless something pins it (address editing, find in page, popups).
     */
    private var keyboardShown = false

    /** In landscape immersive mode the bar starts hidden and appears on a tap, an edge swipe or the page top. */
    var immersive = false

    private var offset = 0f
    private var lastScrollY: Float? = null
    private val pins = mutableSetOf<String>()
    private var animator: ValueAnimator? = null
    private var snapJob: Job? = null
    private var autoHideJob: Job? = null

    /** Scrolls before this uptime don't hide the bar: the edge swipe that showed it also scrolls the page. */
    private var holdUntil = 0L

    val isShown get() = enabled && offset < height / 2f
    val isFullyHidden get() = !enabled || offset >= height
    val isPinned get() = pins.isNotEmpty()

    /** Called after every change, with the visible height of the bar in pixels. */
    var onVisibleHeightChanged: (Int) -> Unit = {}

    fun setBarHeight(h: Int) {
        if (h == height || h <= 0) return
        val wasHidden = height > 0 && offset >= height
        height = h
        offset = if (wasHidden) h.toFloat() else offset.coerceIn(0f, h.toFloat())
        if (enabled) engineView.setDynamicToolbarMaxHeight(h)
        apply()
    }

    fun setEnabled(on: Boolean) {
        if (on == enabled) return
        enabled = on
        cancelAnimations()
        bar.visibility = if (on) View.VISIBLE else View.GONE
        engineView.setDynamicToolbarMaxHeight(if (on) height else 0)
        if (on) offset = if (immersive) height.toFloat() else 0f
        apply()
    }

    /** Called with the page's vertical scroll position in screen pixels. */
    fun onScrollPosition(y: Float) {
        val last = lastScrollY
        lastScrollY = y
        if (last == null || !enabled) return
        if (y <= 0.5f) {
            show(animate = true)
            return
        }
        if (pins.isNotEmpty() || keyboardShown || android.os.SystemClock.uptimeMillis() < holdUntil) return
        val delta = y - last
        val next = when {
            delta > 0 -> min(height.toFloat(), offset + delta)
            delta < 0 && showOnScrollUp() -> max(0f, offset + delta)
            else -> return
        }
        if (next == offset) return
        cancelAnimations()
        autoHideJob?.cancel()
        offset = next
        apply()
        scheduleSnap()
    }

    /** Forget the last scroll position, e.g. after switching tabs. */
    fun resetScrollTracking() {
        lastScrollY = null
    }

    val pageScrolled get() = (lastScrollY ?: 0f) > 0.5f

    fun show(animate: Boolean = true) {
        log("show immersive=$immersive pins=$pins keyboard=$keyboardShown")
        if (keyboardShown && pins.isEmpty()) return
        autoHideJob?.cancel()
        moveTo(0f, animate)
    }

    fun hide(animate: Boolean = true) {
        log("hide pins=$pins")
        if (pins.isNotEmpty()) return
        autoHideJob?.cancel()
        moveTo(height.toFloat(), animate)
    }

    /** A tap on the page: show and hide again after [AUTO_HIDE_MS], or hide if shown. */
    fun toggleByTap() {
        if (!enabled) return
        if (isShown && pins.isEmpty()) {
            hide()
        } else {
            show()
            scheduleAutoHide()
        }
    }

    /** Show for a moment, e.g. after a navigation in landscape or an edge swipe. */
    fun showBriefly() {
        show()
        scheduleAutoHide()
    }

    /** Shown by a swipe up from the bottom edge: the scroll that same swipe causes must not hide it again. */
    fun showFromEdgeSwipe() {
        holdUntil = Long.MAX_VALUE
        showBriefly()
    }

    /** The edge swipe ended; its fling may still scroll for a moment. */
    fun edgeSwipeEnded() {
        if (holdUntil == Long.MAX_VALUE) holdUntil = android.os.SystemClock.uptimeMillis() + EDGE_HOLD_MS
    }

    /** The user touched the bar: keep it. */
    fun onBarTouched() {
        log("barTouched")
        autoHideJob?.cancel()
    }

    fun setKeyboardShown(shown: Boolean) {
        if (shown == keyboardShown) return
        keyboardShown = shown
        log("keyboard shown=$shown pins=$pins")
        if (pins.isNotEmpty()) return
        if (shown) {
            autoHideJob?.cancel()
            moveTo(height.toFloat(), animate = false)
        } else if (!immersive && !pageScrolled) {
            show()
        }
    }

    /** Keep the bar shown while the user works in it (address editing, menu, find in page, popups). */
    fun pin(reason: String) {
        pins.add(reason)
        show()
    }

    fun unpin(reason: String) {
        if (!pins.remove(reason) || pins.isNotEmpty()) return
        if (keyboardShown) hide(animate = false) else if (pageScrolled || immersive) scheduleAutoHide()
    }

    private fun scheduleAutoHide() {
        autoHideJob?.cancel()
        autoHideJob = scope.launch {
            delay(AUTO_HIDE_MS)
            log("autoHide pins=$pins scrolled=$pageScrolled immersive=$immersive")
            if (pins.isEmpty() && (pageScrolled || immersive)) hide()
        }
    }

    private fun scheduleSnap() {
        snapJob?.cancel()
        snapJob = scope.launch {
            delay(SNAP_DELAY_MS)
            if (offset > 0f && offset < height) moveTo(if (offset > height / 2f) height.toFloat() else 0f, true)
        }
    }

    private fun moveTo(target: Float, animate: Boolean) {
        cancelAnimations()
        if (!animate || height == 0 || target == offset) {
            offset = target
            apply()
            return
        }
        animator = ValueAnimator.ofFloat(offset, target).apply {
            duration = ANIMATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                offset = it.animatedValue as Float
                apply()
            }
            start()
        }
    }

    private fun cancelAnimations() {
        animator?.cancel()
        animator = null
        snapJob?.cancel()
    }

    private fun apply() {
        if (!enabled) {
            bar.translationY = 0f
            engineView.asView().translationY = 0f
            engineView.setVerticalClipping(0)
            onVisibleHeightChanged(0)
            return
        }
        val o = offset.coerceIn(0f, height.toFloat())
        if (atBottom) {
            bar.translationY = o
            engineView.asView().translationY = 0f
        } else {
            bar.translationY = -o
            // The page sits right under a top bar; its bottom part is then off screen, which the clipping reports.
            engineView.asView().translationY = height - o
        }
        // Clipping is relative to the dynamic toolbar max height: 0 when shown, -height when hidden.
        val clipping = if (abs(height - o) <= 2f) -height else -o.toInt()
        engineView.setVerticalClipping(clipping)
        onVisibleHeightChanged((height - o).toInt())
    }

    companion object {
        const val AUTO_HIDE_MS = 4000L
        const val SNAP_DELAY_MS = 300L
        const val ANIMATION_MS = 180L
        const val EDGE_HOLD_MS = 1000L
    }

    private fun log(msg: String) {
        if (app.sprig.browser.BuildConfig.DEBUG) android.util.Log.d("SprigToolbar", msg)
    }
}
