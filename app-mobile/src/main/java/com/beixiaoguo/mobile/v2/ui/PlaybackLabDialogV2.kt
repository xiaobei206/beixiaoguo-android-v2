package com.beixiaoguo.mobile.v2.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beixiaoguo.domain.v2.LibraryPlaybackSettingsV2
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

private val LabGoldV2 = Color(0xFFE1BF72)
private val LabBackgroundV2 = Color(0xFF101010)
private val LabPanelV2 = Color(0xFF1B1B1B)
private val LabTextV2 = Color(0xFFF4F0E7)
private val LabMutedV2 = Color(0xFFB7B7B7)

@Composable
internal fun PlaybackLabDialogV2(
    settings: LibraryPlaybackSettingsV2,
    runtimeStatus: String,
    onUpdateSettings: (LibraryPlaybackSettingsV2) -> Unit,
    onRefreshRuntimeStatus: () -> Unit,
    onDismiss: () -> Unit,
) {
    val qualityOptions = listOf(
        "" to "自动",
        "360p" to "360P",
        "480p" to "480P",
        "540p" to "540P",
        "720p" to "720P",
        "1080p" to "1080P",
        "原画" to "原画",
    )
    val currentStatus = remember(runtimeStatus) { summarizeRuntimeStatusV2(runtimeStatus) }
    val isKnownQuality = qualityOptions.any { it.first.equals(settings.preferredVariantLabel, ignoreCase = true) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.96f).padding(horizontal = 8.dp, vertical = 6.dp),
            shape = RoundedCornerShape(24.dp),
            color = LabBackgroundV2,
            contentColor = LabTextV2,
        ) {
            Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("播放实验室", color = LabGoldV2, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                        Text("CORE V2 · DUAL PLAYER POOL", color = LabMutedV2, fontSize = 10.sp)
                    }
                    TextButton(
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColors(contentColor = LabGoldV2),
                    ) { Text("关闭") }
                }
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = Color(0xFF39332A))
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text("清晰度偏好", color = LabGoldV2, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(qualityOptions, key = { it.first }) { (value, label) ->
                            FilterChip(
                                selected = settings.preferredVariantLabel.equals(value, ignoreCase = true),
                                onClick = { onUpdateSettings(settings.copy(preferredVariantLabel = value)) },
                                label = { Text(label) },
                            )
                        }
                        if (!isKnownQuality && settings.preferredVariantLabel.isNotBlank()) {
                            item(key = "custom-current-quality") {
                                FilterChip(
                                    selected = true,
                                    onClick = {},
                                    label = { Text("当前：${settings.preferredVariantLabel.take(24)}") },
                                )
                            }
                        }
                    }
                    Text(
                        "此项只设置偏好标签；最终可用清晰度由当前 Core 返回的真实档位决定。",
                        color = LabMutedV2,
                        fontSize = 11.sp,
                    )
                    HorizontalDivider(color = Color(0xFF39332A))
                    Text("播放策略", color = LabGoldV2, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("默认倍速")
                            Text("${"%.1f".format(Locale.ROOT, settings.speed)}×", color = LabGoldV2, fontSize = 12.sp)
                        }
                        Text("${"%.1f".format(Locale.ROOT, settings.speed.coerceIn(0.5f, 5f))}×", color = LabTextV2)
                    }
                    Slider(
                        value = settings.speed.coerceIn(0.5f, 5f),
                        onValueChange = { value -> onUpdateSettings(settings.copy(speed = kotlin.math.round(value * 10f) / 10f)) },
                        valueRange = 0.5f..5.0f,
                        steps = 44,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("自动连播")
                            Text("播放到结尾后自动衔接下一集", fontSize = 11.sp, color = LabMutedV2)
                        }
                        Switch(checked = settings.autoplay, onCheckedChange = { value -> onUpdateSettings(settings.copy(autoplay = value)) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("自动连播时隐藏控制栏")
                            Text("下一集开始时减少界面打扰", fontSize = 11.sp, color = LabMutedV2)
                        }
                        Switch(checked = settings.suppressControlsOnAutoNext, onCheckedChange = { value -> onUpdateSettings(settings.copy(suppressControlsOnAutoNext = value)) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("弹幕", modifier = Modifier.weight(1f))
                        Switch(checked = settings.danmakuEnabled, onCheckedChange = { value -> onUpdateSettings(settings.copy(danmakuEnabled = value)) })
                    }
                    HorizontalDivider(color = Color(0xFF39332A))
                    Text("双槽播放状态（只读）", color = LabGoldV2, fontWeight = FontWeight.SemiBold)
                    RuntimeStatusCardV2("双槽状态", currentStatus.first)
                    RuntimeStatusCardV2("Core 代理状态", currentStatus.second)
                    TextButton(onClick = onRefreshRuntimeStatus, colors = ButtonDefaults.textButtonColors(contentColor = LabGoldV2)) {
                        Text("刷新实时状态")
                    }
                }
                HorizontalDivider(color = Color(0xFF39332A))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = LabGoldV2)) { Text("完成") }
                }
            }
        }
    }
}

@Composable
private fun RuntimeStatusCardV2(title: String, detail: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = LabPanelV2,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Color(0xFF39332A)),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = LabGoldV2, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            Text(detail, color = LabMutedV2, fontSize = 11.sp)
        }
    }
}

private fun summarizeRuntimeStatusV2(raw: String): Pair<String, String> {
    val root = runCatching { JSONObject(raw) }.getOrNull()
        ?: return "暂无可解析的双槽状态" to "暂无可解析的代理状态"
    val playerLines = mutableListOf<String>()
    val proxyLines = mutableListOf<String>()
    val secretMarkers = listOf("token", "cookie", "secret", "password", "authorization", "header", "url", "key", "raw", "body", "payload")

    fun visit(value: Any?, path: String, depth: Int) {
        if (depth > 4 || playerLines.size + proxyLines.size >= 24 || value == null || value == JSONObject.NULL) return
        when (value) {
            is JSONObject -> {
                val iterator = value.keys()
                while (iterator.hasNext() && playerLines.size + proxyLines.size < 24) {
                    val key = iterator.next()
                    if (secretMarkers.any { key.contains(it, ignoreCase = true) }) continue
                    val child = value.opt(key)
                    val childPath = if (path.isBlank()) key else path + "." + key
                    if (child is JSONObject || child is JSONArray) {
                        visit(child, childPath, depth + 1)
                    } else {
                        val label = childPath.take(48)
                        val textValue = child?.toString()?.take(90).orEmpty()
                        val lower = childPath.lowercase()
                        when {
                            listOf("proxy", "stream", "range", "cache", "registered", "hit", "byte").any { lower.contains(it) } ->
                                proxyLines += label + ": " + textValue
                            listOf("player", "pool", "slot", "active", "warm", "playing", "state", "status", "episode", "speed").any { lower.contains(it) } ->
                                playerLines += label + ": " + textValue
                        }
                    }
                }
            }
            is JSONArray -> {
                for (index in 0 until minOf(value.length(), 12)) {
                    visit(value.opt(index), path + "[" + index + "]", depth + 1)
                }
            }
        }
    }

    visit(root, "", 0)
    val playerStatus = playerLines.take(8).joinToString(" · ").ifBlank { "Core V2 暂无双槽字段" }
    val proxyStatus = proxyLines.take(8).joinToString(" · ").ifBlank { "Core V2 暂无代理统计字段" }
    return playerStatus to proxyStatus
}
