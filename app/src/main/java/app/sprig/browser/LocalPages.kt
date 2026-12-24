package app.sprig.browser

import android.content.Context
import android.net.Uri
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Serves HTML files shared from other apps at http://127.0.0.1.
 *
 * GeckoView can't read content:// HTML, and it drops data: URLs of a few MB (a 2.6 MB page left
 * the tab at about:blank). Sprig copies each file to its own storage and serves it under an
 * unguessable path, so other apps on the device can't read it. The fixed [PORT] lets restored
 * tabs load again after a restart; copies older than [MAX_AGE_MS] are deleted.
 */
object LocalPages {
    private const val PORT = 47231
    private val MAX_AGE_MS = TimeUnit.DAYS.toMillis(1)
    private val TOKEN = Regex("[0-9a-f]{32}")
    private val SHARED_URL = Regex("""^http://127\.0\.0\.1:\d+/([0-9a-f]{32})/""")

    private lateinit var dir: File
    private var server: ServerSocket? = null
    private val random = SecureRandom()

    /** Deletes expired copies and starts serving the rest, so restored tabs load. */
    @Synchronized
    fun init(context: Context) {
        dir = File(context.filesDir, "shared").apply { mkdirs() }
        prune()
        if (!dir.list().isNullOrEmpty()) start()
        thread(name = "LocalPages-prune", isDaemon = true) {
            while (true) {
                Thread.sleep(TimeUnit.HOURS.toMillis(1))
                prune()
            }
        }
    }

    /** Stores [bytes] and returns the URL that serves them; [name] becomes the last path segment. */
    @Synchronized
    fun publish(bytes: ByteArray, contentType: String, name: String): String {
        prune()
        val token = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        File(dir, token).writeBytes(bytes)
        File(dir, "$token.type").writeText(contentType)
        val socket = server ?: start()
        return "http://127.0.0.1:${socket.localPort}/$token/${Uri.encode(name)}"
    }

    /** True for the URL of a shared file whose copy in [dir] is deleted, so it can't load any more. */
    fun isExpired(url: String, dir: File = this.dir): Boolean =
        SHARED_URL.find(url)?.let { !File(dir, it.groupValues[1]).isFile } ?: false

    @Synchronized
    private fun prune() {
        val cutoff = System.currentTimeMillis() - MAX_AGE_MS
        dir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
    }

    private fun start(): ServerSocket {
        val loopback = InetAddress.getByName("127.0.0.1")
        // Another app may hold the port; pages then still load, but not after a restart.
        val socket = try { ServerSocket(PORT, 16, loopback) } catch (e: Exception) { ServerSocket(0, 16, loopback) }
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
            val token = parts.getOrNull(1)?.removePrefix("/")?.substringBefore('/')?.takeIf { TOKEN.matches(it) }
            val file = token?.let { File(dir, it) }?.takeIf { it.isFile }
            val type = token?.let { File(dir, "$it.type") }?.takeIf { it.isFile }?.readText()
            val out = client.getOutputStream()
            if (file == null || type == null || (method != "GET" && method != "HEAD")) {
                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            } else {
                val bytes = file.readBytes()
                val head = "HTTP/1.1 200 OK\r\n" +
                    "Content-Type: $type\r\n" +
                    "Content-Length: ${bytes.size}\r\n" +
                    "Cache-Control: no-store\r\n" +
                    "Connection: close\r\n\r\n"
                out.write(head.toByteArray(Charsets.ISO_8859_1))
                if (method == "GET") out.write(bytes)
            }
            out.flush()
        } catch (e: Exception) {
            // The tab closed or stopped loading.
        } finally {
            client.close()
        }
    }
}
