package app.sprig.browser

import android.app.Application
import android.content.Context
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import mozilla.components.browser.state.action.DownloadAction
import mozilla.components.browser.state.action.SystemAction
import mozilla.components.feature.addons.update.GlobalAddonDependencyProvider
import mozilla.components.support.AppServicesInitializer
import mozilla.components.support.base.log.Log
import mozilla.components.support.base.log.logger.Logger
import mozilla.components.support.base.log.sink.AndroidLogSink
import mozilla.components.support.ktx.android.content.isMainProcess
import mozilla.components.support.ktx.android.content.runOnlyInMainProcess
import mozilla.components.support.rusthttp.RustHttpConfig
import mozilla.components.support.webextensions.WebExtensionSupport
import app.sprig.browser.toolbar.TapExtension

class SprigApplication : Application() {
    private val appScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main + CoroutineExceptionHandler { _, t ->
            Logger.error("Unhandled error in app scope: ${t.message}", t)
        },
    )

    val components by lazy { Components(this, appScope) }

    override fun onCreate() {
        super.onCreate()
        // Crash reporting is off: no reporter is passed to app-services.
        AppServicesInitializer.init(AppServicesInitializer.Config(crashReporting = null))
        RustHttpConfig.setClient(lazy { components.client })
        if (BuildConfig.DEBUG) Log.addSink(AndroidLogSink())

        // GeckoView child processes run this class too; they must never create a runtime.
        if (!isMainProcess()) return

        // Before restoring tabs, which may load shared files from it.
        LocalPages.init(this)

        components.engine.warmUp()
        restoreTabs()
        // AC leaves loading the saved download list to the app.
        components.store.dispatch(DownloadAction.RestoreDownloadsStateAction)

        GlobalAddonDependencyProvider.initialize(components.addons.manager, components.addons.updater)
        WebExtensionSupport.initialize(
            runtime = components.engine,
            store = components.store,
            onNewTabOverride = { _, engineSession, url, selected, isPrivate ->
                // A child of the current tab, so Back closes it and returns there (uBlock's dashboard, options pages).
                components.tabsUseCases.addTab(url = url, selectTab = selected, engineSession = engineSession,
                    parentId = components.store.state.selectedTabId, private = isPrivate)
            },
            onCloseTabOverride = { _, id -> components.tabsUseCases.removeTab(id) },
            onSelectTabOverride = { _, id -> components.tabsUseCases.selectTab(id) },
            onExtensionsLoaded = { extensions -> components.addons.updater.registerForFutureUpdates(extensions) },
            onUpdatePermissionRequest = components.addons.updater::onUpdatePermissionRequest,
        )
        TapExtension.install(components)

        appScope.launch(Dispatchers.IO) { components.fileUploadsDirCleaner.cleanUploadsDirectory() }
    }

    private fun restoreTabs() = appScope.launch {
        if (components.settings.restoreSession) {
            components.tabsUseCases.restore(components.sessionStorage)
        }
        components.sessionStorage.autoSave(components.store)
            .periodicallyInForeground(interval = 30, unit = TimeUnit.SECONDS)
            .whenGoingToBackground()
            .whenSessionsChange()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        runOnlyInMainProcess {
            components.store.dispatch(SystemAction.LowMemoryAction(level))
            components.icons.onTrimMemory(level)
        }
    }
}

val Context.components: Components
    get() = (applicationContext as SprigApplication).components
