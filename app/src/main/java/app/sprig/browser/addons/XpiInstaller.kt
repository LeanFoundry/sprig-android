package app.sprig.browser.addons

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.sprig.browser.BrowserActivity
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mozilla.components.browser.state.selector.selectedTab
import mozilla.components.concept.engine.webextension.InstallationMethod
import mozilla.components.lib.state.ext.flow

/**
 * Installs add-ons from .xpi links (for example the download link on a desktop AMO page) and from files.
 * Signature checks stay on: GeckoView refuses unsigned add-ons.
 */
object XpiInstaller {
    private const val XPI_TYPE = "application/x-xpinstall"
    private var picker: ActivityResultLauncher<Array<String>>? = null

    fun attach(activity: BrowserActivity, addons: AddonComponents) {
        picker = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) activity.lifecycleScope.launch { installFromUri(activity, addons, uri) }
        }
        val store = activity.components.store
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                store.flow()
                    .mapNotNull { s -> s.selectedTab?.let { tab -> tab.content.download?.let { tab.id to it } } }
                    .distinctUntilChanged()
                    .collect { (tabId, download) ->
                        val isXpi = download.contentType == XPI_TYPE ||
                            download.fileName?.endsWith(".xpi", ignoreCase = true) == true ||
                            Uri.parse(download.url).path?.endsWith(".xpi", ignoreCase = true) == true
                        if (isXpi) {
                            activity.components.downloadsUseCases.consumeDownload(tabId, download.id)
                            install(activity, addons, download.url, InstallationMethod.MANAGER)
                        }
                    }
            }
        }
    }

    fun pickFile() {
        picker?.launch(arrayOf(XPI_TYPE, "application/zip", "application/octet-stream"))
    }

    fun install(activity: BrowserActivity, addons: AddonComponents, url: String, method: InstallationMethod) {
        activity.ui.message = "Installing add-on…"
        addons.manager.installAddon(
            url = url,
            installationMethod = method,
            onSuccess = { },
            onError = { e ->
                activity.runOnUiThread { activity.ui.message = "Add-on not installed: ${e.message ?: e.javaClass.simpleName}" }
            },
        )
    }

    /** GeckoView reads file: URLs only, so a picked document is copied into the cache first. */
    private suspend fun installFromUri(activity: BrowserActivity, addons: AddonComponents, uri: Uri) {
        val file = withContext(Dispatchers.IO) {
            val resolver = activity.contentResolver
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: "addon.xpi"
            val dir = File(activity.cacheDir, "xpi").apply { mkdirs() }
            val target = File(dir, name.replace(Regex("[^A-Za-z0-9._-]"), "_"))
            resolver.openInputStream(uri)?.use { input -> target.outputStream().use { input.copyTo(it) } }
            target.takeIf { it.length() > 0 }
        }
        if (file == null) {
            activity.ui.message = "Couldn't read that file"
            return
        }
        install(activity, addons, Uri.fromFile(file).toString(), InstallationMethod.FROM_FILE)
    }
}
