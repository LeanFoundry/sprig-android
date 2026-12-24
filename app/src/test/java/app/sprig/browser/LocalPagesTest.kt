package app.sprig.browser

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalPagesTest {
    @get:Rule
    val dir = TemporaryFolder()

    private val token = "0123456789abcdef0123456789abcdef"

    @Test
    fun `a shared file is expired once its copy is deleted`() {
        val url = "http://127.0.0.1:47231/$token/plan.html"
        File(dir.root, token).writeText("<p>")
        assertFalse(LocalPages.isExpired(url, dir.root))
        File(dir.root, token).delete()
        assertTrue(LocalPages.isExpired(url, dir.root))
        assertTrue(LocalPages.isExpired("$url#part-2", dir.root))
    }

    @Test
    fun `other pages never expire`() {
        listOf("https://a.com/$token/plan.html", "http://127.0.0.1:8080/", "http://127.0.0.1:8080/docs/plan.html")
            .forEach { assertFalse(it, LocalPages.isExpired(it, dir.root)) }
    }
}
