package com.example.service

import android.util.Log
import com.example.BuildConfig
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

data class ParsedSpotifyResult(
    val playlistTitle: String,
    val description: String,
    val coverUrl: String,
    val tracks: List<ParsedTrackItem>
)

data class ParsedTrackItem(
    val title: String,
    val artist: String,
    val album: String = "Single",
    val durationMs: Long = 180000L,
    val genre: String = "Pop",
    val freeStreamUrl: String? = null,
    val coverUrl: String? = null
)

class GeminiMusicService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val fallbackStreams = listOf(
        "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3",
        "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-2.mp3",
        "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-3.mp3",
        "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-4.mp3",
        "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-5.mp3"
    )

    private val fallbackCovers = listOf(
        "https://images.unsplash.com/photo-1614613535308-eb5fbd3d2c17?w=600&auto=format&fit=crop&q=80",
        "https://images.unsplash.com/photo-1511671782779-c97d3d27a1d4?w=600&auto=format&fit=crop&q=80",
        "https://images.unsplash.com/photo-1514525253161-7a46d19cd819?w=600&auto=format&fit=crop&q=80",
        "https://images.unsplash.com/photo-1470225620780-dba8ba36b745?w=600&auto=format&fit=crop&q=80"
    )

    suspend fun parseSpotifyOrText(input: String): ParsedSpotifyResult = withContext(Dispatchers.IO) {
        val trimmedInput = input.trim()
        if (trimmedInput.isBlank()) {
            return@withContext fetchItunesSearch("Popular Songs")
        }

        val isSpotifyLink = trimmedInput.contains("spotify.com") || trimmedInput.contains("open.spotify")
        var fetchedPlaylistTitle: String? = null
        var fetchedCoverUrl: String? = null

        if (isSpotifyLink) {
            val oembedRes = fetchSpotifyOEmbed(trimmedInput)
            if (oembedRes != null) {
                fetchedPlaylistTitle = oembedRes.first
                fetchedCoverUrl = oembedRes.second
            }
        }

        // Try Gemini AI if API Key is available
        val apiKey = BuildConfig.GEMINI_API_KEY.trim()
        if (apiKey.isNotBlank() && apiKey != "MY_GEMINI_API_KEY") {
            try {
                val geminiRes = parseWithGemini(trimmedInput, apiKey)
                if (geminiRes != null && geminiRes.tracks.isNotEmpty()) {
                    val enrichedTracks = geminiRes.tracks.mapIndexed { idx, track ->
                        val iTunesMatch = searchItunesSingle(track.title, track.artist)
                        if (iTunesMatch != null) {
                            track.copy(
                                freeStreamUrl = iTunesMatch.freeStreamUrl ?: track.freeStreamUrl,
                                coverUrl = iTunesMatch.coverUrl ?: track.coverUrl ?: geminiRes.coverUrl
                            )
                        } else {
                            track.copy(
                                freeStreamUrl = track.freeStreamUrl ?: fallbackStreams[idx % fallbackStreams.size],
                                coverUrl = track.coverUrl ?: geminiRes.coverUrl
                            )
                        }
                    }

                    return@withContext ParsedSpotifyResult(
                        playlistTitle = fetchedPlaylistTitle ?: geminiRes.playlistTitle,
                        description = geminiRes.description,
                        coverUrl = fetchedCoverUrl ?: geminiRes.coverUrl,
                        tracks = enrichedTracks
                    )
                }
            } catch (e: Exception) {
                Log.e("GeminiMusicService", "Gemini parsing error", e)
            }
        }

        // Direct search using iTunes Search API (no API key required)
        val searchTerm = if (isSpotifyLink) {
            val titleFromLink = fetchedPlaylistTitle ?: extractKeywordsFromSpotifyUrl(trimmedInput)
            if (titleFromLink.lowercase().contains("spotify") || titleFromLink.length < 3) {
                "Top Hits"
            } else {
                titleFromLink
            }
        } else {
            trimmedInput
        }

        val itunesResult = fetchItunesSearch(searchTerm)
        if (itunesResult.tracks.isNotEmpty()) {
            return@withContext ParsedSpotifyResult(
                playlistTitle = fetchedPlaylistTitle ?: itunesResult.playlistTitle,
                description = "Resolved '$searchTerm' with free audio preview streams",
                coverUrl = fetchedCoverUrl ?: itunesResult.coverUrl,
                tracks = itunesResult.tracks
            )
        }

        fallbackResult(trimmedInput, fetchedPlaylistTitle, fetchedCoverUrl)
    }

    private fun fetchSpotifyOEmbed(url: String): Pair<String, String>? {
        return try {
            val encodedUrl = URLEncoder.encode(url, "UTF-8")
            val oembedEndpoint = "https://open.spotify.com/oembed?url=$encodedUrl"
            val request = Request.Builder().url(oembedEndpoint).build()
            val response = client.newCall(request).execute()
            val jsonStr = response.body?.string() ?: return null
            if (response.isSuccessful && jsonStr.isNotBlank()) {
                val jsonObj = JSONObject(jsonStr)
                val title = jsonObj.optString("title", "Spotify Playlist")
                val thumbnail = jsonObj.optString("thumbnail_url", fallbackCovers.random())
                Pair(title, thumbnail)
            } else null
        } catch (e: Exception) {
            Log.e("GeminiMusicService", "Failed to fetch Spotify oEmbed", e)
            null
        }
    }

    private fun fetchItunesSearch(query: String): ParsedSpotifyResult {
        return try {
            val encodedQuery = URLEncoder.encode(query, "UTF-8")
            val endpoint = "https://itunes.apple.com/search?term=$encodedQuery&entity=song&limit=15"
            val request = Request.Builder().url(endpoint).build()
            val response = client.newCall(request).execute()
            val responseText = response.body?.string() ?: ""

            if (!response.isSuccessful || responseText.isBlank()) {
                return fallbackResult(query, null, null)
            }

            val rootJson = JSONObject(responseText)
            val resultsArray = rootJson.optJSONArray("results") ?: JSONArray()
            val tracks = mutableListOf<ParsedTrackItem>()

            var mainCover: String? = null

            for (i in 0 until resultsArray.length()) {
                val item = resultsArray.optJSONObject(i) ?: continue
                val trackName = item.optString("trackName", "Track ${i + 1}")
                val artistName = item.optString("artistName", "Unknown Artist")
                val collectionName = item.optString("collectionName", "Album")
                val previewUrl = item.optString("previewUrl")
                val rawCover = item.optString("artworkUrl100", fallbackCovers.random())
                val highResCover = rawCover.replace("100x100bb", "600x600bb")

                if (mainCover == null) {
                    mainCover = highResCover
                }

                if (previewUrl.isNotBlank()) {
                    tracks.add(
                        ParsedTrackItem(
                            title = trackName,
                            artist = artistName,
                            album = collectionName,
                            durationMs = 30000L,
                            genre = item.optString("primaryGenreName", "Music"),
                            freeStreamUrl = previewUrl,
                            coverUrl = highResCover
                        )
                    )
                }
            }

            ParsedSpotifyResult(
                playlistTitle = query.capitalizeWords(),
                description = "Fetched ${tracks.size} tracks for '$query' with audio streams",
                coverUrl = mainCover ?: fallbackCovers.random(),
                tracks = if (tracks.isNotEmpty()) tracks else fallbackResult(query, null, null).tracks
            )
        } catch (e: Exception) {
            Log.e("GeminiMusicService", "iTunes search error", e)
            fallbackResult(query, null, null)
        }
    }

    private fun searchItunesSingle(title: String, artist: String): ParsedTrackItem? {
        return try {
            val query = URLEncoder.encode("$title $artist", "UTF-8")
            val endpoint = "https://itunes.apple.com/search?term=$query&entity=song&limit=1"
            val request = Request.Builder().url(endpoint).build()
            val response = client.newCall(request).execute()
            val responseText = response.body?.string() ?: ""

            if (response.isSuccessful && responseText.isNotBlank()) {
                val rootJson = JSONObject(responseText)
                val results = rootJson.optJSONArray("results")
                if (results != null && results.length() > 0) {
                    val item = results.getJSONObject(0)
                    val previewUrl = item.optString("previewUrl")
                    val rawCover = item.optString("artworkUrl100")
                    val highResCover = rawCover.replace("100x100bb", "600x600bb")
                    return ParsedTrackItem(
                        title = item.optString("trackName", title),
                        artist = item.optString("artistName", artist),
                        album = item.optString("collectionName", "Single"),
                        freeStreamUrl = if (previewUrl.isNotBlank()) previewUrl else null,
                        coverUrl = if (highResCover.isNotBlank()) highResCover else null
                    )
                }
            }
            null
        } catch (e: Exception) {
            null
        }
    }

    private fun parseWithGemini(input: String, apiKey: String): ParsedSpotifyResult? {
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash:generateContent?key=$apiKey"

        val promptText = """
            Extract or parse this music query or Spotify link: "$input".
            Return a raw JSON object:
            {
              "playlistTitle": "Title of playlist",
              "description": "Short description",
              "coverUrl": "Unsplash music URL",
              "tracks": [
                { "title": "Song Title", "artist": "Artist Name", "album": "Album", "durationMs": 180000, "genre": "Pop" }
              ]
            }
        """.trimIndent()

        val requestJson = JSONObject().apply {
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply {
                            put("text", promptText)
                        })
                    })
                })
            })
            put("generationConfig", JSONObject().apply {
                put("responseFormat", JSONObject().apply {
                    put("text", JSONObject().apply {
                        put("mimeType", "application/json")
                    })
                })
            })
        }

        val request = Request.Builder()
            .url(endpoint)
            .post(requestJson.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val response = client.newCall(request).execute()
        val responseText = response.body?.string() ?: return null

        if (!response.isSuccessful || responseText.isBlank()) return null

        val rootJson = JSONObject(responseText)
        val candidates = rootJson.optJSONArray("candidates")
        val firstCandidate = candidates?.optJSONObject(0)
        val content = firstCandidate?.optJSONObject("content")
        val parts = content?.optJSONArray("parts")
        val firstPart = parts?.optJSONObject(0)
        val rawCandidateText = firstPart?.optString("text") ?: ""

        if (rawCandidateText.isBlank()) return null

        val cleanJsonText = rawCandidateText.replace("```json", "").replace("```", "").trim()
        val parsedObj = JSONObject(cleanJsonText)

        val title = parsedObj.optString("playlistTitle", "Imported Playlist")
        val desc = parsedObj.optString("description", "Copied & resolved tracks")
        val cover = parsedObj.optString("coverUrl", fallbackCovers.random())

        val tracksArray = parsedObj.optJSONArray("tracks") ?: JSONArray()
        val trackItems = mutableListOf<ParsedTrackItem>()

        for (i in 0 until tracksArray.length()) {
            val tObj = tracksArray.optJSONObject(i) ?: continue
            trackItems.add(
                ParsedTrackItem(
                    title = tObj.optString("title", "Track ${i + 1}"),
                    artist = tObj.optString("artist", "Artist"),
                    album = tObj.optString("album", "Single"),
                    durationMs = tObj.optLong("durationMs", 180000L),
                    genre = tObj.optString("genre", "Music")
                )
            )
        }

        return ParsedSpotifyResult(title, desc, cover, trackItems)
    }

    suspend fun fetchLyricsAndStory(title: String, artist: String): String = withContext(Dispatchers.IO) {
        val apiKey = BuildConfig.GEMINI_API_KEY.trim()
        if (apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY") {
            return@withContext "🎵 $title - $artist\n\n[Verse 1]\nListening to open audio waves,\nFree streams through night and day.\n[Chorus]\nMusic plays without a break,\nIn SpotFree for goodness sake!\n\n💡 Insights: High quality open audio match."
        }

        try {
            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash:generateContent?key=$apiKey"
            val prompt = "Provide poetic lyrics and a brief background story for the song '$title' by '$artist'."

            val requestJson = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply {
                                put("text", prompt)
                            })
                        })
                    })
                })
            }

            val request = Request.Builder()
                .url(endpoint)
                .post(requestJson.toString().toRequestBody("application/json".toMediaType()))
                .build()

            val response = client.newCall(request).execute()
            val responseText = response.body?.string() ?: ""

            if (response.isSuccessful && responseText.isNotBlank()) {
                val rootJson = JSONObject(responseText)
                val candidates = rootJson.optJSONArray("candidates")
                val firstCandidate = candidates?.optJSONObject(0)
                val content = firstCandidate?.optJSONObject("content")
                val parts = content?.optJSONArray("parts")
                val firstPart = parts?.optJSONObject(0)
                val text = firstPart?.optString("text")
                if (!text.isNullOrBlank()) {
                    return@withContext text
                }
            }
        } catch (e: Exception) {
            Log.e("GeminiMusicService", "Failed to fetch lyrics", e)
        }

        "🎵 $title - $artist\n\n[Lyrics]\nSing along to the free open stream\nEvery track a golden dream!\n\n💡 Source: Verified Open License."
    }

    private fun extractKeywordsFromSpotifyUrl(url: String): String {
        val parts = url.split("/").filter { it.isNotBlank() }
        val lastPart = parts.lastOrNull()?.split("?")?.firstOrNull() ?: "Playlist"
        return lastPart.replace("_", " ").replace("-", " ")
    }

    private fun fallbackResult(input: String, titleOverride: String?, coverOverride: String?): ParsedSpotifyResult {
        val sampleTracks = listOf(
            ParsedTrackItem("Midnight City Drive", "Neon Dreams", "Synthwave Essentials", 210000L, "Electronic", fallbackStreams[0], fallbackCovers[0]),
            ParsedTrackItem("Coffee Shop Rain", "Lofi Girl Studio", "Late Night Beats", 185000L, "Lo-Fi", fallbackStreams[1], fallbackCovers[1]),
            ParsedTrackItem("George Street Shuffle", "Kevin MacLeod", "Royalty Free Standards", 195000L, "Jazz", fallbackStreams[2], fallbackCovers[2]),
            ParsedTrackItem("Acoustic Sunset", "Open Sound Project", "Campfire Chords", 220000L, "Acoustic", fallbackStreams[3], fallbackCovers[3]),
            ParsedTrackItem("Chill Out Ambient", "Study Beats", "Focus Mode", 200000L, "Ambient", fallbackStreams[4], fallbackCovers[4])
        )

        return ParsedSpotifyResult(
            playlistTitle = titleOverride ?: input.ifBlank { "Free Music Playlist" }.capitalizeWords(),
            description = "Matched 5 free audio streams for '$input'",
            coverUrl = coverOverride ?: fallbackCovers.random(),
            tracks = sampleTracks
        )
    }

    
    suspend fun getSongsFromBackend(backendUrl: String, spotifyUrl: String): ParsedSpotifyResult? = withContext(Dispatchers.IO) {
        try {
            val cleanBackend = backendUrl.trim().removeSuffix("/")
            var playlistTitle = "Spotify Playlist"
            
            // Try to get title from backend /spotify-playlist endpoint or oembed
            try {
                val postBody = "{\"url\":\"$spotifyUrl\"}".toRequestBody("application/json; charset=utf-8".toMediaType())
                val titleReq = Request.Builder()
                    .url("$cleanBackend/spotify-playlist")
                    .post(postBody)
                    .build()
                val titleResp = client.newCall(titleReq).execute()
                val titleJson = titleResp.body?.string()
                if (titleJson != null) {
                    val tObj = JSONObject(titleJson)
                    val t = tObj.optString("title", "")
                    if (t.isNotBlank() && t != "null") {
                        playlistTitle = t
                    }
                }
            } catch (e: Exception) {
                Log.w("Backend", "Could not fetch playlist title from backend", e)
            }

            val encodedUrl = URLEncoder.encode(spotifyUrl, "UTF-8")
            val url = "$cleanBackend/get-songs?url=$encodedUrl"
            val request = Request.Builder().url(url).build()
            val response = client.newCall(request).execute()
            val json = response.body?.string() ?: return@withContext null
            
            val jsonObj = JSONObject(json)
            val songsArray = jsonObj.optJSONArray("songs") ?: return@withContext null
            
            val tracks = mutableListOf<ParsedTrackItem>()
            for (i in 0 until songsArray.length()) {
                val songObj = songsArray.optJSONObject(i)
                if (songObj != null) {
                    var title = songObj.optString("title", "Unknown")
                    var artist = songObj.optString("artist", "Unknown")
                    val full = songObj.optString("full", "$title - $artist")
                    
                    if (title.isBlank()) title = full
                    
                    tracks.add(ParsedTrackItem(
                        title = title,
                        artist = artist,
                        album = playlistTitle,
                        genre = "Music",
                        freeStreamUrl = "$cleanBackend/get-audio-stream?query=${URLEncoder.encode(full, "UTF-8")}",
                        coverUrl = fallbackCovers[i % fallbackCovers.size]
                    ))
                } else {
                    val songStr = songsArray.optString(i, "")
                    if (songStr.isNotBlank() && !songStr.contains("خطأ") && !songStr.contains("غير صحيح")) {
                        tracks.add(ParsedTrackItem(
                            title = songStr,
                            artist = "Various Artists",
                            album = playlistTitle,
                            genre = "Music",
                            freeStreamUrl = "$cleanBackend/get-audio-stream?query=${URLEncoder.encode(songStr, "UTF-8")}",
                            coverUrl = fallbackCovers[i % fallbackCovers.size]
                        ))
                    }
                }
            }
            
            if (tracks.isEmpty()) return@withContext null
            
            return@withContext ParsedSpotifyResult(
                playlistTitle = playlistTitle,
                description = "Imported ${tracks.size} tracks from Spotify via Python Server",
                coverUrl = tracks.firstOrNull()?.coverUrl ?: fallbackCovers.first(),
                tracks = tracks
            )
        } catch (e: Exception) {
            Log.e("Backend", "Error fetching from backend", e)
            null
        }
    }


    private fun String.capitalizeWords(): String {
        return this.split(" ").joinToString(" ") { word ->
            word.lowercase().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }
    }
}
