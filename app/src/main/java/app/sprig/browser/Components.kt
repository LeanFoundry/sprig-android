package app.sprig.browser

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import mozilla.components.browser.engine.gecko.GeckoEngine
import mozilla.components.browser.engine.gecko.fetch.GeckoViewFetchClient
import mozilla.components.browser.engine.gecko.permission.GeckoSitePermissionsStorage
import mozilla.components.browser.icons.BrowserIcons
import mozilla.components.browser.session.storage.SessionStorage
import mozilla.components.browser.state.engine.EngineMiddleware
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.browser.storage.sync.PlacesBookmarksStorage
import mozilla.components.browser.storage.sync.PlacesHistoryStorage
import mozilla.components.browser.thumbnails.ThumbnailsMiddleware
import mozilla.components.browser.thumbnails.storage.ThumbnailStorage
import mozilla.components.concept.engine.DefaultSettings
import mozilla.components.concept.engine.Engine
import mozilla.components.concept.engine.EngineSession.TrackingProtectionPolicy
import mozilla.components.concept.engine.mediaquery.PreferredColorScheme
import mozilla.components.feature.app.links.AppLinksUseCases
import mozilla.components.feature.contextmenu.ContextMenuUseCases
import mozilla.components.feature.downloads.DownloadMiddleware
import mozilla.components.feature.downloads.DownloadsUseCases
import mozilla.components.feature.prompts.file.FileUploadsDirCleaner
import mozilla.components.feature.session.HistoryDelegate
import mozilla.components.feature.session.SessionUseCases
import mozilla.components.feature.sitepermissions.OnDiskSitePermissionsStorage
import mozilla.components.feature.tabs.TabsUseCases
import mozilla.components.feature.webcompat.WebCompatFeature
import mozilla.components.support.utils.DefaultDownloadFileUtils
import app.sprig.browser.addons.AddonComponents
import app.sprig.browser.downloads.DownloadService
import android.os.Environment
import org.mozilla.geckoview.GeckoRuntime
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableSharedFlow
import mozilla.components.feature.downloads.DefaultFileSizeFormatter
import mozilla.components.feature.downloads.DownloadEstimator
import mozilla.components.feature.downloads.FileSizeFormatter
import mozilla.components.support.base.android.NotificationsDelegate
import mozilla.components.support.utils.DefaultDateTimeProvider
import org.mozilla.geckoview.GeckoRuntimeSettings

/** Long-lived objects shared by every screen. Created once by [SprigApplication]. */
class Components(private val context: Context, val appScope: CoroutineScope) {
    val settings by lazy { Settings(context) }

    val runtime: GeckoRuntime by lazy {
        val builder = GeckoRuntimeSettings.Builder()
            .aboutConfigEnabled(true)
            // Lets addons.mozilla.org install extensions through its own "Add to Firefox" button.
            .extensionsWebAPIEnabled(true)
            .remoteDebuggingEnabled(settings.remoteDebugging)
            .consoleOutput(BuildConfig.DEBUG)
        GeckoRuntime.create(context, builder.build())
    }

    val engine: Engine by lazy {
        val defaults = DefaultSettings(
            trackingProtectionPolicy = TrackingProtectionPolicy.recommended(),
            historyTrackingDelegate = HistoryDelegate(lazyHistory),
            requestInterceptor = AppRequestInterceptor(context),
            preferredColorScheme = colorScheme(settings.theme),
            remoteDebuggingEnabled = settings.remoteDebugging,
            forceUserScalableContent = settings.forceZoom,
            supportMultipleWindows = true,
            getDesktopMode = { false },
        )
        GeckoEngine(context, defaults, runtime).also {
            WebCompatFeature.install(it)
            applyZoom(it)
        }
    }

    /**
     * Applies the menu's zoom level to page text in every tab. GeckoView has no page zoom, so this scales text on top
     * of the system font size; at 100% Gecko follows the system font size by itself.
     */
    fun applyZoom(target: Engine = engine) {
        val percent = settings.zoomPercent
        if (percent == 100) {
            target.settings.automaticFontSizeAdjustment = true
        } else {
            // Gecko rejects a manual factor while automatic adjustment is on, so switch it off first.
            target.settings.automaticFontSizeAdjustment = false
            target.settings.fontSizeFactor = context.resources.configuration.fontScale * percent / 100f
        }
    }

    val client by lazy { GeckoViewFetchClient(context, runtime) }

    fun downloadDir(): String = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).path

    val downloadFileUtils by lazy {
        DefaultDownloadFileUtils(context = context, downloadLocation = ::downloadDir)
    }

    val store: BrowserStore by lazy {
        BrowserStore(
            middleware = listOf(
                DownloadMiddleware(
                    applicationContext = context,
                    downloadServiceClass = DownloadService::class.java,
                    deleteFileFromStorage = { false },
                    downloadFileUtils = downloadFileUtils,
                ),
                ThumbnailsMiddleware(thumbnailStorage),
            ) + EngineMiddleware.create(engine),
        ).also { icons.install(engine, it) }
    }

    val sessionStorage by lazy { SessionStorage(context, engine, applicationScope = appScope) }
    val thumbnailStorage by lazy { ThumbnailStorage(context) }
    val icons by lazy { BrowserIcons(context, client) }

    val lazyHistory = lazy { PlacesHistoryStorage(context) }
    val history by lazy { lazyHistory.value }
    val bookmarks by lazy { PlacesBookmarksStorage(context) }

    val sitePermissionsStorage by lazy {
        GeckoSitePermissionsStorage(runtime, OnDiskSitePermissionsStorage(context, coroutineScope = appScope))
    }

    val fileUploadsDirCleaner by lazy { FileUploadsDirCleaner(scope = appScope) { context.cacheDir } }

    val notificationsDelegate by lazy { NotificationsDelegate(NotificationManagerCompat.from(context)) }
    val fileSizeFormatter: FileSizeFormatter by lazy { DefaultFileSizeFormatter(context) }
    val downloadEstimator by lazy { DownloadEstimator(dateTimeProvider = DefaultDateTimeProvider()) }

    /** Ticks when a page fails to load, so the toolbar can show the address. */
    val loadErrors = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    val sessionUseCases by lazy { SessionUseCases(store) }
    val tabsUseCases by lazy { TabsUseCases(store) }
    val downloadsUseCases by lazy { DownloadsUseCases(store, downloadFileUtils) }
    val contextMenuUseCases by lazy { ContextMenuUseCases(store) }
    val appLinksUseCases by lazy { AppLinksUseCases(context, launchInApp = { false }) }

    val addons by lazy { AddonComponents(context, this) }

    companion object {
        fun colorScheme(theme: Theme) = when (theme) {
            Theme.SYSTEM -> PreferredColorScheme.System
            Theme.LIGHT -> PreferredColorScheme.Light
            Theme.DARK -> PreferredColorScheme.Dark
        }
    }
}
