package app.sprig.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressInputTest {
    private val search = "https://search.example/?q=%s"
    private val sites = listOf(SiteSearch("w", "https://en.wikipedia.org/w/index.php?search=%s"))
    private fun url(text: String) = AddressInput.toUrl(text, search, sites)

    @Test fun hostsGetHttps() {
        assertEquals("https://example.com", url("example.com"))
        assertEquals("https://example.com/a?b=1", url("example.com/a?b=1"))
        assertEquals("https://example.com:8080/x", url("example.com:8080/x"))
    }

    @Test fun localAddressesGetHttp() {
        assertEquals("http://localhost:3000", url("localhost:3000"))
        assertEquals("http://192.168.1.1/admin", url("192.168.1.1/admin"))
        assertEquals("http://printer.local", url("printer.local"))
    }

    @Test fun schemesPassThrough() {
        assertEquals("http://example.com", url("http://example.com"))
        assertEquals("about:config", url("about:config"))
        assertEquals("view-source:https://a.b", url("view-source:https://a.b"))
    }

    @Test fun wordsSearch() {
        assertEquals("https://search.example/?q=cats", url("cats"))
        assertEquals("https://search.example/?q=two+words", url("two words"))
        assertEquals("https://search.example/?q=v1.2", url("v1.2"))
        assertEquals("about:blank", url("   "))
    }

    @Test fun siteKeywordSearchesThatSite() {
        assertEquals("https://en.wikipedia.org/w/index.php?search=red+fox", url("w red fox"))
        assertEquals("https://en.wikipedia.org/w/index.php?search=fox", url("W fox"))
    }

    @Test fun stripTrackingKeepsRealParameters() {
        assertEquals("https://a.b/p?id=3#top", AddressInput.stripTracking("https://a.b/p?utm_source=x&id=3&fbclid=y#top"))
        assertEquals("https://a.b/p", AddressInput.stripTracking("https://a.b/p?utm_medium=z"))
        assertEquals("https://a.b/p", AddressInput.stripTracking("https://a.b/p"))
    }

    @Test fun hostDropsWwwPortAndUser() {
        assertEquals("example.com", AddressInput.host("https://user@www.Example.com:443/x?y"))
        assertEquals("", AddressInput.host("about:blank"))
        assertEquals("", AddressInput.host(null))
    }

    @Test fun localFileNameNamesSharedFiles() {
        val token = "0123456789abcdef0123456789abcdef"
        assertEquals("My doc+1.html", AddressInput.localFileName("http://127.0.0.1:47231/$token/My%20doc%2B1.html"))
        assertEquals(null, AddressInput.localFileName("http://127.0.0.1:8080/app/index.html"))
        assertEquals(null, AddressInput.localFileName("https://example.com/$token/a.html"))
    }

    @Test
    fun `isAddress tells addresses from searches`() {
        assertTrue(AddressInput.isAddress("example.com"))
        assertTrue(AddressInput.isAddress("https://a.b/c"))
        assertTrue(AddressInput.isAddress("192.168.1.1:8080"))
        assertFalse(AddressInput.isAddress("web browser"))
        assertFalse(AddressInput.isAddress("kotlin"))
    }
}
