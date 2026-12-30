package app.musik

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class OnlineTrack(
    val videoId: String,
    val title: String,
    val artist: String
)

data class StreamResult(val url: String, val mimeType: String)

data class LyricsResult(val synced: String?, val plain: String?)

object OnlineMusicProvider {
    private const val API_KEY = "AIzaSyC9XL3ZjWddXya6X74dJoCTL-WEYFDNX30"
    private const val BASE = "https://music.youtube.com/youtubei/v1"
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    private fun context(): JSONObject = JSONObject().put(
        "client",
        JSONObject()
            .put("clientName", "WEB_REMIX")
            .put("clientVersion", "1.20251201.01.00")
            .put("hl", "en")
            .put("gl", "IN")
    )

    private fun postJson(url: String, body: JSONObject): JSONObject {
        val request = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .header("Origin", "https://music.youtube.com")
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("Music service returned HTTP ${response.code}")
            return JSONObject(response.body?.string() ?: error("Empty response"))
        }
    }

    suspend fun searchSongs(query: String): List<OnlineTrack> = withContext(Dispatchers.IO) {
        require(query.isNotBlank()) { "Enter a song or artist name." }
        val body = JSONObject()
            .put("context", context())
            .put("query", query)
            .put("params", "EgWKAQIIAWoOEAMQBBAJEAoQBRAQEBU%3D")
        val response = postJson("$BASE/search?key=$API_KEY", body)
        val results = mutableListOf<OnlineTrack>()
        collectRenderers(response, results)
        results.distinctBy { it.videoId }.take(25)
    }

    private fun collectRenderers(value: Any?, output: MutableList<OnlineTrack>) {
        when (value) {
            is JSONObject -> {
                val renderer = value.optJSONObject("musicResponsiveListItemRenderer")
                if (renderer != null) parseTrack(renderer)?.let(output::add)
                val keys = value.keys()
                while (keys.hasNext()) collectRenderers(value.opt(keys.next()), output)
            }
            is JSONArray -> for (index in 0 until value.length()) collectRenderers(value.opt(index), output)
        }
    }

    private fun parseTrack(renderer: JSONObject): OnlineTrack? {
        val columns = renderer.optJSONArray("flexColumns") ?: return null

        fun columnText(index: Int): String? {
            val text = columns.optJSONObject(index)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text") ?: return null
            val runs = text.optJSONArray("runs") ?: return text.optString("simpleText").takeIf { it.isNotBlank() }
            return (0 until runs.length())
                .mapNotNull { runs.optJSONObject(it)?.optString("text")?.takeIf(String::isNotBlank) }
                .joinToString("")
                .takeIf { it.isNotBlank() }
        }

        fun findVideoId(value: Any?): String? = when (value) {
            is JSONObject -> {
                value.optString("videoId").takeIf { it.isNotBlank() && it != "null" }\n                    ?: value.optJSONObject("watchEndpoint")?.optString("videoId")
                    ?.takeIf { it.isNotBlank() && it != "null" }
                    ?: value.optJSONObject("watchEndpoint")
                        ?.optJSONObject("watchEndpoint")?.optString("videoId")
                        ?.takeIf { it.isNotBlank() && it != "null" }
                    ?: value.optJSONObject("playlistItemData")?.optString("videoId")
                        ?.takeIf { it.isNotBlank() && it != "null" }
                    ?: run {
                        val keys = value.keys()
                        var found: String? = null
                        while (keys.hasNext() && found == null) {
                            found = findVideoId(value.opt(keys.next()))
                        }
                        found
                    }
            }
            is JSONArray -> {
                var found: String? = null
                for (i in 0 until value.length()) {
                    if (found == null) found = findVideoId(value.opt(i))
                }
                found
            }
            else -> null
        }

        val title = columnText(0) ?: return null
        val artist = columnText(1)
            ?.replace(Regex("""\s*[•·]\s*.*$"""), "")
            ?.takeIf { it.isNotBlank() } ?: "Unknown artist"
        val videoId = findVideoId(renderer) ?: return null
        return OnlineTrack(videoId, title, artist)
    }

    suspend fun resolveStream(videoId: String): StreamResult = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("context", context())
            .put("videoId", videoId)
            .put("contentCheckOk", true)
            .put("racyCheckOk", true)
        val response = postJson("$BASE/player?key=$API_KEY", body)
        val status = response.optJSONObject("playabilityStatus")
        if (status?.optString("status") != "OK") {
            error(status?.optString("reason")?.takeIf { it.isNotBlank() }
                ?: "This track cannot be played right now.")
        }
        val formats = response.optJSONObject("streamingData")?.optJSONArray("adaptiveFormats")
            ?: error("No audio streams were returned.")
        val candidates = (0 until formats.length()).mapNotNull { formats.optJSONObject(it) }
            .filter { it.optString("mimeType").startsWith("audio/") }
            .sortedByDescending { it.optLong("bitrate", 0L) }
        val direct = candidates.firstOrNull { it.optString("url").startsWith("https://") }
            ?: error("The service returned a protected stream URL that this build cannot resolve.")
        StreamResult(direct.getString("url"), direct.optString("mimeType"))
    }

    suspend fun fetchLyrics(track: OnlineTrack): LyricsResult? =
        fetchLyrics(track.title, track.artist)

    suspend fun fetchLyrics(title: String, artist: String): LyricsResult? = withContext(Dispatchers.IO) {
        val query = URLEncoder.encode("$title $artist", "UTF-8")
        val request = Request.Builder()
            .url("https://lrclib.net/api/search?q=$query")
            .header("User-Agent", "MusikAndroid/0.4.0 (https://github.com/itzsmzz/Musik)")
            .get()
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@withContext null
            val array = JSONArray(response.body?.string() ?: "[]")
            val match = (0 until array.length())
                .mapNotNull { array.optJSONObject(it) }
                .firstOrNull {
                    it.optString("trackName").equals(title, ignoreCase = true) &&
                        it.optString("artistName").contains(artist, ignoreCase = true)
                } ?: return@withContext null
            LyricsResult(
                synced = match.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" },
                plain = match.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
            )
        }
    }
}
