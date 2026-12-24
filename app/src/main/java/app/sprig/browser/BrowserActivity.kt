package app.sprig.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.content.IntentCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.sprig.browser.addons.AddonsUi
import app.sprig.browser.addons.ExtensionPopups
import app.sprig.browser.addons.XpiInstaller
import app.sprig.browser.downloads.DownloadService
import app.sprig.browser.toolbar.TapExtension
import app.sprig.browser.toolbar.ToolbarController
import app.sprig.browser.ui.BrowserOverlays
import app.sprig.browser.ui.BrowserToolbarHost
import app.sprig.browser.ui.Overlay
import app.sprig.browser.ui.SprigTheme
import app.sprig.browser.ui.UiState
import app.sprig.browser.ui.isDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mozilla.components.browser.state.selector.selectedTab
import mozilla.components.browser.thumbnails.BrowserThumbnails
import mozilla.components.concept.engine.EngineView
import mozilla.components.feature.app.links.AppLinksFeature
import mozilla.components.feature.contextmenu.ContextMenuCandidate
import mozilla.components.feature.contextmenu.ContextMenuFeature
import mozilla.components.browser.state.state.content.DownloadState
import mozilla.components.feature.downloads.DownloadsFeature
import mozilla.components.feature.downloads.manager.FetchDownloadManager
import mozilla.components.feature.prompts.PromptFeature
import mozilla.components.feature.session.FullScreenFeature
import mozilla.components.feature.session.SessionFeature
import mozilla.components.feature.sitepermissions.SitePermissionsFeature
import mozilla.components.feature.tabs.WindowFeature
import mozilla.components.lib.state.ext.flow
import mozilla.components.support.base.feature.LifecycleAwareFeature
import mozilla.components.support.base.feature.PermissionsFeature

class BrowserActivity : AppCompatActivity() {
    val components by lazy { applicationContext.components }
    private val store get() = components.store
    private val settings get() = components.settings

    val ui = UiState()
    lateinit var engineView: EngineView
        private set
    private lateinit var root: FrameLayout
    private lateinit var barView: ComposeView
    private lateinit var overlayView: ComposeView

    /** Covers the status bar area above a top toolbar, so the bar slides under it instead of over the clock. */
    private lateinit var statusScrim: View
    lateinit var toolbar: ToolbarController
        private set

    private lateinit var promptFeature: PromptFeature
    private lateinit var sessionFeature: SessionFeature
    private lateinit var fullScreenFeature: FullScreenFeature
    lateinit var thumbnails: BrowserThumbnails
        private set
    lateinit var popups: ExtensionPopups
        private set
    lateinit var actions: BrowserActions
        private set

    private var elementFullScreen = false
    private var systemFullScreen = false
    private var gestureInset = 0
    private var navInset = 0
    private var swipeStartY = -1f

    private var permissionTarget: PermissionsFeature? = null
    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            val names = results.keys.toTypedArray()
            val grants = results.values.map {
                if (it) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
            }.toIntArray()
            permissionTarget?.onPermissionsResult(names, grants)
            permissionTarget = null
        }

    private fun requestPermissions(target: PermissionsFeature, permissions: Array<String>) {
        permissionTarget = target
        permissionLauncher.launch(permissions)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // Lets the download service ask for POST_NOTIFICATIONS; it must register before onStart.
        components.notificationsDelegate.bindToActivity(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        buildViews()
        actions = BrowserActions(this, components, ui)
        setupFeatures()
        observeStore()
        observeUi()
        applyScreenMode()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = onBack()
        })
        if (savedInstanceState == null) handleIntent(intent)
        components.addons.let { XpiInstaller.attach(this, it) }
        AddonsUi.maybeOfferContentBlocker(this)
    }

    private fun buildViews() {
        root = FrameLayout(this)
        engineView = components.engine.createView(this)
        root.addView(engineView.asView(), FrameLayout.LayoutParams(MATCH, MATCH))

        barView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        }
        root.addView(barView, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
        statusScrim = View(this)
        root.addView(statusScrim, FrameLayout.LayoutParams(MATCH, 0, Gravity.TOP))

        overlayView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            visibility = View.GONE
        }
        root.addView(overlayView, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(root)

        toolbar = ToolbarController(barView, engineView, lifecycleScope) { settings.showOnScrollUp }
        toolbar.atBottom = settings.toolbarAtBottom
        barView.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> toolbar.setBarHeight(v.height) }
        lifecycle.addObserver(mozilla.components.concept.engine.LifecycleObserver(engineView))

        barView.setContent {
            val change by settings.changes.collectAsState()
            SprigTheme(settings.theme.also { change }) {
                BrowserToolbarHost(this, components, ui)
            }
        }
        overlayView.setContent {
            val change by settings.changes.collectAsState()
            SprigTheme(settings.theme.also { change }) {
                BrowserOverlays(this, components, ui)
            }
        }

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            // The system keeps swipes in its gesture area even in full screen, so the bottom swipe zone sits above it.
            gestureInset = insets.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures()).bottom
            // Transient bars overlay the page in full screen, so they must not move it.
            val status = if (systemFullScreen) 0 else insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            navInset = if (systemFullScreen) 0 else insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            // Edge to edge turns off adjustResize: the page must end at the keyboard, or Gecko lays it out behind it
            // and a field fixed to the page bottom (a chat input) stays covered.
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            engineView.asView().updateLayoutParams<FrameLayout.LayoutParams> {
                topMargin = maxOf(status, if (systemFullScreen && !elementFullScreen) cutout.top else 0)
                bottomMargin = ime
                leftMargin = if (elementFullScreen) 0 else cutout.left
                rightMargin = if (elementFullScreen) 0 else cutout.right
            }
            barView.updateLayoutParams<FrameLayout.LayoutParams> {
                gravity = if (toolbar.atBottom) Gravity.BOTTOM else Gravity.TOP
                topMargin = if (toolbar.atBottom) 0 else status
                // Lift a bottom bar (find in page) above the keyboard too. The bar pads itself for the navigation
                // bar, which the keyboard covers.
                bottomMargin = if (toolbar.atBottom) maxOf(0, ime - navInset) else 0
            }
            statusScrim.updateLayoutParams<FrameLayout.LayoutParams> { height = status }
            toolbar.setKeyboardShown(insets.isVisible(WindowInsetsCompat.Type.ime()))
            insets
        }
        applyBarColors()
    }

    /** Status bar area takes the toolbar colour; icons follow the theme. */
    fun applyBarColors() {
        val dark = isDark(settings.theme, resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES)
        // In full screen the only visible background is beside a display cutout: keep it black.
        val background = when {
            systemFullScreen -> android.graphics.Color.BLACK
            dark -> 0xFF1F2226.toInt()
            else -> 0xFFF4F5F7.toInt()
        }
        root.setBackgroundColor(background)
        statusScrim.setBackgroundColor(background)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }

    fun setToolbarAtBottom(bottom: Boolean) {
        settings.toolbarAtBottom = bottom
        toolbar.atBottom = bottom
        ViewCompat.requestApplyInsets(root)
    }

    private fun setupFeatures() {
        val fm = supportFragmentManager
        sessionFeature = SessionFeature(store, components.sessionUseCases.goBack,
            components.sessionUseCases.goForward, engineView)
        bind(sessionFeature)

        fullScreenFeature = FullScreenFeature(store, components.sessionUseCases, fullScreenChanged = { on ->
            elementFullScreen = on
            applyScreenMode()
        })
        bind(fullScreenFeature)

        promptFeature = PromptFeature(
            activity = this,
            store = store,
            fragmentManager = fm,
            tabsUseCases = components.tabsUseCases,
            fileUploadsDirCleaner = components.fileUploadsDirCleaner,
            onNeedToRequestPermissions = { requestPermissions(promptFeature, it) },
            isSuggestEmailMaskEnabled = { false },
            isEmailMaskFeatureEnabled = { false },
        )
        bind(promptFeature)

        lateinit var sitePermissions: SitePermissionsFeature
        sitePermissions = SitePermissionsFeature(
            context = this,
            storage = components.sitePermissionsStorage,
            fragmentManager = fm,
            onNeedToRequestPermissions = { requestPermissions(sitePermissions, it) },
            onShouldShowRequestPermissionRationale = { shouldShowRequestPermissionRationale(it) },
            store = store,
            coroutineScope = lifecycleScope,
        )
        bind(sitePermissions)

        lateinit var downloads: DownloadsFeature
        downloads = DownloadsFeature(
            applicationContext,
            store = store,
            useCases = components.downloadsUseCases,
            downloadFileUtils = components.downloadFileUtils,
            downloadManager = FetchDownloadManager(applicationContext, store, DownloadService::class,
                notificationsDelegate = components.notificationsDelegate),
            fragmentManager = fm,
            onNeedToRequestPermissions = { requestPermissions(downloads, it) },
            // In-app confirmation: the notification is missing when that permission is denied.
            onDownloadStopped = { download, _, status ->
                if (status == DownloadState.Status.COMPLETED) {
                    Toast.makeText(this, "Downloaded ${download.fileName ?: "file"}", Toast.LENGTH_SHORT).show()
                } else if (status == DownloadState.Status.FAILED) {
                    Toast.makeText(this, "Download failed", Toast.LENGTH_SHORT).show()
                }
            },
        )
        bind(downloads)

        bind(ContextMenuFeature(
            fragmentManager = fm,
            store = store,
            candidates = ContextMenuCandidate.defaultCandidates(
                this, components.tabsUseCases, components.contextMenuUseCases, root,
                downloadsLocation = { components.downloadDir() },
            ),
            engineView = engineView,
            useCases = components.contextMenuUseCases,
        ))
        bind(AppLinksFeature(this, store, fm, launchInApp = { false }))
        bind(WindowFeature(store, components.tabsUseCases))

        thumbnails = BrowserThumbnails(this, engineView, store)
        bind(thumbnails)

        popups = ExtensionPopups(this, components, ui)
        bind(popups.observer)
    }

    private fun bind(feature: LifecycleAwareFeature) {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = feature.start()
            override fun onStop(owner: LifecycleOwner) = feature.stop()
        })
    }

    private fun observeStore() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { engineView.verticalScrollPosition.collect { toolbar.onScrollPosition(it) } }
                launch {
                    store.flow().map { it.selectedTabId }.distinctUntilChanged().collect {
                        toolbar.resetScrollTracking()
                        if (toolbar.immersive) toolbar.showBriefly() else toolbar.show()
                    }
                }
                launch {
                    // A navigation starts: the address must be visible while it changes.
                    store.flow().map { it.selectedTab?.content?.loading == true }.distinctUntilChanged().collect { loading ->
                        if (loading) {
                            if (toolbar.immersive || toolbar.pageScrolled) toolbar.showBriefly() else toolbar.show()
                        }
                    }
                }
                launch {
                    store.flow().map { s -> s.selectedTab?.let { it.id to AddressInput.host(it.content.url) } }
                        .distinctUntilChanged().collect { pair ->
                            if (pair != null) actions.applyDesktopModeFor(pair.first, pair.second)
                        }
                }
                launch {
                    store.flow().map { it.restoreComplete && it.tabs.isEmpty() }.distinctUntilChanged().collect { empty ->
                        if (empty) actions.newTab(private = false)
                    }
                }
                launch { components.loadErrors.collect { toolbar.show() } }
                launch {
                    TapExtension.taps.collect { url ->
                        val host = AddressInput.host(store.state.selectedTab?.content?.url ?: url)
                        if (settings.tapToShow && host !in settings.tapDisabledHosts && ui.overlay == Overlay.None) {
                            toolbar.toggleByTap()
                        }
                    }
                }
                launch {
                    TapExtension.sent.collect {
                        // Only the page's keyboard: the user may have moved on to the address field.
                        val page = engineView.asView()
                        if (page.hasFocus()) {
                            WindowCompat.getInsetsController(window, page).hide(WindowInsetsCompat.Type.ime())
                        }
                    }
                }
            }
        }
    }

    private fun observeUi() {
        lifecycleScope.launch {
            snapshotFlow { ui.overlay }.collect { overlay ->
                // The menu is a sheet over the page; everything else covers the page.
                overlayView.visibility = if (overlay == Overlay.None) View.GONE else View.VISIBLE
                if (overlay == Overlay.None) toolbar.unpin("overlay") else toolbar.pin("overlay")
            }
        }
        lifecycleScope.launch {
            snapshotFlow { ui.findInPage }.collect { on -> if (on) toolbar.pin("find") else toolbar.unpin("find") }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyScreenMode()
        applyBarColors()
        // The zoom level multiplies the system font size, which may have changed.
        components.applyZoom()
    }

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        applyScreenMode()
    }

    private val landscape get() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    /** The full screen setting for the current orientation, as the menu shows it; null in split screen. */
    val fullScreenSetting: Boolean?
        get() = when {
            isInMultiWindowMode -> null
            landscape -> settings.fullScreenLandscape
            else -> settings.fullScreenPortrait
        }

    fun setFullScreen(on: Boolean) {
        if (landscape) settings.fullScreenLandscape = on else settings.fullScreenPortrait = on
        applyScreenMode()
    }

    /** Landscape full screen (R4) and page element full screen. */
    fun applyScreenMode() {
        // In split screen or a floating window the system bars belong to the desktop, so the full screen settings
        // (and the immersive toolbar that comes with them) apply only when Sprig has the whole screen.
        val systemFull = elementFullScreen || !isInMultiWindowMode &&
            ((landscape && settings.fullScreenLandscape) || (!landscape && settings.fullScreenPortrait))
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        val changed = systemFull != systemFullScreen
        systemFullScreen = systemFull
        if (changed) {
            ViewCompat.requestApplyInsets(root)
            applyBarColors()
        }
        if (systemFull) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
        val wasImmersive = toolbar.immersive
        toolbar.immersive = systemFull && !elementFullScreen
        toolbar.setEnabled(!elementFullScreen)
        if (toolbar.immersive && !wasImmersive) toolbar.hide(animate = false)
        if (!toolbar.immersive && wasImmersive) toolbar.show(animate = false)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ui.overlay == Overlay.None) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val zone = EDGE_ZONE_DP * resources.displayMetrics.density
                    val bottom = root.height - maxOf(navInset, gestureInset)
                    swipeStartY = if (toolbar.isFullyHidden && toolbar.enabled && ev.y >= bottom - zone && ev.y <= bottom) {
                        ev.y
                    } else {
                        -1f
                    }
                    val barTop = barView.top + barView.translationY
                    if (ev.y >= barTop && ev.y <= barTop + barView.height) toolbar.onBarTouched()
                }
                MotionEvent.ACTION_MOVE -> {
                    if (swipeStartY >= 0 && swipeStartY - ev.y > EDGE_SWIPE_DP * resources.displayMetrics.density) {
                        swipeStartY = -1f
                        toolbar.showFromEdgeSwipe()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    swipeStartY = -1f
                    toolbar.edgeSwipeEnded()
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun onBack() {
        when {
            popups.isOpen -> popups.close()
            ui.overlay != Overlay.None -> ui.overlay = Overlay.None
            ui.findInPage -> actions.closeFind()
            fullScreenFeature.onBackPressed() -> Unit
            promptFeature.onBackPressed() -> Unit
            sessionFeature.onBackPressed() -> Unit
            else -> {
                val tab = store.state.selectedTab
                if (tab?.parentId != null) {
                    components.tabsUseCases.removeTab(tab.id, selectParentIfExists = true)
                } else {
                    moveTaskToBack(true)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return
                if (uri.scheme == "content" && intent.type != "application/pdf") {
                    openSharedFile(uri, intent.type)
                } else {
                    actions.openInNewTab(uri.toString())
                }
            }
            Intent.ACTION_SEND -> {
                // WhatsApp shares an HTML file as a stream instead of opening it with ACTION_VIEW.
                val stream = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                if (stream != null) {
                    openSharedFile(stream, intent.type)
                } else {
                    intent.getStringExtra(Intent.EXTRA_TEXT)?.let { actions.openInNewTab(actions.toUrl(it)) }
                }
            }
            Intent.ACTION_WEB_SEARCH, Intent.ACTION_SEARCH ->
                intent.getStringExtra("query")?.let { actions.openInNewTab(actions.toUrl(it)) }
        }
    }

    private fun openSharedFile(uri: Uri, type: String?) {
        lifecycleScope.launch {
            val url = withContext(Dispatchers.IO) {
                SharedFiles.read(applicationContext, uri, type)?.let { page ->
                    LocalPages.publish(page.text.toByteArray(Charsets.UTF_8), page.mimeType, page.name)
                }
            }
            actions.openInNewTab(url ?: uri.toString())
        }
    }

    @Deprecated("Forwarded to PromptFeature, which still uses request codes.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        promptFeature.onActivityResult(requestCode, data, resultCode)
    }

    fun copyToClipboard(text: String) {
        val clip = getSystemService(ClipboardManager::class.java)
        clip.setPrimaryClip(ClipData.newPlainText("address", text))
    }

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        const val EDGE_ZONE_DP = 24
        const val EDGE_SWIPE_DP = 16
    }

    override fun onDestroy() {
        components.notificationsDelegate.unBindActivity(this)
        super.onDestroy()
    }
}
