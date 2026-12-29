package com.shyan.dreamin.data.repository

import com.shyan.dreamin.data.model.ArtistItem
import com.shyan.dreamin.data.model.ArtistProfile
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.network.NetworkService
import com.shyan.dreamin.data.search.ArtistHit
import com.shyan.dreamin.data.search.ArtistResults
import com.shyan.dreamin.data.search.SameSongs
import java.io.IOException
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Finds artists with their photos in the same catalog that the songs come from. */
class ArtistCatalog(private val catalog: CatalogRepository) {

    /** Throws an [IOException] when the catalog can't be reached, so that is not taken for "no artist". */
    suspend fun search(query: String): List<ArtistItem> = withContext(Dispatchers.IO) {
        val name = URLEncoder.encode(query.trim(), "UTF-8")
        val found = get("search.getArtistResults", "q=$name&n=$SEARCHED&p=1").optJSONArray("results").objects().map {
            ArtistHit(
                id = it.optString("id"),
                name = catalog.unescapeHtml(it.optString("name")).trim(),
                imageUrl = catalog.cleanArtworkUrl(it.optString("image")),
                popularity = it.optString("ctr").toIntOrNull() ?: 0
            )
        }
        ArtistResults.pick(query, found)
    }

    /** The artist's page with their most played songs, or null when the catalog has none. */
    suspend fun open(artist: ArtistItem): ArtistProfile? = withContext(Dispatchers.IO) {
        val page = get("artist.getArtistPageDetails", "artistId=${artist.id}&n_song=$SONGS&n_album=1&page=0")
        val songs = page.optJSONArray("topSongs").objects().mapNotNull(::songOf)
        if (songs.isEmpty()) null
        else ArtistProfile(name = artist.name, artworkUrl = artist.artworkUrl, topSongs = SameSongs.merge(songs))
    }

    private fun songOf(json: JSONObject): Song? {
        val more = json.optJSONObject("more_info") ?: return null
        val artists = more.optJSONObject("artistMap")?.optJSONArray("primary_artists").objects().map { catalog.unescapeHtml(it.optString("name")) }
        return Song(
            id = json.optString("id").ifBlank { return null },
            title = catalog.unescapeHtml(json.optString("title")).ifBlank { return null },
            artist = artists.joinToString(", ").ifBlank { catalog.unescapeHtml(json.optString("subtitle")) },
            artworkUrl = catalog.cleanArtworkUrl(json.optString("image")),
            duration = (more.optString("duration").toLongOrNull() ?: 0L) * 1000L,
            playCount = json.optString("play_count").toLongOrNull() ?: 0L,
            language = json.optString("language").lowercase().trim(),
            album = catalog.unescapeHtml(more.optString("album"))
        )
    }

    private fun get(call: String, parameters: String): JSONObject {
        val request = okhttp3.Request.Builder()
            .url("https://www.jiosaavn.com/api.php?__call=$call&_format=json&_marker=0&api_version=4&ctx=web6dot0&$parameters")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
            .header("Accept", "application/json, text/plain, */*")
            .header("Referer", "https://www.jiosaavn.com/")
            .build()
        val text = NetworkService.httpClient.newCall(request).execute().use { it.body?.string().orEmpty().trim() }
        if (!text.startsWith("{")) throw IOException("No answer to $call")
        return JSONObject(text)
    }

    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull(::optJSONObject)

    private companion object {
        const val SEARCHED = 20
        const val SONGS = 30
    }
}
