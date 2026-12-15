package app.sprig.browser

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Reads HTML files that other apps share as content:// URIs.
 *
 * GeckoView only reads content:// URIs that hold a PDF, so an HTML file from WhatsApp or a file
 * manager shows "File Not Found". Android Components refuses file:// loads, so a cache copy
 * doesn't help either. Sprig reads the file itself and loads the text as a data: URL, or from
 * [LocalPages] when the URL would be too long for Gecko.
 */
object SharedFiles {
    private const val MAX_BYTES = 32 * 1024 * 1024
    private val META_CHARSET = Regex("""<meta[^>]+charset\s*=\s*["']?([\w.:-]+)""", RegexOption.IGNORE_CASE)

    /** The page text; [mimeType] declares UTF-8 because Sprig loads the text as UTF-8. */
    class Page(val text: String, val mimeType: String, val name: String)

    /** Returns the page, or null if the URI can't be read or is too large. Call off the main thread. */
    fun read(context: Context, uri: Uri, type: String?): Page? {
        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(MAX_BYTES + 1)
                var total = 0
                while (total < buffer.size) {
                    val n = input.read(buffer, total, buffer.size - total)
                    if (n < 0) break
                    total += n
                }
                if (total > MAX_BYTES) null else buffer.copyOf(total)
            }
        } catch (e: Exception) {
            null
        } ?: return null
        val base = type?.substringBefore(';')?.trim()?.takeIf { it.isNotEmpty() } ?: "text/html"
        return Page(decode(bytes), "$base;charset=utf-8", displayName(context, uri))
    }

    private fun displayName(context: Context, uri: Uri): String = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    } catch (e: Exception) {
        null
    } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "page.html"

    /** UTF-8 if valid, else the charset a meta tag names, else windows-1252 like Gecko's default. */
    private fun decode(bytes: ByteArray): String {
        try {
            return Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (e: CharacterCodingException) {
            // Fall through to the declared or default charset.
        }
        val head = String(bytes, 0, minOf(bytes.size, 2048), Charsets.ISO_8859_1)
        val declared = META_CHARSET.find(head)?.groupValues?.get(1)
            ?.let { runCatching { Charset.forName(it) }.getOrNull() }
        return String(bytes, declared ?: Charset.forName("windows-1252"))
    }
}
