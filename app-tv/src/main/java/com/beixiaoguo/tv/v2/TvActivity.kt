package com.beixiaoguo.tv.v2

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.os.Build
import com.beixiaoguo.player.v2.LanHandoffNetworkV2
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class TvActivity : ComponentActivity() {
    private var tvViewModel: TvViewModel? = null
    private var handoffNetwork by mutableStateOf<LanHandoffNetworkV2?>(null)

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
        setContent { TvScreen(viewModel, handoffNetwork) }
    }

    override fun onStart() {
        super.onStart()
        tvViewModel?.onAppReturnedToForeground()
        if (handoffNetwork != null) return
        val vm = tvViewModel ?: return
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "unknown"
        val network = LanHandoffNetworkV2(
            context = this,
            advertisedServiceType = LanHandoffNetworkV2.TV_SERVICE_TYPE,
            discoveredServiceTypes = setOf(
                LanHandoffNetworkV2.PHONE_SERVICE_TYPE,
                LanHandoffNetworkV2.DIAGNOSTIC_SERVICE_TYPE,
            ),
            displayName = Build.MODEL.take(60),
            deviceType = "tv",
            appVersion = version,
        )
        handoffNetwork = network
        network.start { request -> vm.acceptHandoff(request) }
    }

    override fun onStop() {
        val changingConfig = isChangingConfigurations
        val currentNetwork = handoffNetwork
        handoffNetwork = null
        currentNetwork?.close()
        super.onStop()
        if (!changingConfig) {
            val app = application as BeixiaoguoTvApp
            val vm = tvViewModel
            if (vm != null) vm.flushLibraryForBackground()
            else lifecycleScope.launch(Dispatchers.IO) { runCatching { app.flushLibrary() } }
        }
    }
}
