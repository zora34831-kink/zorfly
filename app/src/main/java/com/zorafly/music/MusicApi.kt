package com.zorafly.music

import kotlinx.coroutines.Dispatchers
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

internal object MusicApi {
    private suspend fun getJson(url: String): JSONObject = withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 15000
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream.bufferedReader().use { it.readText() }
            if (code !in 200..299) error("API HTTP $code: $body")
            JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }

    suspend fun search(baseUrl: String, query: String): List<OnlineTrack> {
        val q = URLEncoder.encode(query, "UTF-8")
        return parse(getJson("${baseUrl.trimEnd('/')}/search?q=$q&country=id"))
    }

    suspend fun trending(baseUrl: String): List<OnlineTrack> =
        parse(getJson("${baseUrl.trimEnd('/')}/trending?country=id"))

    private fun parse(json: JSONObject): List<OnlineTrack> {
        if (!json.optBoolean("ok", false)) error(json.optString("error", "API tidak tersedia"))
        val array = json.optJSONArray("results") ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                add(
                    OnlineTrack(
                        id = item.optString("id"),
                        title = item.optString("title", "Unknown title"),
                        artist = item.optString("artist", "Unknown artist"),
                        artwork = item.optString("artwork"),
                        durationSeconds = item.optInt("duration"),
                        source = item.optString("source"),
                        streamUrl = item.optString("streamUrl"),
                        streamType = item.optString("streamType"),
                        externalUrl = item.optString("externalUrl")
                    )
                )
            }
        }
    }
}
