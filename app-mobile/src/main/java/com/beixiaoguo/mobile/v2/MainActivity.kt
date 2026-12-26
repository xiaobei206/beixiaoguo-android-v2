package com.beixiaoguo.mobile.v2

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider

class MainActivity : ComponentActivity() {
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
        val feedFactory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                if (modelClass.isAssignableFrom(FeedViewModel::class.java)) {
                    return FeedViewModel(app.catalog, playerViewModel) as T
                }
                throw IllegalArgumentException("Unknown feed ViewModel: " + modelClass.name)
            }
        }
        val feedViewModel = ViewModelProvider(this, feedFactory)[FeedViewModel::class.java]
        setContent { MaterialTheme { FeedScreen(feedViewModel) } }
    }
}
