package com.shyan.dreamin.data.network

import com.shyan.dreamin.util.logIgnored
import com.shyan.dreamin.BuildConfig
import com.shyan.dreamin.data.model.*

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.launch

interface MusicApi {
    @GET("api/mobile/health")
    suspend fun health(): Map<String, String>

    @GET("api/mobile/search")
    suspend fun search(
        @Query("q") query: String,
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 15
    ): SearchResponse

    @GET("api/mobile/chart")
    suspend fun getChart(@Query("language") language: String = "tamil"): ChartResponse

    @GET("api/mobile/play")
    suspend fun recordPlay(
        @Query("id") id: String,
        @Query("artist") artist: String,
        @Query("title") title: String,
    ): PlayResponse

    @GET("api/mobile/up_next")
    suspend fun getUpNext(
        @Query("song_id") songId: String,
        @Query("exclude") exclude: String = "",
        @Query("limit") limit: Int = 10
    ): UpNextResponse

    @GET("api/mobile/recommend")
    suspend fun getRecommendations(@Query("song_id") songId: String): RecommendResponse

    @POST("api/mobile/register")
    suspend fun registerUser(@Body body: RegisterRequest): Map<String, String>
}

object NetworkService {
    /** Set per build type in app/build.gradle.kts (`dreamin.apiBaseUrl` / `dreamin.debugApiBaseUrl`). */
    val BASE_URL: String = BuildConfig.API_BASE_URL

    private const val BACKEND_CONNECT_TIMEOUT_SECONDS = 4L

    private val connectionPool = ConnectionPool(32, 5, TimeUnit.MINUTES)

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(connectionPool)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val orig = chain.request()
            val host = orig.url.host
            val builder = orig.newBuilder()
            if (host.contains("jiosaavn") || host.contains("saavncdn")) {
                builder.header("Referer", "https://www.jiosaavn.com/")
                builder.header("Origin", "https://www.jiosaavn.com")
                builder.header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36")
            } else if (host.contains("googlevideo.com") || host.contains("youtube.com")) {
                builder.header("Referer", "https://www.youtube.com/")
                builder.header("Origin", "https://www.youtube.com")
                builder.header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
            } else if (host.contains("lrclib")) {
                builder.header("User-Agent", "DreaminApp/1.0 (https://github.com/shyan/dreamin)")
            }
            chain.proceed(builder.build())
        }
        .retryOnConnectionFailure(true)
        .build()

    /**
     * Dedicated OkHttpClient optimized for continuous audio media streaming.
     * Features resilient 30-second read and write timeouts to prevent socket stalls
     * during ExoPlayer buffer windows.
     */
    val mediaHttpClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Client for background metadata lookups (cover search and similar). It has its own request
     * queue, so a burst of lookups can never delay the audio stream or other app traffic, and it
     * shares the connection pool so sockets are still reused.
     */
    val lookupClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .dispatcher(Dispatcher().apply {
                maxRequests = 16
                maxRequestsPerHost = 4
            })
            .build()
    }

    /**
     * Client for the app's own backend. A short connect timeout keeps a missing or unreachable
     * server (for example the emulator address on a real phone) from stalling a search for the
     * full 15 seconds; slow responses from a reachable server still get the normal read timeout.
     */
    private val backendClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .connectTimeout(BACKEND_CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    val api: MusicApi by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(backendClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(MusicApi::class.java)
    }

    private val networkScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    fun evictStaleConnections() {
        try {
            httpClient.connectionPool.evictAll()
            mediaHttpClient.connectionPool.evictAll()
        } catch (e: Exception) { e.logIgnored("NetworkService") }
    }

    fun prewarmSockets() {
        networkScope.launch {
            val prewarmHosts = listOf(
                "https://www.jiosaavn.com/api.php",
                "https://ac.cf.saavncdn.com",
                "https://i.scdn.co"
            )
            for (url in prewarmHosts) {
                runCatching {
                    val req = okhttp3.Request.Builder()
                        .url(url)
                        .head()
                        .build()
                    httpClient.newCall(req).execute().use { }
                }
            }
        }
    }
}

/**
 * Tracks whether the app's own backend answers, so a dead one is not retried for every search.
 * After two failures in a row it is skipped for a minute, then tried again.
 */
object BackendGate {
    private const val FAILURES_BEFORE_PAUSE = 2
    private const val PAUSE_MS = 60_000L

    @Volatile private var failures = 0
    @Volatile private var pausedUntilMs = 0L

    fun isAvailable(nowMs: Long = System.currentTimeMillis()): Boolean = nowMs >= pausedUntilMs

    fun onSuccess() {
        failures = 0
        pausedUntilMs = 0L
    }

    fun onFailure(nowMs: Long = System.currentTimeMillis()) {
        failures += 1
        if (failures >= FAILURES_BEFORE_PAUSE) pausedUntilMs = nowMs + PAUSE_MS
    }
}

/**
 * Runs the call without holding a thread while it waits, and cancels the HTTP request itself when
 * the calling coroutine is cancelled. A blocking `execute()` keeps going after cancellation, so
 * work that is dropped (for example when the user skips a song) would still use the network.
 */
/**
 * Like [awaitString], but returns null for a non-2xx response or a network error instead of
 * handing back an error page's body, so callers can skip just that request.
 */
suspend fun Call.awaitSuccessBodyOrNull(): String? = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resume(null)
        }

        override fun onResponse(call: Call, response: Response) {
            response.use { r ->
                val text = if (r.isSuccessful) runCatching { r.body?.string() }.getOrNull() else null
                if (continuation.isActive) continuation.resume(text)
            }
        }
    })
}

suspend fun Call.awaitString(): String = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            response.use { r ->
                try {
                    val text = r.body?.string().orEmpty()
                    if (continuation.isActive) continuation.resume(text)
                } catch (e: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                }
            }
        }
    })
}
