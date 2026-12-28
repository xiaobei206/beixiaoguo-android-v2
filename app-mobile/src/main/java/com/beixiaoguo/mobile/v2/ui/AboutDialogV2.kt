package com.beixiaoguo.mobile.v2.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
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
            Box(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF1B1812), Color(0xFF51401D), Color(0xFF17150F))))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("贝小果 V2", color = Color(0xFFFFD98B), fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Text("让好剧，轻松一点。", color = Color.White.copy(alpha = 0.88f), fontSize = 12.sp)
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("版本：$versionName")
                Text("播放内核：Rust Core ABI v2 · DualPlayerPool")
                Text("独立包名：com.beixiaoguo.mobile.v2")
                Text("开源许可：GPL-3.0")
                TextButton(onClick = onShowLicense) { Text("查看内置 CORE-GPL-3.0.txt") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}
