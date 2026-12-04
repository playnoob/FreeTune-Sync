import os
import re

# 1. Update GeminiMusicService.kt
file1 = "./app/src/main/java/com/example/service/GeminiMusicService.kt"
with open(file1, "r") as f:
    content = f.read()

# Add getSongsFromBackend
new_method = """
    suspend fun getSongsFromBackend(backendUrl: String, spotifyUrl: String): ParsedSpotifyResult? = withContext(Dispatchers.IO) {
        try {
            val encodedUrl = URLEncoder.encode(spotifyUrl, "UTF-8")
            val url = "$backendUrl/get-songs?url=$encodedUrl"
            val request = Request.Builder().url(url).build()
            val response = client.newCall(request).execute()
            val json = response.body?.string() ?: return@withContext null
            
            val jsonObj = JSONObject(json)
            val songsArray = jsonObj.optJSONArray("songs") ?: return@withContext null
            
            val tracks = mutableListOf<ParsedTrackItem>()
            for (i in 0 until songsArray.length()) {
                val songObj = songsArray.optJSONObject(i) ?: continue
                var title = songObj.optString("title", "Unknown")
                var artist = songObj.optString("artist", "Unknown")
                val full = songObj.optString("full", "$title - $artist")
                
                // Sometimes Python returns string if error
                if (title.isBlank()) title = full
                
                tracks.add(ParsedTrackItem(
                    title = title,
                    artist = artist,
                    album = "Backend Export",
                    genre = "Music",
                    freeStreamUrl = "$backendUrl/get-audio-stream?query=${URLEncoder.encode(full, "UTF-8")}",
                    coverUrl = "https://images.unsplash.com/photo-1470225620780-dba8ba36b745?w=600&auto=format&fit=crop&q=80"
                ))
            }
            
            if (tracks.isEmpty()) return@withContext null
            
            return@withContext ParsedSpotifyResult(
                playlistTitle = "Playlist from Backend",
                description = "Fetched via custom Python server",
                coverUrl = tracks.first().coverUrl ?: "",
                tracks = tracks
            )
        } catch (e: Exception) {
            Log.e("Backend", "Error fetching from backend", e)
            null
        }
    }
"""
if "getSongsFromBackend" not in content:
    content = content.replace("private fun String.capitalizeWords()", new_method + "\n\n    private fun String.capitalizeWords()")
    with open(file1, "w") as f:
        f.write(content)


# 2. Update MusicPlayerManager.kt
file2 = "./app/src/main/java/com/example/player/MusicPlayerManager.kt"
with open(file2, "r") as f:
    content2 = f.read()

patch2 = """
        val rawUrl = track.audioStreamUrl.ifBlank { FALLBACK_1 }
        
        prepareJob = scope.launch(Dispatchers.Main) {
            try {
                val player = getOrCreateMediaPlayer()
                try { player.reset() } catch (e: Exception) { releaseMediaPlayer() }
                
                var streamUrl = rawUrl
                if (streamUrl.contains("/get-audio-stream")) {
                    streamUrl = withContext(Dispatchers.IO) {
                        try {
                            val client = okhttp3.OkHttpClient()
                            val request = okhttp3.Request.Builder().url(rawUrl).build()
                            val response = client.newCall(request).execute()
                            val json = response.body?.string()
                            if (json != null) {
                                val obj = org.json.JSONObject(json)
                                if (obj.optString("status") == "success") {
                                    return@withContext obj.optString("audio_url", rawUrl)
                                }
                            }
                            rawUrl
                        } catch(e: Exception) {
                            rawUrl
                        }
                    }
                }
                
                val url = if (streamUrl.startsWith("http://")) streamUrl.replace("http://", "https://") else streamUrl
                val activePlayer = getOrCreateMediaPlayer()
                isPrepared = false
                activePlayer.setDataSource(url)
                activePlayer.prepareAsync()
            } catch (e: Exception) {
                Log.e("MusicPlayer", "Failed to prepare stream URL: $rawUrl", e)
                playFallbackStream()
            }
        }
"""

if "if (streamUrl.contains(" not in content2:
    # Need to replace the prepareJob block in playTrack
    # find: prepareJob = scope.launch(Dispatchers.Main) { ... playFallbackStream() \n        }
    start_idx = content2.find("prepareJob = scope.launch(Dispatchers.Main) {")
    end_idx = content2.find("}", content2.find("playFallbackStream()", start_idx)) + 1
    
    if start_idx != -1 and end_idx != -1:
        content2 = content2[:start_idx] + patch2.strip() + content2[end_idx:]
        with open(file2, "w") as f:
            f.write(content2)


print("Patched service and player")
