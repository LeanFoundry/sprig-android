package app.sprig.browser.addons

import android.content.Context
import app.sprig.browser.Components
import java.util.concurrent.TimeUnit
import mozilla.components.feature.addons.AddonManager
import mozilla.components.feature.addons.amo.AMOAddonsProvider
import mozilla.components.feature.addons.update.DefaultAddonUpdater
import mozilla.components.support.base.worker.Frequency

/** Add-on catalog, installs and updates. */
class AddonComponents(private val context: Context, private val components: Components) {
    /** Mozilla's recommended Android collection, or the user's own AMO collection when set in Settings. */
    val provider: AMOAddonsProvider by lazy {
        val s = components.settings
        if (s.amoCollectionUser.isNotEmpty() && s.amoCollectionName.isNotEmpty()) {
            AMOAddonsProvider(context, components.client, collectionUser = s.amoCollectionUser,
                collectionName = s.amoCollectionName, maxCacheAgeInMinutes = DAY_MINUTES)
        } else {
            AMOAddonsProvider(context, components.client, maxCacheAgeInMinutes = DAY_MINUTES)
        }
    }

    val updater by lazy { DefaultAddonUpdater(context, Frequency(1, TimeUnit.DAYS), store = components.store) }

    val manager by lazy { AddonManager(components.store, components.engine, provider, updater) }

    companion object {
        private const val DAY_MINUTES = 24 * 60L
    }
}
