package com.overcast.spiccato.kennebec.ui

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.overcast.spiccato.kennebec.App
import com.overcast.spiccato.kennebec.AppContainer
import com.overcast.spiccato.kennebec.artwork.ArtworkSeed
import com.overcast.spiccato.kennebec.data.LibraryState
import com.overcast.spiccato.kennebec.lyrics.LyricsResult
import com.overcast.spiccato.kennebec.playback.PlayerConnection
import com.overcast.spiccato.kennebec.playback.PlayerState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
sealed interface LyricsUiState {
    data object Loading : LyricsUiState

    @Immutable
    data class Loaded(val trackId: Long, val result: LyricsResult) : LyricsUiState
}

/** Screen state shared by the library, mini player and player screen. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModel(private val container: AppContainer) : ViewModel() {

    val player: PlayerConnection = container.player
    val library: StateFlow<LibraryState> = container.library.state
    val playerState: StateFlow<PlayerState> = player.state

    /** Null when nothing plays or the cover is missing; the app's own colours apply then. */
    val artworkSeed: StateFlow<ArtworkSeed?> = playerState
        .map { it.track?.artwork }
        .distinctUntilChanged()
        .mapLatest { key -> key?.let { container.palette.seed(it) } }
        .stateIn(viewModelScope, WhileVisible, null)

    private val _lyricsVisible = MutableStateFlow(false)
    val lyricsVisible: StateFlow<Boolean> = _lyricsVisible.asStateFlow()

    /** Bumped after a folder is granted, to look again. */
    private val lyricsAttempt = MutableStateFlow(0)

    /** Only does work while the lyrics panel is open. */
    val lyrics: StateFlow<LyricsUiState> = combine(
        playerState.map { it.track?.trackId }.distinctUntilChanged(),
        _lyricsVisible,
        lyricsAttempt,
    ) { trackId, visible, _ -> if (visible) trackId else null }
        .transformLatest { trackId ->
            emit(LyricsUiState.Loading)
            if (trackId != null) {
                val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, trackId)
                emit(LyricsUiState.Loaded(trackId, container.lyrics.load(uri)))
            }
        }
        .stateIn(viewModelScope, WhileVisible, LyricsUiState.Loading)

    fun toggleLyrics() = _lyricsVisible.update { !it }

    /** Returns false if the folder can't be used. */
    fun grantLyricsFolder(treeUri: Uri): Boolean =
        container.lyrics.grantFolder(treeUri).also { if (it) lyricsAttempt.update { n -> n + 1 } }

    fun rescan() {
        viewModelScope.launch { container.library.refresh(force = true) }
    }

    suspend fun keepLibraryFresh() = container.library.keepFresh()

    companion object {
        private val WhileVisible = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000)

        val Factory = viewModelFactory {
            initializer { AppViewModel((this[APPLICATION_KEY] as App).container) }
        }
    }
}
