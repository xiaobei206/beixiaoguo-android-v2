package com.beixiaoguo.mobile.v2.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beixiaoguo.domain.v2.LibraryPlaybackSettingsV2
import java.util.Locale

@Composable
internal fun PlaybackLabDialogV2(
    settings: LibraryPlaybackSettingsV2,
    runtimeStatus: String,
    onUpdateSettings: (LibraryPlaybackSettingsV2) -> Unit,
    onRefreshRuntimeStatus: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("播放实验室", color = Color(0xFFE1BF72), fontWeight = FontWeight.Bold)
                Text("CORE V2 · DUAL PLAYER POOL", color = Color(0xFFE1BF72), fontSize = 10.sp)
            }
        },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("默认倍速：${"%.1f".format(Locale.ROOT, settings.speed)}×", color = MaterialTheme.colorScheme.onSurface)
                Slider(
                    value = settings.speed.coerceIn(0.5f, 5f),
                    onValueChange = { value -> onUpdateSettings(settings.copy(speed = kotlin.math.round(value * 10f) / 10f)) },
                    valueRange = 0.5f..5.0f,
                    steps = 44,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("自动连播")
                        Text("播放到结尾后自动衔接下一集", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = settings.autoplay, onCheckedChange = { value -> onUpdateSettings(settings.copy(autoplay = value)) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("自动连播时隐藏控制栏")
                        Text("下一集开始时减少界面打扰", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = settings.suppressControlsOnAutoNext, onCheckedChange = { value -> onUpdateSettings(settings.copy(suppressControlsOnAutoNext = value)) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("弹幕", modifier = Modifier.weight(1f))
                    Switch(checked = settings.danmakuEnabled, onCheckedChange = { value -> onUpdateSettings(settings.copy(danmakuEnabled = value)) })
                }
                OutlinedTextField(
                    value = settings.preferredVariantLabel,
                    onValueChange = { value -> onUpdateSettings(settings.copy(preferredVariantLabel = value)) },
                    label = { Text("清晰度偏好（留空为自动）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("下方是 Core V2 当前诊断快照；不会创建 Kotlin 二次字节缓存或 SimpleCache。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(runtimeStatus.take(2400), modifier = Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState()), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = onRefreshRuntimeStatus) { Text("刷新实时状态") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } },
    )
}
