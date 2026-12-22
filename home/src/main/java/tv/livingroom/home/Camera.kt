package tv.livingroom.home

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.util.Base64
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.URL
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject

/**
 * A camera that go2rtc on the home network streams. The tile plays the light stream, full screen the main one.
 * [auth] is the Authorization header for a go2rtc with a password; [locked] means go2rtc was found but wants a
 * user name and password that the box doesn't have (yet), so there's nothing to play.
 */
data class Camera(
    val name: String,
    val tileUrl: String,
    val fullUrl: String,
    val auth: String? = null,
    val locked: Boolean = false
)

/**
 * Finds go2rtc on the home network by itself, so there is nothing to type on the TV and no address in the app:
 * the last place it was found first, then every address on the box's own network on go2rtc's usual port.
 * A stream called `<name>_sd` next to `<name>` is taken as its light version, for the small tile.
 */
object CameraSource {
    private const val PREFS = "camera"
    private const val API_PORT = 1984

    /** Last time's camera, from disk, so the tile is there on the first frame. */
    fun cached(context: Context): Camera? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val name = prefs.getString("name", null) ?: return null
        val tile = prefs.getString("tile", null) ?: return null
        val full = prefs.getString("full", null) ?: return null
        return Camera(name, tile, full, auth(context))
    }

    /** The Authorization header from the user name and password typed on this box, if any. */
    private fun auth(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("auth", null)

    /**
     * Keeps go2rtc's user name and password on this box only (never in the app or anywhere else) and tries them.
     * Returns the camera when they work, or null and forgets them when they don't.
     */
    suspend fun signIn(context: Context, user: String, password: String): Camera? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val header = "Basic " + Base64.encodeToString("$user:$password".toByteArray(), Base64.NO_WRAP)
        prefs.edit().putString("auth", header).apply()
        val camera = find(context)
        if (camera == null || camera.locked) {
            prefs.edit().remove("auth").apply()
            return null
        }
        return camera
    }

    /** The first camera go2rtc offers, or null when there's no go2rtc on the network or it has no streams. */
    suspend fun find(context: Context): Camera? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val known = prefs.getString("host", null)
        val auth = auth(context)
        val camera = known?.let { probe(it, auth) } ?: scan(context, auth)
        if (camera?.first?.locked == true) {
            // Remember where it is, so the sign-in goes straight there; the streams stay as they were.
            prefs.edit().putString("host", camera.second).apply()
            return camera.first
        }
        // Not found is kept as it was: a Pi that's restarting shouldn't take the tile away.
        if (camera != null) {
            prefs.edit()
                .putString("host", camera.second)
                .putString("name", camera.first.name)
                .putString("tile", camera.first.tileUrl)
                .putString("full", camera.first.fullUrl)
                .apply()
        }
        return camera?.first
    }

    private suspend fun scan(context: Context, auth: String?): Pair<Camera, String>? {
        val prefix = localPrefix(context) ?: return null
        // A few dozen at a time: the whole network takes a couple of seconds, without flooding a small router.
        for (batch in (1..254).chunked(32)) {
            val found = coroutineScope { batch.map { async { probe("$prefix.$it", auth) } }.awaitAll() }.firstOrNull { it != null }
            if (found != null) return found
        }
        return null
    }

    /** The first three parts of the box's own address, e.g. "192.168.1". */
    private fun localPrefix(context: Context): String? {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val link = runCatching { connectivity.getLinkProperties(connectivity.activeNetwork) }.getOrNull() ?: return null
        val address = link.linkAddresses.map { it.address }.firstOrNull { it is Inet4Address && !it.isLoopbackAddress } ?: return null
        return address.hostAddress?.substringBeforeLast('.')
    }

    private fun probe(host: String, auth: String?): Pair<Camera, String>? {
        val reply = get("http://$host:$API_PORT/api", connectTimeout = 400, auth = auth) ?: return null
        // go2rtc with a password answers 401 with its own realm; anything else on the port isn't go2rtc.
        if (reply.code == 401) {
            return if (reply.challenge?.contains("go2rtc", ignoreCase = true) == true) {
                Camera("Camera", "", "", locked = true) to host
            } else null
        }
        val api = reply.body?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return null
        if (!api.has("version")) return null
        val streams = get("http://$host:$API_PORT/api/streams", connectTimeout = 1500, auth = auth)?.body
            ?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?.keys()?.asSequence()?.toSet().orEmpty()
        val main = streams.filterNot { it.endsWith("_sd") }.sorted().firstOrNull() ?: return null
        val light = "${main}_sd".takeIf { it in streams } ?: main
        // As MP4 over HTTP rather than RTSP: Media3's RTSP reader can't take the H.265 aggregation packets
        // Xiaomi cameras send ("need to implement processAggregationPacket"). go2rtc leaves sound it can't put
        // in MP4 out by itself.
        val base = "http://$host:$API_PORT/api/stream.mp4?src="
        return Camera(displayName(main), base + Uri.encode(light), base + Uri.encode(main), auth) to host
    }

    /** "living_room" reads as "Living room". */
    private fun displayName(stream: String) =
        stream.replace('_', ' ').replace('-', ' ').trim().lowercase().replaceFirstChar { it.uppercase() }

    private class Reply(val code: Int, val body: String?, val challenge: String?)

    private fun get(url: String, connectTimeout: Int, auth: String?): Reply? = runCatching {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = connectTimeout
        connection.readTimeout = 3000
        if (auth != null) connection.setRequestProperty("Authorization", auth)
        try {
            val code = connection.responseCode
            val body = if (code == 200) connection.inputStream.bufferedReader().use { it.readText() } else null
            Reply(code, body, connection.getHeaderField("WWW-Authenticate"))
        } finally {
            connection.disconnect()
        }
    }.getOrNull()
}
