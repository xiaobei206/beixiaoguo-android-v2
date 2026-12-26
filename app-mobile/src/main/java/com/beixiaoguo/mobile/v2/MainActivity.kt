package com.beixiaoguo.mobile.v2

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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as BeixiaoguoMobileApp

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    var status by remember { mutableStateOf("Core 尚未初始化") }
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("贝小果 V2", style = MaterialTheme.typography.headlineMedium)
                        Text("独立 V2 基座 · Rust Core ABI ${CoreV2ClientProvider.EXPECTED_ABI_VERSION}")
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
