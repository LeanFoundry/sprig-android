package app.sprig.browser

import java.net.URLDecoder
import java.net.URLEncoder

/** Turns what the user typed in the address field into a URL to load. Pure so it can be unit tested. */
object AddressInput {
    private val schemeRegex = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")
    private val hostLike = Regex("^(localhost|\\[[0-9a-fA-F:]+]|[^\\s/?#]+\\.[^\\s/?#]+)(:\\d+)?([/?#].*)?$")
    private val ipv4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?([/?#].*)?$")

    fun toUrl(input: String, searchUrl: String, siteSearch: List<SiteSearch>): String {
        val text = input.trim()
        if (text.isEmpty()) return "about:blank"

        val space = text.indexOf(' ')
        if (space > 0) {
            val keyword = text.substring(0, space)
            siteSearch.firstOrNull { it.keyword.equals(keyword, ignoreCase = true) }?.let {
                return fill(it.url, text.substring(space + 1).trim())
            }
            return fill(searchUrl, text)
        }

        if (schemeRegex.containsMatchIn(text)) {
            val scheme = text.substringBefore(':').lowercase()
            // "example.com:8080" parses as scheme "example.com"; treat it as a host.
            if (scheme in KNOWN_SCHEMES) return text
        }
        if (ipv4.matches(text) || hostLike.matches(text)) {
            val host = text.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
            val tld = host.substringAfterLast('.', "")
            val plausible = host == "localhost" || ipv4.matches(text) || host.startsWith("[") ||
                (tld.length >= 2 && tld.all { it.isLetterOrDigit() || it == '-' })
            if (plausible) {
                val local = host == "localhost" || ipv4.matches(text) || host.endsWith(".local")
                return (if (local) "http://" else "https://") + text
            }
        }
        return fill(searchUrl, text)
    }

    /** True when [input] would load as an address rather than a search. */
    fun isAddress(input: String): Boolean = !toUrl(input, SEARCH_MARK, emptyList()).startsWith(SEARCH_MARK_PREFIX)

    private const val SEARCH_MARK_PREFIX = "sprig-search:"
    private const val SEARCH_MARK = "$SEARCH_MARK_PREFIX%s"

    private fun fill(template: String, query: String): String =
        template.replace("%s", URLEncoder.encode(query, "UTF-8"))

    private val KNOWN_SCHEMES = setOf(
        "http", "https", "about", "file", "data", "javascript", "view-source", "moz-extension", "resource",
        "content", "blob", "mailto", "tel", "intent", "market",
    )

    /** Query parameters that only track the visitor; stripped from copied and shared links. */
    private val TRACKING_PARAMS = setOf(
        "fbclid", "gclid", "dclid", "gbraid", "wbraid", "msclkid", "mc_cid", "mc_eid", "igshid", "yclid",
        "_hsenc", "_hsmi", "mkt_tok", "oly_anon_id", "oly_enc_id", "vero_id", "si",
    )

    fun stripTracking(url: String): String {
        val q = url.indexOf('?')
        if (q < 0) return url
        val hash = url.indexOf('#', q).let { if (it < 0) url.length else it }
        val kept = url.substring(q + 1, hash).split('&').filter { part ->
            val name = part.substringBefore('=').lowercase()
            part.isNotEmpty() && !name.startsWith("utm_") && name !in TRACKING_PARAMS
        }
        val base = url.substring(0, q)
        val fragment = url.substring(hash)
        return if (kept.isEmpty()) base + fragment else base + "?" + kept.joinToString("&") + fragment
    }

    /**
     * [url] shortened for text fields. A data: URL can hold a whole page; laying out a megabyte
     * of text freezes the UI thread.
     */
    fun display(url: String): String = when {
        url.length <= MAX_DISPLAY -> url
        url.startsWith("data:", ignoreCase = true) -> url.substringBefore(',').take(MAX_DISPLAY) + ",…"
        else -> url.take(MAX_DISPLAY) + "…"
    }

    private const val MAX_DISPLAY = 2000

    private val LOCAL_FILE = Regex("""^http://127\.0\.0\.1:\d+/[0-9a-f]{32}/([^/?#]+)$""")

    /** The file name of a shared file that [LocalPages] serves, or null for other URLs. */
    fun localFileName(url: String): String? =
        LOCAL_FILE.find(url)?.groupValues?.get(1)?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }

    /** Host for display and per-site settings, without "www.". */
    fun host(url: String?): String {
        if (url == null) return ""
        val afterScheme = url.substringAfter("://", "")
        if (afterScheme.isEmpty()) return ""
        return afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
            .substringAfter('@').substringBefore(':').removePrefix("www.").lowercase()
    }
}
