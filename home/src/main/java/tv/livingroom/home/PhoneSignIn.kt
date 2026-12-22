package tv.livingroom.home

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom

/**
 * A one-page web form that the TV box serves on the home network while the camera sign-in is open, so the
 * password can be typed or pasted on a phone instead of with the remote. The address carries a random code,
 * shown only in the QR code on the TV, and the server stops when the sign-in closes.
 */
class PhoneSignIn(private val onSignIn: suspend (user: String, password: String) -> Boolean, private val onDone: () -> Unit) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val code = ByteArray(9).also { SecureRandom().nextBytes(it) }
        .joinToString("") { "%02x".format(it) }
    private var server: ServerSocket? = null
    private var failures = 0

    /** Starts serving and returns the address for the QR code, or null when the box has no home network address. */
    fun start(): String? {
        val ip = localAddress() ?: return null
        val socket = runCatching { ServerSocket(0) }.getOrNull() ?: return null
        server = socket
        scope.launch {
            while (isActive) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                launch { runCatching { client.use { serve(it) } } }
            }
        }
        return "http://$ip:${socket.localPort}/$code"
    }

    fun stop() {
        runCatching { server?.close() }
        scope.cancel()
    }

    private suspend fun serve(client: Socket) {
        client.soTimeout = 15_000
        val input = BufferedInputStream(client.getInputStream())
        val requestLine = readLine(input) ?: return
        var length = 0
        while (true) {
            val header = readLine(input) ?: return
            if (header.isEmpty()) break
            if (header.startsWith("content-length:", ignoreCase = true)) {
                length = header.substringAfter(':').trim().toIntOrNull() ?: 0
            }
        }
        val parts = requestLine.split(' ')
        val method = parts.getOrNull(0).orEmpty()
        val path = parts.getOrNull(1).orEmpty().substringBefore('?')
        val out = client.getOutputStream()
        fun reply(status: String, html: String) {
            val body = html.toByteArray()
            out.write(
                ("HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${body.size}\r\n" +
                    "Cache-Control: no-store\r\nConnection: close\r\n\r\n").toByteArray()
            )
            out.write(body)
            out.flush()
        }
        if (path != "/$code" || failures >= MAX_FAILURES) {
            reply("404 Not Found", page("This sign-in link has expired. Press OK on the camera tile to get a new one.", form = false))
            return
        }
        when (method) {
            "GET" -> reply("200 OK", page(null, form = true))
            "POST" -> {
                if (length !in 1..MAX_BODY) return reply("400 Bad Request", page("Something went wrong. Try again.", form = true))
                val body = ByteArray(length)
                var read = 0
                while (read < length) {
                    val n = input.read(body, read, length - read)
                    if (n < 0) break
                    read += n
                }
                val fields = String(body, 0, read).split('&').associate {
                    val key = it.substringBefore('=')
                    val value = URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
                    key to value
                }
                val user = fields["user"].orEmpty().trim()
                val password = fields["password"].orEmpty()
                if (user.isEmpty() || password.isEmpty()) {
                    return reply("200 OK", page("Fill in both the user name and the password.", form = true))
                }
                val ok = withContext(Dispatchers.Main) { onSignIn(user, password) }
                if (ok) {
                    reply("200 OK", page("Done. The camera is on your TV now. You can close this page.", form = false))
                    withContext(Dispatchers.Main) { onDone() }
                } else {
                    failures++
                    reply("200 OK", page("That didn't work. Check the user name and password set in go2rtc.", form = failures < MAX_FAILURES))
                }
            }
            else -> reply("405 Method Not Allowed", page(null, form = true))
        }
    }

    private fun readLine(input: InputStream): String? {
        val bytes = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (bytes.size() == 0) null else bytes.toString("UTF-8")
            if (b == '\n'.code) return bytes.toString("UTF-8").trimEnd('\r')
            if (bytes.size() > 8192) return null
            bytes.write(b)
        }
    }

    private fun page(message: String?, form: Boolean): String {
        val note = message?.let { "<p class=\"note\">${escape(it)}</p>" }.orEmpty()
        val fields = if (!form) "" else """
            <form method="post" action="/$code" autocomplete="off">
              <label>User name<input name="user" autocapitalize="none" autocorrect="off" spellcheck="false" required></label>
              <label>Password<input name="password" type="password" required></label>
              <button type="submit">Sign in</button>
            </form>
            <p class="small">The password goes only to your TV box, over your home Wi-Fi.</p>
        """.trimIndent()
        return """
            <!doctype html><html><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>Camera password</title>
            <style>
              body{margin:0;background:#14161c;color:#f3ede2;font:16px/1.4 -apple-system,system-ui,sans-serif}
              main{max-width:420px;margin:0 auto;padding:32px 20px}
              h1{font-size:24px;margin:0 0 8px}
              p{color:#a9a49b;margin:0 0 20px}
              .note{color:#f3ede2;background:#232631;border-radius:12px;padding:12px 14px}
              .small{font-size:13px;margin-top:16px}
              label{display:block;font-size:14px;color:#a9a49b;margin-bottom:14px}
              input{display:block;box-sizing:border-box;width:100%;margin-top:6px;padding:14px;font-size:17px;border-radius:12px;border:1px solid #3a3d48;background:#1d2028;color:#f3ede2}
              button{width:100%;padding:15px;font-size:17px;font-weight:600;border:0;border-radius:12px;background:#f3ede2;color:#14161c}
            </style></head><body><main>
            <h1>Camera password</h1>
            <p>Sign in to go2rtc for the camera tile on Snug Home.</p>
            $note
            $fields
            </main></body></html>
        """.trimIndent()
    }

    private fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    companion object {
        private const val MAX_BODY = 4096
        private const val MAX_FAILURES = 5

        /** The box's IPv4 address on the home network. */
        fun localAddress(): String? = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { it.isSiteLocalAddress }
                ?.hostAddress
        }.getOrNull()

        fun qr(text: String): BitMatrix = QRCodeWriter().encode(
            text, BarcodeFormat.QR_CODE, 0, 0,
            mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 0)
        )
    }
}
