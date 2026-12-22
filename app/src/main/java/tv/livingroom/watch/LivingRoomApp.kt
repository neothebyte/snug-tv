package tv.livingroom.watch

import android.app.Application
import android.util.Log
import coil.Coil
import coil.EventListener
import coil.ImageLoader
import coil.request.ErrorResult
import coil.request.ImageRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.net.Inet6Address
import java.net.InetAddress
import java.util.concurrent.TimeUnit

class LivingRoomApp : Application() {
    lateinit var store: SessionStore
        private set
    lateinit var http: OkHttpClient
        private set
    lateinit var jellyfin: JellyfinClient
        private set
    /** Drive mode: films from a USB drive plugged into the box. */
    lateinit var drive: DriveLibrary
        private set

    /** Where the movies come from right now: the Jellyfin server, or the drive. */
    val api: Library get() = if (store.driveMode) drive else jellyfin

    val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val codecs: DeviceCodecs by lazy { DeviceCodecs.detect(this) }

    override fun onCreate() {
        super.onCreate()
        store = SessionStore(this)
        http = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            // IPv4 addresses first: OkHttp tries them one by one, and on a home network whose IPv6 goes
            // nowhere each dead address costs the whole connect timeout before the next is tried.
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> = Dns.SYSTEM.lookup(hostname).sortedBy { it is Inet6Address }
            })
            .addInterceptor { chain ->
                val token = store.token
                // Only Jellyfin gets the token: TMDB's pictures and anything else go without it.
                val server = store.server.toHttpUrlOrNull()
                val url = chain.request().url
                val ours = server != null && url.host == server.host && url.port == server.port
                val request = if (token.isNullOrBlank() || !ours) {
                    chain.request()
                } else {
                    chain.request().newBuilder().header("X-Emby-Token", token).build()
                }
                chain.proceed(request)
            }
            .build()
        jellyfin = JellyfinClient(store, http) { codecs }
        drive = DriveLibrary(this, http)
        Coil.setImageLoader(
            ImageLoader.Builder(this)
                .okHttpClient(http)
                // No fade by default: fading every poster in while a grid scrolls costs frames on
                // weak TV boxes. The big backdrop still fades (see FullBackdrop).
                .crossfade(false)
                // A picture that doesn't load only leaves a blank card, so say why in the log.
                .eventListener(object : EventListener {
                    override fun onError(request: ImageRequest, result: ErrorResult) {
                        Log.w("Snug", "No picture from ${request.data.toString().substringBefore('?')}: ${result.throwable}")
                    }
                })
                .build()
        )
    }
}

sealed interface Screen {
    val key: String

    data object Login : Screen { override val key = "login" }
    data object Home : Screen { override val key = "home" }
    data object Search : Screen { override val key = "search" }
    data object Movies : Screen { override val key = "movies" }
    data object Shows : Screen { override val key = "shows" }
    /** A show's page. [episodeId] is the episode to land on, when it was opened from one. */
    data class Series(val id: String, val episodeId: String? = null) : Screen { override val key = "series:$id" }
    data object Genres : Screen { override val key = "genres" }
    data class Genre(val name: String) : Screen { override val key = "genre:$name" }
    data class Detail(val id: String) : Screen { override val key = "detail:$id" }
    data class Person(val name: String, val role: String) : Screen { override val key = "person:$name:$role" }
    data object Settings : Screen { override val key = "settings" }
}
