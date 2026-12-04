package com.example.player

import android.content.Context
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.datasource.DefaultHttpDataSource
import com.example.data.model.TrackEntity
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class MusicPlayerManager(private val context: Context) {

    private var exoPlayer: ExoPlayer? = null

    private val _currentTrack = MutableStateFlow<TrackEntity?>(null)
    val currentTrack: StateFlow<TrackEntity?> = _currentTrack.asStateFlow()

    private val _queue = MutableStateFlow<List<TrackEntity>>(emptyList())
    val queue: StateFlow<List<TrackEntity>> = _queue.asStateFlow()

    private val _currentIndex = MutableStateFlow(0)
    
    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _currentPositionMs = MutableStateFlow(0L)
    val currentPositionMs: StateFlow<Long> = _currentPositionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _isShuffle = MutableStateFlow(false)
    val isShuffle: StateFlow<Boolean> = _isShuffle.asStateFlow()

    private val _isRepeat = MutableStateFlow(false)
    val isRepeat: StateFlow<Boolean> = _isRepeat.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val scope = CoroutineScope(Dispatchers.Main)
    private var updateJob: Job? = null
    private var prepareJob: Job? = null

    companion object {
        const val FALLBACK_1 = "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3"
    }

    init {
        getOrCreatePlayer()
    }

    private fun getOrCreatePlayer(): ExoPlayer {
        var player = exoPlayer
        if (player == null) {
            val dataSourceFactory = DefaultHttpDataSource.Factory()
                .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:109.0) Gecko/20100101 Firefox/114.0")
                .setAllowCrossProtocolRedirects(true)

            player = ExoPlayer.Builder(context)
                .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(dataSourceFactory))
                .build().apply {
                addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        super.onPlaybackStateChanged(playbackState)
                        when (playbackState) {
                            Player.STATE_BUFFERING -> _isLoading.value = true
                            Player.STATE_READY -> {
                                _isLoading.value = false
                                _durationMs.value = duration.coerceAtLeast(1000L)
                            }
                            Player.STATE_ENDED -> {
                                if (_isRepeat.value) {
                                    seekTo(0)
                                    play()
                                } else {
                                    playNext()
                                }
                            }
                            Player.STATE_IDLE -> _isLoading.value = false
                        }
                    }

                    override fun onIsPlayingChanged(isPlayingChanged: Boolean) {
                        super.onIsPlayingChanged(isPlayingChanged)
                        _isPlaying.value = isPlayingChanged
                        if (isPlayingChanged) {
                            startPositionTracker()
                        } else {
                            stopPositionTracker()
                        }
                    }

                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        super.onPlayerError(error)
                        Log.e("MusicPlayer", "ExoPlayer Error", error)
                        _isLoading.value = false
                        _isPlaying.value = false
                        playFallbackStream()
                    }
                })
            }
            exoPlayer = player
        }
        return player
    }

    private fun releasePlayer() {
        stopPositionTracker()
        prepareJob?.cancel()
        prepareJob = null
        try {
            exoPlayer?.release()
        } catch (e: Exception) {
            Log.e("MusicPlayer", "Error releasing player", e)
        }
        exoPlayer = null
    }

    fun playTrackList(tracks: List<TrackEntity>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        _queue.value = tracks
        val index = startIndex.coerceIn(0, tracks.lastIndex)
        _currentIndex.value = index
        playTrack(tracks[index])
    }

    fun playTrack(track: TrackEntity) {
        prepareJob?.cancel()
        _currentTrack.value = track
        _isLoading.value = true
        _isPlaying.value = false
        stopPositionTracker()

        val rawUrl = track.audioStreamUrl.ifBlank { FALLBACK_1 }
        
        prepareJob = scope.launch(Dispatchers.Main) {
            try {
                val player = getOrCreatePlayer()
                player.stop()
                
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
                
                val mediaItemBuilder = MediaItem.Builder().setUri(url)
                if (url.contains(".m3u8") || url.contains("m3u8")) {
                    mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
                }
                
                player.setMediaItem(mediaItemBuilder.build())
                player.prepare()
                player.play()

            } catch (e: Exception) {
                Log.e("MusicPlayer", "Failed to prepare stream URL: $rawUrl", e)
                playFallbackStream()
            }
        }
    }

    private fun playFallbackStream() {
        prepareJob?.cancel()
        prepareJob = scope.launch(Dispatchers.Main) {
            try {
                val player = getOrCreatePlayer()
                player.stop()
                player.setMediaItem(MediaItem.fromUri(FALLBACK_1))
                player.prepare()
                player.play()
            } catch (e: Exception) {
                Log.e("MusicPlayer", "Fallback stream preparation failed", e)
                _isLoading.value = false
                _isPlaying.value = false
            }
        }
    }

    fun togglePlayPause() {
        val player = exoPlayer ?: return
        if (_isPlaying.value) {
            player.pause()
        } else {
            if (_currentTrack.value == null && _queue.value.isNotEmpty()) {
                playTrackList(_queue.value, 0)
            } else {
                player.play()
            }
        }
    }

    fun pause() {
        if (_isPlaying.value) {
            togglePlayPause()
        }
    }

    fun play() {
        if (!_isPlaying.value) {
            togglePlayPause()
        }
    }

    fun seekTo(positionMs: Long) {
        try {
            exoPlayer?.seekTo(positionMs)
            _currentPositionMs.value = positionMs
        } catch (e: Exception) {
            Log.e("MusicPlayer", "Seek failed", e)
        }
    }

    fun playNext() {
        val q = _queue.value
        if (q.isEmpty()) return
        var nextIdx = _currentIndex.value + 1
        if (_isShuffle.value) {
            nextIdx = (0 until q.size).random()
        }
        if (nextIdx >= q.size) {
            nextIdx = 0
        }
        _currentIndex.value = nextIdx
        playTrack(q[nextIdx])
    }

    fun playPrevious() {
        val q = _queue.value
        if (q.isEmpty()) return
        if (_currentPositionMs.value > 3000) {
            seekTo(0)
            return
        }
        var prevIdx = _currentIndex.value - 1
        if (prevIdx < 0) {
            prevIdx = q.lastIndex
        }
        _currentIndex.value = prevIdx
        playTrack(q[prevIdx])
    }

    fun toggleShuffle() {
        _isShuffle.value = !_isShuffle.value
    }

    fun toggleRepeat() {
        _isRepeat.value = !_isRepeat.value
    }

    private fun startPositionTracker() {
        stopPositionTracker()
        updateJob = scope.launch {
            while (true) {
                exoPlayer?.let { player ->
                    if (player.isPlaying) {
                        _currentPositionMs.value = player.currentPosition
                    }
                }
                delay(200)
            }
        }
    }

    private fun stopPositionTracker() {
        updateJob?.cancel()
        updateJob = null
    }

    fun release() {
        releasePlayer()
    }
}
