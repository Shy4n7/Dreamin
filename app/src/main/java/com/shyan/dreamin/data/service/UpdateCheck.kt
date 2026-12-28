package com.shyan.dreamin.data.service

import com.shyan.dreamin.BuildConfig
import com.shyan.dreamin.data.network.NetworkService
import com.shyan.dreamin.util.logIgnored
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * Finds out whether a newer Dreamin is out. Installing it stays the person's own step: the app only opens
 * [RELEASE_PAGE].
 */
object UpdateCheck {
    /** GitHub sends this address on to the newest release, whose own address ends in its version. */
    const val RELEASE_PAGE = "https://github.com/Shy4n7/Dreamin/releases/latest"
    private const val DAY_MS = 24 * 60 * 60 * 1000L
    private val VERSION_REGEX = Regex("""/releases/tag/v?(\d+(?:\.\d+)*)$""")

    // Only the address is read, so the page itself is not loaded.
    private val client by lazy { NetworkService.lookupClient.newBuilder().followRedirects(false).build() }

    /** Once a day is enough. A clock that was set back also counts as due. */
    fun isDue(checkedAt: Long, now: Long): Boolean = now - checkedAt !in 0L until DAY_MS

    /** The newest released version, such as "1.6", or null when it could not be found out. */
    suspend fun newestVersion(): String? = withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url(RELEASE_PAGE).head().build()).execute()
                .use { versionIn(it.header("Location")) }
        } catch (e: Exception) {
            e.logIgnored("UpdateCheck")
            null
        }
    }

    internal fun versionIn(address: String?): String? = address?.let { VERSION_REGEX.find(it)?.groupValues?.get(1) }

    /** [newest] when it is newer than the [installed] app, otherwise null. */
    fun updateFor(newest: String, installed: String = BuildConfig.VERSION_NAME): String? {
        val new = numbersOf(newest) ?: return null
        val old = numbersOf(installed) ?: return null
        val difference = (0 until maxOf(new.size, old.size))
            .map { new.getOrElse(it) { 0 }.compareTo(old.getOrElse(it) { 0 }) }
            .firstOrNull { it != 0 } ?: 0
        return newest.takeIf { difference > 0 }
    }

    private fun numbersOf(version: String): List<Int>? =
        version.split(".").map { it.toIntOrNull() ?: return null }
}
