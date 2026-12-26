package com.beixiaoguo.mobile.v2

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var playerViewModel: PlayerViewModel? = null
    private var feedViewModel: FeedViewModel? = null

    @Suppress("UNCHECKED_CAST")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as BeixiaoguoMobileApp
        val playerFactory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                if (modelClass.isAssignableFrom(PlayerViewModel::class.java)) {
                    return PlayerViewModel(app.playbackOrchestrator, app.playerPool) as T
                }
                throw IllegalArgumentException("Unknown player ViewModel: " + modelClass.name)
            }
        }
        val playerViewModel = ViewModelProvider(this, playerFactory)[PlayerViewModel::class.java]
        this.playerViewModel = playerViewModel
        val feedFactory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                if (modelClass.isAssignableFrom(FeedViewModel::class.java)) {
                    return FeedViewModel(app.catalog, playerViewModel, app.libraryStore, app::awaitLibraryReady) as T
                }
                throw IllegalArgumentException("Unknown feed ViewModel: " + modelClass.name)
            }
        }
        val feedViewModel = ViewModelProvider(this, feedFactory)[FeedViewModel::class.java]
        this.feedViewModel = feedViewModel
        setContent { MaterialTheme { FeedScreen(feedViewModel) } }
    }

    override fun onStop() {
        super.onStop()
        playerViewModel?.pauseForBackground()
        val app = application as BeixiaoguoMobileApp
        val feed = feedViewModel
        if (feed != null) feed.flushLibraryForBackground()
        else lifecycleScope.launch(Dispatchers.IO) { runCatching { app.flushLibrary() } }
    }
}
