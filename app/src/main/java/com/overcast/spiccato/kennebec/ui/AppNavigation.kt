package com.overcast.spiccato.kennebec.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.overcast.spiccato.kennebec.R
import com.overcast.spiccato.kennebec.ui.library.LibraryScreen
import com.overcast.spiccato.kennebec.ui.player.PlayerScreen
import com.overcast.spiccato.kennebec.ui.theme.ArtworkTheme
import kotlinx.coroutines.flow.MutableStateFlow

private const val LIBRARY = "library"
private const val PLAYER = "player"

@Composable
fun AppNavigation(viewModel: AppViewModel, openPlayer: MutableStateFlow<Boolean>) {
    val navController = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current

    val openRequested by openPlayer.collectAsStateWithLifecycle()
    LaunchedEffect(openRequested) {
        if (!openRequested) return@LaunchedEffect
        navController.navigate(PLAYER) { launchSingleTop = true }
        openPlayer.value = false
    }
    LaunchedEffect(viewModel) {
        viewModel.player.skippedTracks.collect { title ->
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(resources.getString(R.string.track_skipped, title))
        }
    }

    NavHost(navController, startDestination = LIBRARY) {
        composable(
            LIBRARY,
            enterTransition = { fadeIn(tween(200)) },
            exitTransition = { fadeOut(tween(200)) },
        ) {
            LibraryScreen(
                viewModel = viewModel,
                snackbar = snackbar,
                onOpenPlayer = { navController.navigate(PLAYER) { launchSingleTop = true } },
            )
        }
        composable(
            PLAYER,
            enterTransition = { slideInVertically(tween(300)) { it / 8 } + fadeIn(tween(200)) },
            exitTransition = { slideOutVertically(tween(250)) { it / 8 } + fadeOut(tween(200)) },
        ) {
            val seed by viewModel.artworkSeed.collectAsStateWithLifecycle()
            ArtworkTheme(seed) {
                PlayerScreen(
                    viewModel = viewModel,
                    snackbar = snackbar,
                    onClose = { navController.popBackStack(LIBRARY, inclusive = false) },
                )
            }
        }
    }
}
