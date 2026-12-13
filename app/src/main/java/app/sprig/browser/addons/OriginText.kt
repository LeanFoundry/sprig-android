package app.sprig.browser.addons

/** Turns host match patterns from an add-on manifest into short lines for a permission prompt. Pure for tests. */
object OriginText {
    private val ALL = setOf("<all_urls>", "*://*/*", "http://*/*", "https://*/*", "ws://*/*", "wss://*/*")
    private const val MAX_SITES = 4

    fun describe(origins: Collection<String>): List<String> {
        if (origins.any { it in ALL }) return listOf("Access your data for all websites")
        val sites = origins.mapNotNull(::site).distinct()
        val lines = sites.take(MAX_SITES).map { (host, wildcard) ->
            if (wildcard) "Access your data for sites in the $host domain" else "Access your data for $host"
        }
        val rest = sites.size - MAX_SITES
        return if (rest > 0) lines + "Access your data on $rest other sites" else lines
    }

    /** A wildcard host pattern gives (domain, true), a plain host (host, false); file and malformed patterns null. */
    private fun site(pattern: String): Pair<String, Boolean>? {
        val scheme = pattern.substringBefore("://", "")
        if (scheme.isEmpty() || scheme == "file") return null
        val host = pattern.substringAfter("://").substringBefore('/')
        if (host.isEmpty() || host == "*") return null
        return if (host.startsWith("*.")) host.removePrefix("*.") to true else host to false
    }
}
