package com.beixiaoguo.mobile.v2.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beixiaoguo.player.v2.DiskCacheMode
import com.beixiaoguo.player.v2.EpisodeTransitionMode
import com.beixiaoguo.player.v2.PlaybackLabConfig
import com.beixiaoguo.player.v2.PlaybackLabPreset
import com.beixiaoguo.player.v2.PlaybackLabStats
import kotlin.math.roundToInt

private val AdvancedLabGold = Color(0xFFE1BF72)
private val AdvancedLabText = Color(0xFFF4F0E7)
private val AdvancedLabMuted = Color(0xFFB7B7B7)
private val AdvancedLabPanel = Color(0xFF1B1B1B)
private val AdvancedLabDivider = Color(0xFF39332A)

/**
 * V1's advanced cache controls, adapted to the V2 Core-owned loopback stream.
 * CENC/protected streams are hard-gated to in-process RAM; disk caching is only
 * eligible for unprotected media, and every cache is bounded.
 */
@Composable
internal fun PlaybackLabControlsV2(
    config: PlaybackLabConfig,
    stats: PlaybackLabStats,
    runtimeSummary: List<Pair<String, String>>,
    onApply: (PlaybackLabConfig) -> Unit,
    onRefreshRuntimeStatus: () -> Unit,
    onClearCatalogCache: () -> Unit,
    onResetNetworkPool: () -> Unit,
    onClearPreparedResources: () -> Unit,
    onClearHomeSnapshot: () -> Unit,
) {
    var draft by remember(config) { mutableStateOf(config.normalized()) }
    var note by remember { mutableStateOf("") }
    val dirty = draft.normalized() != config.normalized()

    fun change(transform: (PlaybackLabConfig) -> PlaybackLabConfig) {
        draft = transform(draft).copy(profileId = "custom").normalized()
    }
    fun bytes(value: Long): String = when {
        value < 1024L -> "${value} B"
        value < 1024L * 1024L -> String.format(java.util.Locale.ROOT, "%.1f KiB", value / 1024.0)
        value < 1024L * 1024L * 1024L -> String.format(java.util.Locale.ROOT, "%.1f MiB", value / (1024.0 * 1024.0))
        else -> String.format(java.util.Locale.ROOT, "%.2f GiB", value / (1024.0 * 1024.0 * 1024.0))
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = AdvancedLabPanel,
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Core V2 原生播放策略", color = AdvancedLabGold, fontWeight = FontWeight.SemiBold)
            Text("一键方案", color = AdvancedLabText, fontWeight = FontWeight.Medium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PlaybackLabPreset.oneTap.forEach { preset ->
                    val presetConfig = PlaybackLabConfig.forPreset(preset).normalized()
                    val selected = draft.profileId == preset.id && !dirty
                    Surface(
                        modifier = Modifier.weight(1f).clickable {
                            draft = presetConfig
                            onApply(presetConfig)
                            note = "已应用「${preset.title}」"
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) Color(0xFF292315) else AdvancedLabPanel,
                        border = BorderStroke(1.dp, if (selected) AdvancedLabGold else AdvancedLabDivider),
                    ) {
                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(preset.title, color = AdvancedLabText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text("延时 ${presetConfig.delaySeconds}s · 预热 ${presetConfig.resourceDepth} 集",
                                color = AdvancedLabMuted, fontSize = 10.sp)
                            Text("Core Range ${presetConfig.coreRangeCacheLimitMiB} MiB / 流",
                                color = AdvancedLabGold, fontSize = 9.sp)
                        }
                    }
                }
            }
            Text(
                "正片媒体正文只通过 Core V2 代理读取；这里不再设置第二套 Kotlin RAM / Media3 闪存缓存。",
                color = AdvancedLabMuted, fontSize = 11.sp,
            )
            HorizontalDivider(color = AdvancedLabDivider)

            Text("Core V2 原生 Range 缓存", color = AdvancedLabText, fontWeight = FontWeight.Medium)
            SliderLineV2(
                title = "每路媒体流缓存上限",
                valueText = if (draft.coreRangeCacheLimitMiB == 0) "关闭" else "${draft.coreRangeCacheLimitMiB} MiB / 流",
                value = draft.coreRangeCacheLimitMiB.coerceIn(0, 8).toFloat(),
                range = 0f..8f,
                steps = 7,
                onValueChange = { raw -> change { it.copy(coreRangeCacheLimitMiB = raw.roundToInt().coerceIn(0, 8)) } },
            )
            HorizontalDivider(color = AdvancedLabDivider)
            Text("资源预解析与 Feed 预热", color = AdvancedLabText, fontWeight = FontWeight.Medium)
            SettingSwitchV2(
                title = "预解析后续集",
                description = "只预解析 Core 元数据/流注册，不下载媒体正文到 Kotlin RAM 或闪存。",
                checked = draft.prewarmEnabled,
                onCheckedChange = { enabled -> change { it.copy(prewarmEnabled = enabled) } },
            )
            SliderLineV2(
                title = "资源预解析深度",
                valueText = "${draft.resourceDepth.coerceIn(1, 3)} 集",
                value = draft.resourceDepth.coerceIn(1, 3).toFloat(),
                range = 1f..3f,
                steps = 1,
                enabled = draft.prewarmEnabled,
                onValueChange = { raw -> change { it.copy(resourceDepth = raw.roundToInt().coerceIn(1, 3)) } },
            )
            SliderLineV2(
                title = "稳定播放延时",
                valueText = "${draft.delaySeconds} 秒",
                value = draft.delaySeconds.toFloat(),
                range = 0f..60f,
                steps = 59,
                enabled = draft.prewarmEnabled,
                onValueChange = { raw -> change { it.copy(delaySeconds = raw.roundToInt().coerceIn(0, 60)) } },
            )
            SettingSwitchV2(
                title = "首页资源预热",
                description = "关闭后不再为推荐流自动预解析后续作品。",
                checked = draft.homeFeedPrewarmEnabled,
                onCheckedChange = { enabled -> change { it.copy(homeFeedPrewarmEnabled = enabled) } },
            )
            SettingSwitchV2(
                title = "Feed 双槽首帧预热",
                description = "控制推荐流副槽首帧预热；正片连播并未宣称双播放器交接。",
                checked = draft.relayPrerenderFirstFrame,
                onCheckedChange = { enabled -> change { it.copy(relayPrerenderFirstFrame = enabled) } },
            )
            SliderLineV2(
                title = "首页元数据保留深度",
                valueText = "${draft.homeFeedMetaDepth.coerceIn(0, 24)} 部",
                value = draft.homeFeedMetaDepth.coerceIn(0, 24).toFloat(),
                range = 0f..24f,
                steps = 23,
                onValueChange = { raw -> change { it.copy(homeFeedMetaDepth = raw.roundToInt().coerceIn(0, 24)) } },
            )
            Text("首页冷启动只保留元数据快照，不持久化媒体正文。", color = AdvancedLabMuted, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                FilterChip(
                    selected = draft.homeColdStartCacheModeId == "off",
                    onClick = { change { it.copy(homeColdStartCacheModeId = "off") } },
                    label = { Text("关闭冷启动", fontSize = 10.sp) },
                )
                FilterChip(
                    selected = draft.homeColdStartCacheModeId != "off",
                    onClick = { change { it.copy(homeColdStartCacheModeId = "metadata_only") } },
                    label = { Text("仅元数据", fontSize = 10.sp) },
                )
            }
            HorizontalDivider(color = AdvancedLabDivider)
            Text("正片连播切集策略", color = AdvancedLabText, fontWeight = FontWeight.Medium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                FilterChip(
                    selected = draft.transitionModeId == EpisodeTransitionMode.CLASSIC.id,
                    onClick = { change { it.copy(transitionModeId = EpisodeTransitionMode.CLASSIC.id) } },
                    label = { Text("经典切集", fontSize = 11.sp) },
                )
                FilterChip(
                    selected = draft.transitionModeId == EpisodeTransitionMode.QUEUE.id,
                    onClick = { change { it.copy(transitionModeId = EpisodeTransitionMode.QUEUE.id) } },
                    label = { Text("队列预排（方案 A）", fontSize = 11.sp) },
                )
                FilterChip(
                    selected = draft.transitionModeId == EpisodeTransitionMode.DUAL_RELAY.id,
                    onClick = { change { it.copy(transitionModeId = EpisodeTransitionMode.DUAL_RELAY.id) } },
                    label = { Text("双核接力（方案 B）", fontSize = 11.sp) },
                )
            }
            Text(EpisodeTransitionMode.fromId(draft.transitionModeId).summary, color = AdvancedLabMuted, fontSize = 11.sp)
            SliderLineV2(
                title = "提前排队时机",
                valueText = if (draft.queueLeadSeconds == 0) "资源就绪即入队" else "${draft.queueLeadSeconds} 秒",
                value = draft.queueLeadSeconds.coerceIn(0, 120).toFloat(),
                range = 0f..120f,
                steps = 119,
                enabled = draft.transitionModeId == EpisodeTransitionMode.QUEUE.id,
                onValueChange = { raw -> change { it.copy(queueLeadSeconds = raw.roundToInt().coerceIn(0, 120)) } },
            )
            SettingSwitchV2(
                title = "自动连播不弹出控制栏",
                description = "下一集开始时减少界面打扰。",
                checked = draft.suppressControlsOnAutoNext,
                onCheckedChange = { enabled -> change { it.copy(suppressControlsOnAutoNext = enabled) } },
            )
            if (note.isNotBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = Color(0xFF292315),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, AdvancedLabGold.copy(alpha = 0.55f)),
                ) {
                    Text(note, color = AdvancedLabGold, fontSize = 11.sp, modifier = Modifier.padding(10.dp))
                }
            }
            HorizontalDivider(color = AdvancedLabDivider)
            Text("实时运行状态", color = AdvancedLabGold, fontWeight = FontWeight.SemiBold)
            listOf(
                "当前预热媒体流" to "${stats.resourceCacheEntries} 条",
                "Core Range 上限" to "${draft.coreRangeCacheLimitMiB} MiB / 流",
                "切集策略" to EpisodeTransitionMode.fromId(draft.transitionModeId).shortTitle,
                "资源预解析" to if (draft.prewarmEnabled) "${draft.resourceDepth.coerceIn(1, 3)} 集 · 延时 ${draft.delaySeconds}s" else "关闭",
            ).forEach { (label, value) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(label, color = AdvancedLabMuted, fontSize = 11.sp, modifier = Modifier.weight(0.9f))
                    Text(value, color = AdvancedLabText, fontSize = 11.sp, modifier = Modifier.weight(1.1f))
                }
            }
            runtimeSummary.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(label, color = AdvancedLabMuted, fontSize = 11.sp, modifier = Modifier.weight(0.9f))
                    Text(value, color = AdvancedLabText, fontSize = 11.sp, modifier = Modifier.weight(1.1f))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { onRefreshRuntimeStatus(); note = "已刷新 Core V2 运行状态" },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF292315), contentColor = AdvancedLabGold),
                    modifier = Modifier.weight(1f),
                ) { Text("刷新状态", fontSize = 10.sp) }
                Button(
                    onClick = { onClearPreparedResources(); note = "已清理未播放的预热资源" },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF292315), contentColor = AdvancedLabGold),
                    modifier = Modifier.weight(1f),
                ) { Text("清预热", fontSize = 10.sp) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { onClearCatalogCache(); note = "已清理内存目录缓存" },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF292315), contentColor = AdvancedLabGold),
                    modifier = Modifier.weight(1f),
                ) { Text("清目录缓存", fontSize = 10.sp) }
                Button(
                    onClick = { onResetNetworkPool(); note = "已请求重置 Core 网络池" },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF292315), contentColor = AdvancedLabGold),
                    modifier = Modifier.weight(1f),
                ) { Text("重置网络池", fontSize = 10.sp) }
                Button(
                    onClick = { onClearHomeSnapshot(); note = "已清理首页元数据快照" },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF292315), contentColor = AdvancedLabGold),
                    modifier = Modifier.weight(1f),
                ) { Text("清首页缓存", fontSize = 10.sp) }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = {
                        draft = PlaybackLabConfig.forPreset(PlaybackLabPreset.DEFAULT).normalized()
                        note = "默认参数已载入草稿，点击“应用参数”后生效"
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("恢复默认", color = AdvancedLabMuted) }
                Button(
                    onClick = { onApply(draft.normalized()); note = "播放实验室参数已应用" },
                    enabled = dirty,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AdvancedLabGold,
                        contentColor = Color(0xFF101010),
                        disabledContainerColor = Color(0xFF353535),
                        disabledContentColor = AdvancedLabMuted,
                    ),
                    modifier = Modifier.weight(1f),
                ) { Text(if (dirty) "应用参数" else "已生效") }
            }
        }
    }
}

@Composable
private fun SettingSwitchV2(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = AdvancedLabText, fontSize = 13.sp)
            Text(description, color = AdvancedLabMuted, fontSize = 10.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SliderLineV2(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = AdvancedLabText, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(valueText, color = AdvancedLabGold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            enabled = enabled,
        )
    }
}
