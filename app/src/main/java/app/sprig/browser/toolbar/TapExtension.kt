package app.sprig.browser.toolbar

import app.sprig.browser.Components
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import mozilla.components.concept.engine.EngineSession
import mozilla.components.concept.engine.webextension.MessageHandler
import mozilla.components.support.base.log.logger.Logger
import mozilla.components.support.webextensions.BuiltInWebExtensionController
import org.json.JSONObject

/**
 * Built-in extension that reports taps on non-interactive page content (assets/extensions/tapshow).
 * GeckoView reports no tap events to the app, so a content script finds them and messages us.
 * A second script reports messages sent from a text box.
 */
object TapExtension {
    const val ID = "tapshow@sprig.app"
    private const val URL = "resource://android/assets/extensions/tapshow/"
    private const val NATIVE_APP = "sprig"

    private val controller = BuiltInWebExtensionController(ID, URL, NATIVE_APP)
    private val _taps = MutableSharedFlow<String>(extraBufferCapacity = 4)

    /** Emits the page URL of every qualifying tap. */
    val taps: SharedFlow<String> = _taps

    private val _sent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emits when the page emptied its text box after a send button or Enter. */
    val sent: SharedFlow<Unit> = _sent

    fun install(components: Components) {
        controller.registerBackgroundMessageHandler(
            object : MessageHandler {
                override fun onMessage(message: Any, source: EngineSession?): Any? {
                    val json = message as? JSONObject ?: return null
                    when (json.optString("type")) {
                        "toggleToolbar" -> _taps.tryEmit(json.optString("url"))
                        "hideKeyboard" -> _sent.tryEmit(Unit)
                    }
                    return null
                }
            },
        )
        controller.install(
            components.engine,
            onError = { Logger.error("Tap extension failed to install", it) },
        )
    }
}
