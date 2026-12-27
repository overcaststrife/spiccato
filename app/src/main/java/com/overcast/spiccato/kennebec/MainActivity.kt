package com.overcast.spiccato.kennebec

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.overcast.spiccato.kennebec.ui.AppNavigation
import com.overcast.spiccato.kennebec.ui.AppViewModel
import com.overcast.spiccato.kennebec.ui.LocalArtworkLoader
import com.overcast.spiccato.kennebec.ui.theme.SpiccatoTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: AppViewModel by viewModels { AppViewModel.Factory }

    /** Set when the media notification was tapped; cleared once the player screen is open. */
    private val openPlayer = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.keepLibraryFresh() }
        }
        setContent {
            SpiccatoTheme {
                CompositionLocalProvider(LocalArtworkLoader provides (application as App).container.artwork) {
                    AppNavigation(viewModel, openPlayer)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onStart() {
        super.onStart()
        viewModel.player.connect()
    }

    override fun onStop() {
        viewModel.player.disconnect()
        super.onStop()
    }

    private fun handle(intent: Intent) {
        if (intent.action == ACTION_OPEN_PLAYER) openPlayer.value = true
    }

    companion object {
        private const val ACTION_OPEN_PLAYER = "com.overcast.spiccato.kennebec.OPEN_PLAYER"

        fun openPlayerIntent(context: Context): Intent =
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_PLAYER)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
