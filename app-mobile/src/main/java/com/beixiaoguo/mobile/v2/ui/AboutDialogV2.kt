package com.beixiaoguo.mobile.v2.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun AboutDialogV2(
    versionName: String,
    onDismiss: () -> Unit,
    onShowLicense: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF242019), Color(0xFF111111))))
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Box(Modifier.size(72.dp).clip(RoundedCornerShape(16.dp))) {
                    Image(
                        painter = painterResource(com.beixiaoguo.mobile.v2.R.drawable.ic_launcher_background),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Image(
                        painter = painterResource(com.beixiaoguo.mobile.v2.R.drawable.ic_launcher_foreground),
                        contentDescription = "贝小果 V2 图标",
                        modifier = Modifier.fillMaxSize().padding(6.dp),
                    )
                }
                Text("贝小果 V2", color = Color(0xFFE2C27A), fontWeight = FontWeight.Bold, fontSize = 20.sp, textAlign = TextAlign.Center)
                Text("让好剧，轻松一点。", color = Color(0xFFF4EBDD), fontSize = 12.sp, textAlign = TextAlign.Center)
                Text("RUST CORE · MEDIA3 EXOPLAYER", color = Color(0xFFC9B78D), fontSize = 9.sp, textAlign = TextAlign.Center)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                AboutInfoRowV2("应用名称", "贝小果 V2")
                AboutInfoRowV2("作者", "Edison")
                AboutInfoRowV2("版本号", "$versionName (${com.beixiaoguo.mobile.v2.BuildConfig.VERSION_CODE})")
                AboutInfoRowV2("引擎版本", "beixiaoguo-core-rust-v2 · ABI v2")
                AboutInfoRowV2("应用包名", "com.beixiaoguo.mobile.v2")
                AboutInfoRowV2("开源许可", "MIT + Core GPL-3.0-only")
                Text(
                    "组合应用需同时遵守 Core V2 依赖的 GPL-3.0-only 分发义务。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 3.dp),
                )
                TextButton(onClick = onShowLicense) { Text("查看内置 CORE-GPL-3.0.txt") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

@Composable
private fun AboutInfoRowV2(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        Spacer(Modifier.weight(1f))
        Text(value, fontWeight = FontWeight.Medium, fontSize = 12.sp, textAlign = TextAlign.End)
    }
}
