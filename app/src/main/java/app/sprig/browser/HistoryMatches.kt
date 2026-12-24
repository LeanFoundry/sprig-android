package app.sprig.browser

/** A page from history, as the address suggestions show it. */
data class HistoryPage(val url: String, val title: String?)

object HistoryMatches {
    /**
     * Pages containing every word of [query], last visited first; pages where each one starts a word go before the
     * rest, so "ai" does not list every "mail" page first. [recent] is the visit log, newest first; [ranked]
     * comes from Places, which gives no visit times, and only fills up with pages older than the log reaches.
     */
    fun newestFirst(query: String, recent: List<HistoryPage>, ranked: List<HistoryPage>, limit: Int): List<HistoryPage> {
        val words = query.lowercase().split(' ').filter { it.isNotEmpty() }
        val matches = recent.map { it to it.url.substringAfter("://").lowercase() + " " + it.title.orEmpty().lowercase() }
            .filter { (_, text) -> words.all { it in text } }
        val (wordStarts, others) = matches.partition { (_, text) -> words.all { startsWord(it, text) } }
        return ((wordStarts + others).map { it.first } + ranked).distinctBy { it.url }.take(limit)
    }

    private fun startsWord(word: String, text: String): Boolean =
        generateSequence(text.indexOf(word)) { text.indexOf(word, it + 1) }.takeWhile { it >= 0 }
            .any { it == 0 || !text[it - 1].isLetterOrDigit() }
}
