package com.beixiaoguo.tv.v2

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.beixiaoguo.ffi.v2.CoreV2ClientProvider
import kotlinx.coroutines.launch

class TvActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as BeixiaoguoTvApp

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    var status by remember { mutableStateOf("Core 尚未初始化") }
                    Column(
                        modifier = Modifier.fillMaxSize().padding(32.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text("贝小果 TV V2", style = MaterialTheme.typography.headlineLarge)
                        Text("Rust Core ABI ${CoreV2ClientProvider.EXPECTED_ABI_VERSION} · M1 基座")
                        Text("TV 播放器保持单核策略；播放器与接力 UI 在后续里程碑接入。")
                        Button(onClick = {
                            lifecycleScope.launch {
                                status = "正在检查 Core…"
                                status = try {
                                    app.coreGateway.mediaProxyStatusJson()
                                    "Core 初始化成功；原生媒体代理状态接口可用。"
                                } catch (error: Exception) {
                                    "Core 初始化失败：${error.javaClass.simpleName}"
                                }
                            }
                        }) {
                            Text("检查 Core V2")
                        }
                        Text(status)
                    }
                }
            }
        }
    }
}
