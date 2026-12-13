package app.sprig.browser

import android.content.Context
import mozilla.components.browser.errorpages.ErrorPages
import mozilla.components.concept.engine.EngineSession
import mozilla.components.concept.engine.request.ErrorType
import mozilla.components.concept.engine.request.RequestInterceptor

/** Shows the bundled error pages for failed loads. */
class AppRequestInterceptor(private val context: Context) : RequestInterceptor {
    override fun onErrorRequest(
        session: EngineSession,
        errorType: ErrorType,
        uri: String?,
    ): RequestInterceptor.ErrorResponse {
        context.components.loadErrors.tryEmit(Unit)
        return RequestInterceptor.ErrorResponse(ErrorPages.createUrlEncodedErrorPage(context, errorType, uri))
    }
}
