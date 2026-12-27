package com.overcast.spiccato.kennebec.data

import android.util.Log
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Immutable
sealed interface LibraryState {
    data object PermissionRequired : LibraryState
    data object Scanning : LibraryState
    data object Empty : LibraryState
    data object Failed : LibraryState

    @Immutable
    data class Ready(val tracks: List<Track>) : LibraryState
}

/** Single source of truth for the scanned library, shared by the UI and the playback service. */
class LibraryRepository(private val source: TrackSource) {

    private val _state = MutableStateFlow<LibraryState>(LibraryState.Scanning)
    val state: StateFlow<LibraryState> = _state.asStateFlow()

    private val mutex = Mutex()
    private var scannedGeneration: Long? = null

    /** Rescans if needed. Unless [force] is set, an unchanged MediaStore generation skips the query. */
    suspend fun refresh(force: Boolean = false) = mutex.withLock {
        if (!source.hasPermission()) {
            _state.value = LibraryState.PermissionRequired
            return@withLock
        }
        val generation = source.generation()
        val settled = _state.value is LibraryState.Ready || _state.value is LibraryState.Empty
        if (!force && settled && generation != null && generation == scannedGeneration) return@withLock

        // Keep showing the previous list while rescanning; only a first load shows progress.
        if (_state.value !is LibraryState.Ready) _state.value = LibraryState.Scanning
        try {
            val tracks = source.scan()
            scannedGeneration = generation
            _state.value = if (tracks.isEmpty()) LibraryState.Empty else LibraryState.Ready(tracks)
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            _state.value = LibraryState.PermissionRequired
        } catch (e: Exception) {
            Log.e("SpiccatoScan", "MediaStore scan failed", e)
            if (_state.value !is LibraryState.Ready) _state.value = LibraryState.Failed
        }
    }

    /** Keeps the library current for as long as the caller collects; meant to run while the UI is visible. */
    @OptIn(FlowPreview::class)
    suspend fun keepFresh() {
        refresh()
        source.changes().debounce(CHANGE_DEBOUNCE_MS).collect { refresh() }
    }

    /** The scanned tracks, scanning first if necessary. Empty when the library cannot be read. */
    suspend fun tracks(): List<Track> {
        (state.value as? LibraryState.Ready)?.let { return it.tracks }
        refresh()
        return (state.value as? LibraryState.Ready)?.tracks.orEmpty()
    }

    private companion object {
        const val CHANGE_DEBOUNCE_MS = 1_000L
    }
}
