package app.sprig.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryMatchesTest {
    private fun page(url: String, title: String? = null) = HistoryPage(url, title)
    private fun urls(query: String, recent: List<HistoryPage>, ranked: List<HistoryPage>, limit: Int = 8) =
        HistoryMatches.newestFirst(query, recent, ranked, limit).map { it.url }

    @Test
    fun `the last visited match comes first whatever Places ranks first`() {
        val recent = listOf(page("https://new.com/ai"), page("https://other.com/"), page("https://old.com/ai"))
        val ranked = listOf(page("https://old.com/ai"), page("https://new.com/ai"))
        assertEquals(listOf("https://new.com/ai", "https://old.com/ai"), urls("ai", recent, ranked))
    }

    @Test
    fun `a page visited twice is listed once, at its last visit`() {
        val recent = listOf(page("https://a.com/"), page("https://a.com/b"), page("https://a.com/"))
        assertEquals(listOf("https://a.com/", "https://a.com/b"), urls("a.com", recent, emptyList()))
    }

    @Test
    fun `every word must match the address or the title`() {
        val recent = listOf(page("https://a.com/", "Kotlin news"), page("https://kotlin.org/", "Docs"))
        assertEquals(listOf("https://kotlin.org/"), urls("Docs KOTLIN", recent, emptyList()))
    }

    @Test
    fun `matches at the start of a word come before newer ones inside a word`() {
        val recent = listOf(page("https://mail.com/"), page("https://b.com/", "New AI models"), page("https://a.com/x-ai"))
        assertEquals(listOf("https://b.com/", "https://a.com/x-ai", "https://mail.com/"), urls("ai", recent, emptyList()))
    }

    @Test
    fun `the scheme does not match`() {
        assertEquals(emptyList<String>(), urls("http", listOf(page("https://a.com/")), emptyList()))
    }

    @Test
    fun `older pages from Places fill up to the limit`() {
        val recent = listOf(page("https://a.com/1"))
        val ranked = listOf(page("https://a.com/2"), page("https://a.com/3"))
        assertEquals(listOf("https://a.com/1", "https://a.com/2"), urls("a", recent, ranked, limit = 2))
    }
}
