package com.zorafly.music

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL

internal data class OnlineTrack(
    val id: String,
    val title: String,
    val artist: String,
    val artwork: String,
    val durationSeconds: Int,
    val source: String,
    val streamUrl: String,
    val streamType: String,
    val externalUrl: String
) {
    val canPlay: Boolean get() = streamUrl.startsWith("https://") || streamUrl.startsWith("http://")
}

/**
 * Direct-to-provider free discovery. No ZORFLY Worker or user-supplied API URL.
 * Audius provides full streams for tracks available on its network.
 * Apple/iTunes provides catalog metadata and short previews only.
 */
internal object MusicApi {
    private const val AUDIUS = "https://api.audius.co/v1"
    private const val APP_NAME = "ZORFLY"
    private const val ITUNES_SEARCH = "https://itunes.apple.com/search"
    private const val ITUNES_CHART = "https://itunes.apple.com/id/rss/topsongs/limit=50/json"

    private suspend fun getJson(url: String): JSONObject = withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10000
            readTimeout = 14000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "ZORFLY-Android/1.0")
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream.bufferedReader().use { it.readText() }
            if (code !in 200..299) error("Sumber musik merespons HTTP $code")
            JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }

    suspend fun search(query: String): List<OnlineTrack> = coroutineScope {
        val safeQuery = URLEncoder.encode(query, "UTF-8")
        val audius = async {
            runCatching {
                parseAudius(getJson("$AUDIUS/tracks/search?query=$safeQuery&limit=30&app_name=$APP_NAME"))
            }.getOrDefault(emptyList())
        }
        val apple = async {
            runCatching {
                parseApple(getJson("$ITUNES_SEARCH?term=$safeQuery&entity=song&limit=30&country=ID"))
            }.getOrDefault(emptyList())
        }
        deduplicate(audius.await() + apple.await())
    }

    suspend fun trending(): List<OnlineTrack> = coroutineScope {
        val audius = async {
            runCatching {
                parseAudius(getJson("$AUDIUS/tracks/trending?time=week&limit=30&app_name=$APP_NAME"))
            }.getOrDefault(emptyList())
        }
        val apple = async {
            runCatching { parseAppleChart(getJson(ITUNES_CHART)) }.getOrDefault(emptyList())
        }
        val combined = deduplicate(audius.await() + apple.await())
        if (combined.isEmpty()) error("Sumber musik gratis sedang tidak merespons. Coba lagi nanti.")
        combined
    }

    suspend fun resolvePlayable(track: OnlineTrack): OnlineTrack? {
        if (track.canPlay) return track
        val term = URLEncoder.encode("${track.title} ${track.artist}", "UTF-8")
        val results = runCatching {
            parseApple(getJson("$ITUNES_SEARCH?term=$term&entity=song&limit=15&country=ID"))
        }.getOrDefault(emptyList())
        val titleKey = track.title.trim().lowercase()
        val artistKey = track.artist.trim().lowercase()
        return results.firstOrNull {
            it.title.trim().lowercase() == titleKey && it.artist.trim().lowercase() == artistKey
        } ?: results.firstOrNull { it.title.trim().lowercase().contains(titleKey) || titleKey.contains(it.title.trim().lowercase()) }
    }

    private fun parseAudius(json: JSONObject): List<OnlineTrack> {
        val array = json.optJSONArray("data") ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.optString("id")
                if (id.isBlank() || id == "null") continue
                val user = item.optJSONObject("user")
                val artworkObj = item.optJSONObject("artwork")
                val artwork = artworkObj?.optString("_480x480").orEmpty()
                    .ifBlank { artworkObj?.optString("_150x150").orEmpty() }
                add(OnlineTrack(
                    id = "audius:$id",
                    title = item.optString("title", "Unknown title"),
                    artist = user?.optString("name").orEmpty().ifBlank { "Unknown artist" },
                    artwork = artwork,
                    durationSeconds = item.optInt("duration"),
                    source = "Audius",
                    streamUrl = "$AUDIUS/tracks/$id/stream?app_name=$APP_NAME",
                    streamType = "full",
                    externalUrl = item.optString("permalink")
                ))
            }
        }
    }

    private fun parseApple(json: JSONObject): List<OnlineTrack> {
        val array = json.optJSONArray("results") ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val preview = item.optString("previewUrl")
                if (preview.isBlank() || preview == "null") continue
                add(OnlineTrack(
                    id = "apple:" + item.optString("trackId"),
                    title = item.optString("trackName", "Unknown title"),
                    artist = item.optString("artistName", "Unknown artist"),
                    artwork = item.optString("artworkUrl100").replace("100x100", "600x600"),
                    durationSeconds = item.optInt("trackTimeMillis") / 1000,
                    source = "Apple Music",
                    streamUrl = preview,
                    streamType = "preview",
                    externalUrl = item.optString("trackViewUrl")
                ))
            }
        }
    }

    private fun parseAppleChart(json: JSONObject): List<OnlineTrack> {
        val array = json.optJSONObject("feed")?.optJSONArray("results") ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val title = item.optString("name")
                val artist = item.optJSONObject("artist")?.optString("name").orEmpty()
                val link = item.optJSONArray("genres")
                val artwork = item.optString("artworkUrl100").replace("100x100", "600x600")
                val trackUrl = item.optString("url")
                if (title.isBlank() || artist.isBlank()) continue
                add(OnlineTrack(
                    id = "apple-chart:" + trackUrl.hashCode(),
                    title = title,
                    artist = artist,
                    artwork = artwork,
                    durationSeconds = 0,
                    source = "Apple Charts ID",
                    streamUrl = "",
                    streamType = "catalog",
                    externalUrl = trackUrl
                ))
            }
        }
    }

    private fun deduplicate(items: List<OnlineTrack>): List<OnlineTrack> {
        val seen = HashSet<String>()
        return items.filter { track ->
            val key = (track.title.trim().lowercase() + "|" + track.artist.trim().lowercase())
                .replace(Regex("[^\\p{L}\\p{N}|]"), "")
            key.isNotBlank() && seen.add(key)
        }
    }
}
