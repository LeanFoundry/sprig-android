package app.sprig.browser

import app.sprig.browser.addons.OriginText
import org.junit.Assert.assertEquals
import org.junit.Test

class OriginTextTest {
    @Test
    fun `broad patterns collapse to all websites`() {
        assertEquals(listOf("Access your data for all websites"),
            OriginText.describe(listOf("<all_urls>", "http://*/*", "file://*/*", "https://easylist.to/*")))
    }

    @Test
    fun `hosts are listed once and capped`() {
        val out = OriginText.describe(listOf("https://a.com/*", "http://a.com/x", "*://*.b.org/*", "https://c.net/*",
            "https://d.io/*", "https://e.dev/*", "https://f.app/*", "file:///*"))
        assertEquals(listOf("Access your data for a.com", "Access your data for sites in the b.org domain",
            "Access your data for c.net", "Access your data for d.io", "Access your data on 2 other sites"), out)
    }
}
