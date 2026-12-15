package app.sprig.browser

import android.content.Context
import mozilla.components.browser.errorpages.ErrorPages
import mozilla.components.concept.engine.EngineSession
import mozilla.components.concept.engine.request.ErrorType
import mozilla.components.concept.engine.request.RequestInterceptor
import mozilla.components.feature.app.links.AppLinksInterceptor

/** Hands app links to AppLinksFeature and shows the bundled error pages for failed loads. */
class AppRequestInterceptor(private val context: Context) : RequestInterceptor {
    // Web links stay in Sprig; links with an app-only scheme (msteams:, intent:, zoomus:) ask to open the app.
    private val appLinks by lazy {
        AppLinksInterceptor(context = context, launchInApp = { false }, store = context.components.store)
    }

    override fun onLoadRequest(
        engineSession: EngineSession,
        uri: String,
        lastUri: String?,
        hasUserGesture: Boolean,
        isSameDomain: Boolean,
        isRedirect: Boolean,
        isDirectNavigation: Boolean,
        isSubframeRequest: Boolean,
    ): RequestInterceptor.InterceptionResponse? = appLinks.onLoadRequest(
        engineSession, uri, lastUri, hasUserGesture, isSameDomain, isRedirect, isDirectNavigation, isSubframeRequest,
    )

    override fun onErrorRequest(
        session: EngineSession,
        errorType: ErrorType,
        uri: String?,
    ): RequestInterceptor.ErrorResponse {
        context.components.loadErrors.tryEmit(Unit)
        return RequestInterceptor.ErrorResponse(ErrorPages.createUrlEncodedErrorPage(context, errorType, uri))
    }
}
