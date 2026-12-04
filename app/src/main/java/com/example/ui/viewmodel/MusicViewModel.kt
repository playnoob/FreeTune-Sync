package com.example.ui.viewmodel

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.MusicDatabase
import com.example.data.model.PlaylistEntity
import com.example.data.model.TrackEntity
import com.example.data.repository.MusicRepository
import com.example.player.MusicPlayerManager
import com.example.service.GeminiMusicService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MusicViewModel(
application: Application) : AndroidViewModel(application) {
    var backendUrl by mutableStateOf("https://grouped-obliged-rash.ngrok-free.dev")


    private val db = MusicDatabase.getInstance(application)
    private val repository = MusicRepository(
        db.playlistDao(),
        db.trackDao(),
        db.favoriteDao(),
        GeminiMusicService()
    )

    val playerManager = MusicPlayerManager(application)

    val playlists: StateFlow<List<PlaylistEntity>> = repository.allPlaylists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favoriteTracks: StateFlow<List<TrackEntity>> = repository.favoriteTracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val currentTrack = playerManager.currentTrack
    val isPlaying = playerManager.isPlaying
    val currentPositionMs = playerManager.currentPositionMs
    val durationMs = playerManager.durationMs
    val isLoadingPlayer = playerManager.isLoading
    val isShuffle = playerManager.isShuffle
    val isRepeat = playerManager.isRepeat

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _importResult = MutableStateFlow<String?>(null)
    val importResult: StateFlow<String?> = _importResult.asStateFlow()

    private val _lyricsState = MutableStateFlow<String?>(null)
    val lyricsState: StateFlow<String?> = _lyricsState.asStateFlow()

    private val _isLoadingLyrics = MutableStateFlow(false)
    val isLoadingLyrics: StateFlow<Boolean> = _isLoadingLyrics.asStateFlow()

    private val _selectedPlaylistTracks = MutableStateFlow<List<TrackEntity>>(emptyList())
    val selectedPlaylistTracks: StateFlow<List<TrackEntity>> = _selectedPlaylistTracks.asStateFlow()

    private val _selectedPlaylist = MutableStateFlow<PlaylistEntity?>(null)
    val selectedPlaylist: StateFlow<PlaylistEntity?> = _selectedPlaylist.asStateFlow()

    init {
        viewModelScope.launch {
            repository.seedInitialDataIfNeeded()
        }
    }

    fun importSpotifyPlaylist(inputUrlOrText: String) {
        if (inputUrlOrText.isBlank()) return
        viewModelScope.launch {
            _isImporting.value = true
            _importResult.value = null
            try {
                val created = repository.importSpotifyPlaylist(inputUrlOrText, backendUrl)
                _importResult.value = "Successfully copied playlist: ${created.title} with ${created.trackCount} free streams!"
                selectPlaylist(created)
            } catch (e: Exception) {
                _importResult.value = "Failed to import: ${e.localizedMessage}"
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun selectPlaylist(playlist: PlaylistEntity) {
        _selectedPlaylist.value = playlist
        viewModelScope.launch {
            repository.getTracksForPlaylist(playlist.id).collect { tracks ->
                _selectedPlaylistTracks.value = tracks
            }
        }
    }

    fun playPlaylist(playlist: PlaylistEntity, startIndex: Int = 0) {
        viewModelScope.launch {
            repository.getTracksForPlaylist(playlist.id).collect { tracks ->
                if (tracks.isNotEmpty()) {
                    playerManager.playTrackList(tracks, startIndex)
                }
            }
        }
    }

    fun playTrack(track: TrackEntity) {
        val tracksInCurrentScope = _selectedPlaylistTracks.value.ifEmpty { listOf(track) }
        val idx = tracksInCurrentScope.indexOfFirst { it.id == track.id }
        if (idx >= 0) {
            playerManager.playTrackList(tracksInCurrentScope, idx)
        } else {
            playerManager.playTrack(track)
        }
    }

    fun togglePlayPause() = playerManager.togglePlayPause()
    fun seekTo(posMs: Long) = playerManager.seekTo(posMs)
    fun playNext() = playerManager.playNext()
    fun playPrevious() = playerManager.playPrevious()
    fun toggleShuffle() = playerManager.toggleShuffle()
    fun toggleRepeat() = playerManager.toggleRepeat()

    fun toggleFavorite(track: TrackEntity) {
        viewModelScope.launch {
            repository.toggleFavoriteTrack(track)
            // Update local state if currently selected
            _selectedPlaylistTracks.value = _selectedPlaylistTracks.value.map {
                if (it.id == track.id) it.copy(isFavorite = !it.isFavorite) else it
            }
        }
    }

    fun fetchLyricsForCurrentTrack() {
        val track = currentTrack.value ?: return
        viewModelScope.launch {
            _isLoadingLyrics.value = true
            _lyricsState.value = null
            val text = repository.fetchLyricsForTrack(track.title, track.artist)
            _lyricsState.value = text
            _isLoadingLyrics.value = false
        }
    }

    fun createCustomPlaylist(title: String, desc: String) {
        if (title.isBlank()) return
        viewModelScope.launch {
            repository.createCustomPlaylist(title, desc)
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            repository.deletePlaylist(playlistId)
            if (_selectedPlaylist.value?.id == playlistId) {
                _selectedPlaylist.value = null
                _selectedPlaylistTracks.value = emptyList()
            }
        }
    }

    fun clearImportResult() {
        _importResult.value = null
    }

    override fun onCleared() {
        super.onCleared()
        playerManager.release()
    }
}
