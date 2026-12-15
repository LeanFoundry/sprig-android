package app.sprig.browser

import android.net.Uri
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import kotlin.concurrent.thread

/**
 * Serves shared files too large for a data: URL from http://127.0.0.1 on a random port.
 *
 * Gecko drops data: URLs of a few MB (a 2.6 MB page, 3.5 MB as base64, left the tab blank). Each
 * page gets an unguessable path, so other apps on the device can't read it. Pages live in memory
 * until Sprig's process ends; the server keeps the newest [MAX_PAGES].
 */
object LocalPages {
    private const val MAX_PAGES = 4

    private class Entry(val bytes: ByteArray, val contentType: String)

    private val pages = object : LinkedHashMap<String, Entry>(MAX_PAGES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>) = size > MAX_PAGES
    }
    private var server: ServerSocket? = null
    private val random = SecureRandom()

    /** Returns the URL that serves [bytes]; [name] becomes the last path segment. */
    @Synchronized
    fun publish(bytes: ByteArray, contentType: String, name: String): String {
        val socket = server ?: start()
        val token = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        pages[token] = Entry(bytes, contentType)
        return "http://127.0.0.1:${socket.localPort}/$token/${Uri.encode(name)}"
    }

    @Synchronized
    private fun find(token: String): Entry? = pages[token]

    private fun start(): ServerSocket {
        val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        server = socket
        thread(name = "LocalPages", isDaemon = true) {
            while (true) {
                val client = try { socket.accept() } catch (e: Exception) { break }
                thread(name = "LocalPages-client", isDaemon = true) { serve(client) }
            }
        }
        return socket
    }

    private fun serve(client: Socket) {
        try {
            client.soTimeout = 10_000
            val reader = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.ISO_8859_1))
            val request = reader.readLine() ?: return
            while (!reader.readLine().isNullOrEmpty()) Unit // Skip headers.
            val parts = request.split(' ')
            val method = parts.getOrNull(0)
            val token = parts.getOrNull(1)?.removePrefix("/")?.substringBefore('/')
            val entry = token?.let(::find)
            val out = client.getOutputStream()
            if (entry == null || (method != "GET" && method != "HEAD")) {
                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            } else {
                val head = "HTTP/1.1 200 OK\r\n" +
                    "Content-Type: ${entry.contentType}\r\n" +
                    "Content-Length: ${entry.bytes.size}\r\n" +
                    "Cache-Control: no-store\r\n" +
                    "Connection: close\r\n\r\n"
                out.write(head.toByteArray(Charsets.ISO_8859_1))
                if (method == "GET") out.write(entry.bytes)
            }
            out.flush()
        } catch (e: Exception) {
            // The tab closed or stopped loading.
        } finally {
            client.close()
        }
    }
}
