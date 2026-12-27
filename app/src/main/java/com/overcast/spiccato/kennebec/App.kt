package com.overcast.spiccato.kennebec

import android.app.Application
import androidx.annotation.VisibleForTesting

class App : Application() {

    lateinit var container: AppContainer
        @VisibleForTesting set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) container.artwork.trim()
    }
}
