import os

file2 = "./app/src/main/java/com/example/player/MusicPlayerManager.kt"
with open(file2, "r") as f:
    content2 = f.read()

# Fix 1: Unresolved references
# Ensure withContext is imported
if "import kotlinx.coroutines.withContext" not in content2:
    content2 = content2.replace("import kotlinx.coroutines.launch", "import kotlinx.coroutines.launch\nimport kotlinx.coroutines.withContext")

# Remove lines 114 to 154 and replace them
start_idx = content2.find("val rawUrl = track.audioStreamUrl.ifBlank { FALLBACK_1 }")
end_idx = content2.find("private fun playFallbackStream()")

if start_idx != -1 and end_idx != -1:
    patch = """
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
    }
"""
    content2 = content2[:start_idx] + patch.strip() + "\n\n    " + content2[end_idx:]

with open(file2, "w") as f:
    f.write(content2)

print("Fixed MPM")
