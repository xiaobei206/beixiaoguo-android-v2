package com.beixiaoguo.tv.v2

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class TvActivity : ComponentActivity() {
    private var tvViewModel: TvViewModel? = null

    @Suppress("UNCHECKED_CAST")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as BeixiaoguoTvApp
        val factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                if (modelClass.isAssignableFrom(TvViewModel::class.java)) {
                    return TvViewModel(
                        app.catalog,
                        app.coreGateway,
                        app.playbackOrchestrator,
                        app.playerPool,
                        app.libraryStore,
                        app::awaitLibraryReady,
                    ) as T
                }
                throw IllegalArgumentException("Unknown TV ViewModel: " + modelClass.name)
            }
        }
        val viewModel = ViewModelProvider(this, factory)[TvViewModel::class.java]
        tvViewModel = viewModel
        setContent { TvScreen(viewModel) }
    }

    override fun onStop() {
        super.onStop()
        val app = application as BeixiaoguoTvApp
        val vm = tvViewModel
        if (vm != null) vm.flushLibraryForBackground()
        else lifecycleScope.launch(Dispatchers.IO) { runCatching { app.flushLibrary() } }
    }
}
