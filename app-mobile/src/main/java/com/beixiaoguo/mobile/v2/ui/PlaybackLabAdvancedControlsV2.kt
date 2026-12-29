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
import androidx.compose.material3.Switch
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
internal fun PlaybackLabAdvancedControlsV2(
    config: PlaybackLabConfig,
    stats: PlaybackLabStats,
    onApply: (PlaybackLabConfig) -> Unit,
    onClearRam: () -> Unit,
    onClearDisk: () -> Unit,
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
            Text("V1 高级功能 · V2 安全适配", color = AdvancedLabGold, fontWeight = FontWeight.SemiBold)
            Text("一键缓存方案", color = AdvancedLabText, fontWeight = FontWeight.Medium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                PlaybackLabPreset.oneTap.forEach { preset ->
                    FilterChip(
                        selected = draft.profileId == preset.id && !dirty,
                        onClick = {
                            val selected = PlaybackLabConfig.forPreset(preset).normalized()
                            draft = selected
                            onApply(selected)
                            note = "已立即应用「${preset.title}」到当前网络的缓存配置"
                        },
                        label = { Text(preset.title, fontSize = 10.sp) },
                    )
                }
            }
            Text(
                "缓存仅在播放数据源中生效。受保护 CENC 流只允许进程内 RAM 命中，绝不进入 SimpleCache/闪存；磁盘策略只作用于非受保护媒体。",
                color = AdvancedLabMuted, fontSize = 11.sp,
            )
            HorizontalDivider(color = AdvancedLabDivider)

            Text("RAM 视频字节缓存", color = AdvancedLabText, fontWeight = FontWeight.Medium)
            SettingSwitchV2(
                title = "启用 RAM 缓存",
                description = "对符合条件的媒体保留有界字节片段；系统低内存时自动收缩。",
                checked = draft.ramCacheEnabled,
                onCheckedChange = { enabled -> change { it.copy(ramCacheEnabled = enabled) } },
            )
            SliderLineV2(
                title = "RAM 目标容量",
                valueText = "${draft.ramLimitMiB} MiB",
                value = draft.ramLimitMiB.toFloat(),
                range = 64f..8192f,
                steps = 126,
                enabled = draft.ramCacheEnabled,
                onValueChange = { raw ->
                    val next = (raw.roundToInt() / 64 * 64).coerceIn(64, 8192)
                    change { it.copy(ramLimitMiB = next) }
                },
            )
            SliderLineV2(
                title = "保留前序分集",
                valueText = if (draft.backCacheEpisodes == 0) "不按集数淘汰" else "${draft.backCacheEpisodes} 集",
                value = draft.backCacheEpisodes.toFloat(),
                range = 0f..50f,
                steps = 49,
                enabled = draft.ramCacheEnabled,
                onValueChange = { raw -> change { it.copy(backCacheEpisodes = raw.roundToInt().coerceIn(0, 50)) } },
            )

            HorizontalDivider(color = AdvancedLabDivider)
            Text("媒体正文预取", color = AdvancedLabText, fontWeight = FontWeight.Medium)
            SettingSwitchV2(
                title = "预取媒体正文到 RAM",
                description = "只预取有界片段；Core loopback 是唯一入口，敏感媒体不写盘。",
                checked = draft.mediaPrefetchEnabled,
                onCheckedChange = { enabled -> change { it.copy(mediaPrefetchEnabled = enabled) } },
            )
            SliderLineV2(
                title = "额外正文预取集数",
                valueText = "${draft.mediaPrefetchDepth} 集",
                value = draft.mediaPrefetchDepth.toFloat(),
                range = 0f..50f,
                steps = 49,
                enabled = draft.mediaPrefetchEnabled && draft.ramCacheEnabled,
                onValueChange = { raw -> change { it.copy(mediaPrefetchDepth = raw.roundToInt().coerceIn(0, 50)) } },
            )
            SliderLineV2(
                title = "每集预取上限",
                valueText = if (draft.prefetchLimitMiB == 0) "按可用 RAM 预算" else "${draft.prefetchLimitMiB} MiB",
                value = draft.prefetchLimitMiB.toFloat(),
                range = 0f..1024f,
                steps = 63,
                enabled = draft.mediaPrefetchEnabled && draft.ramCacheEnabled,
                onValueChange = { raw ->
                    val next = (raw.roundToInt() / 16 * 16).coerceIn(0, 1024)
                    change { it.copy(prefetchLimitMiB = next) }
                },
            )
            Text(
                "0 表示仅在资源声明长度且能放入当前剩余 RAM 预算时预取；不会无界读取未知长度的整集。",
                color = AdvancedLabMuted, fontSize = 11.sp,
            )

            HorizontalDivider(color = AdvancedLabDivider)
            Text("非受保护媒体闪存策略", color = AdvancedLabText, fontWeight = FontWeight.Medium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                DiskCacheMode.values().forEach { mode ->
                    FilterChip(
                        selected = draft.diskModeId == mode.id,
                        onClick = { change { it.copy(diskModeId = mode.id) } },
                        label = { Text(mode.title, fontSize = 11.sp) },
                    )
                }
            }
            Text(DiskCacheMode.fromId(draft.diskModeId).summary, color = AdvancedLabMuted, fontSize = 11.sp)
            SliderLineV2(
                title = "闪存上限",
                valueText = if (draft.diskLimitMiB == 0) "关闭" else "${draft.diskLimitMiB} MiB",
                value = draft.diskLimitMiB.toFloat(),
                range = 0f..16384f,
                steps = 63,
                enabled = draft.diskModeId != DiskCacheMode.OFF.id,
                onValueChange = { raw ->
                    val next = (raw.roundToInt() / 256 * 256).coerceIn(0, 16384)
                    change { it.copy(diskLimitMiB = next) }
                },
            )

            HorizontalDivider(color = AdvancedLabDivider)
            Text("首页刷剧与冷启动", color = AdvancedLabText, fontWeight = FontWeight.Medium)
            SettingSwitchV2(
                title = "首页预热",
                description = "V2 先恢复频道元数据快照，并按既有双槽/资源深度限制预解析；不会后台无界下载。",
                checked = draft.homeFeedPrewarmEnabled,
                onCheckedChange = { enabled -> change { it.copy(homeFeedPrewarmEnabled = enabled) } },
            )
            Text("切换方式", color = AdvancedLabMuted, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = draft.homeFeedTransitionModeId == "instant_ram",
                    onClick = { change { it.copy(homeFeedTransitionModeId = "instant_ram") } },
                    label = { Text("RAM 快切") },
                )
                FilterChip(
                    selected = draft.homeFeedTransitionModeId == "classic",
                    onClick = { change { it.copy(homeFeedTransitionModeId = "classic") } },
                    label = { Text("经典切换") },
                )
            }
            SliderLineV2(
                title = "首页预热缓冲数量",
                valueText = "${draft.homeFeedBufferCount} 部",
                value = draft.homeFeedBufferCount.toFloat(),
                range = 0f..8f,
                steps = 7,
                enabled = draft.homeFeedPrewarmEnabled,
                onValueChange = { raw -> change { it.copy(homeFeedBufferCount = raw.roundToInt().coerceIn(0, 8)) } },
            )
            SliderLineV2(
                title = "首页元数据深度",
                valueText = "${draft.homeFeedMetaDepth} 部",
                value = draft.homeFeedMetaDepth.toFloat(),
                range = 0f..30f,
                steps = 29,
                enabled = draft.homeFeedPrewarmEnabled,
                onValueChange = { raw -> change { it.copy(homeFeedMetaDepth = raw.roundToInt().coerceIn(0, 30)) } },
            )
            SliderLineV2(
                title = "首页正文预热深度",
                valueText = "${draft.homeFeedBodyDepth} 部",
                value = draft.homeFeedBodyDepth.toFloat(),
                range = 0f..20f,
                steps = 19,
                enabled = draft.homeFeedPrewarmEnabled && draft.ramCacheEnabled,
                onValueChange = { raw -> change { it.copy(homeFeedBodyDepth = raw.roundToInt().coerceIn(0, 20)) } },
            )
            Text("单集首页正文预热上限", color = AdvancedLabMuted, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(0, 4, 8, 16, 32, 64, 128).forEach { limit ->
                    FilterChip(
                        selected = draft.homeFeedBodyCapMiB == limit,
                        onClick = { change { it.copy(homeFeedBodyCapMiB = limit) } },
                        label = { Text(if (limit == 0) "预算" else "${limit}M", fontSize = 10.sp) },
                    )
                }
            }
            SliderLineV2(
                title = "首页后退缓存",
                valueText = if (draft.homeFeedBackCacheWorks == 0) "LRU 保留" else "${draft.homeFeedBackCacheWorks} 部",
                value = draft.homeFeedBackCacheWorks.toFloat(),
                range = 0f..20f,
                steps = 19,
                enabled = draft.homeFeedPrewarmEnabled && draft.ramCacheEnabled,
                onValueChange = { raw -> change { it.copy(homeFeedBackCacheWorks = raw.roundToInt().coerceIn(0, 20)) } },
            )
            Text("冷启动缓存", color = AdvancedLabMuted, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                listOf("off" to "关闭", "metadata_only" to "仅元数据", "metadata_and_clear_starter" to "清流片头").forEach { (id, label) ->
                    FilterChip(
                        selected = draft.homeColdStartCacheModeId == id,
                        onClick = { change { it.copy(homeColdStartCacheModeId = id) } },
                        label = { Text(label, fontSize = 10.sp) },
                    )
                }
            }
            SliderLineV2(
                title = "清流片头上限",
                valueText = "${draft.homeColdStartStarterLimitMiB} MiB",
                value = draft.homeColdStartStarterLimitMiB.toFloat(),
                range = 8f..256f,
                steps = 30,
                enabled = draft.homeColdStartCacheModeId == "metadata_and_clear_starter",
                onValueChange = { raw ->
                    val next = (raw.roundToInt() / 8 * 8).coerceIn(8, 256)
                    change { it.copy(homeColdStartStarterLimitMiB = next) }
                },
            )
            Text(
                "“清流片头”仅允许 isProtected=false 的媒体；CENC 永远跳过磁盘片头缓存。首页元数据不包含播放 URL、能力 token 或媒体密钥。",
                color = AdvancedLabMuted, fontSize = 11.sp,
            )

            HorizontalDivider(color = AdvancedLabDivider)
            Text("连播模式与接力", color = AdvancedLabText, fontWeight = FontWeight.Medium)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                EpisodeTransitionMode.values().forEach { mode ->
                    FilterChip(
                        selected = draft.transitionModeId == mode.id,
                        onClick = { change { it.copy(transitionModeId = mode.id) } },
                        label = {
                            Text(
                                when (mode) {
                                    EpisodeTransitionMode.CLASSIC -> "经典"
                                    EpisodeTransitionMode.QUEUE -> "队列"
                                    EpisodeTransitionMode.DUAL_RELAY -> "双槽接力"
                                },
                                fontSize = 10.sp,
                            )
                        },
                    )
                }
            }
            Text(EpisodeTransitionMode.fromId(draft.transitionModeId).summary, color = AdvancedLabMuted, fontSize = 11.sp)
            SliderLineV2(
                title = "队列提前入队时间",
                valueText = if (draft.queueLeadSeconds == 0) "资源就绪即入队" else "${draft.queueLeadSeconds} 秒",
                value = draft.queueLeadSeconds.toFloat(),
                range = 0f..120f,
                steps = 119,
                enabled = draft.transitionModeId == EpisodeTransitionMode.QUEUE.id,
                onValueChange = { raw -> change { it.copy(queueLeadSeconds = raw.roundToInt().coerceIn(5, 45)) } },
            )
            SettingSwitchV2(
                title = "接力预渲染首帧",
                description = "同步到 V2 双槽首帧预热；不会改变受保护媒体的 Core 代理路径。",
                checked = draft.relayPrerenderFirstFrame,
                onCheckedChange = { enabled -> change { it.copy(relayPrerenderFirstFrame = enabled) } },
            )
            SliderLineV2(
                title = "接力提前准备",
                valueText = "${draft.relayLeadSeconds} 秒",
                value = draft.relayLeadSeconds.toFloat(),
                range = 3f..60f,
                steps = 56,
                enabled = draft.transitionModeId == EpisodeTransitionMode.DUAL_RELAY.id,
                onValueChange = { raw -> change { it.copy(relayLeadSeconds = raw.roundToInt().coerceIn(3, 60)) } },
            )
            SliderLineV2(
                title = "切集交接微调",
                valueText = "${draft.relayHandoffLeadMs} ms",
                value = draft.relayHandoffLeadMs.toFloat(),
                range = 0f..300f,
                steps = 29,
                enabled = draft.transitionModeId == EpisodeTransitionMode.DUAL_RELAY.id,
                onValueChange = { raw -> change { it.copy(relayHandoffLeadMs = (raw.roundToInt() / 10 * 10).coerceIn(0, 300)) } },
            )
            SettingSwitchV2(
                title = "跨季续播偏好",
                description = "V2 Core 目前返回单一有序分集列表，没有独立 seasonId；本值会保存，实际边界按 Core 返回的分集列表处理。",
                checked = draft.queueCrossSeason,
                onCheckedChange = { enabled -> change { it.copy(queueCrossSeason = enabled) } },
            )

            HorizontalDivider(color = AdvancedLabDivider)
            Text("缓存与设备实时统计", color = AdvancedLabGold, fontWeight = FontWeight.SemiBold)
            listOf(
                "活动/预热媒体流" to "${stats.resourceCacheEntries} 项 · 解析元数据大小未统计",
                "RAM 目标 / 有效预算" to "${bytes(stats.memoryTargetBytes)} / ${bytes(stats.memoryEffectiveBudgetBytes)}",
                "RAM 已分配 / 有效数据" to "${bytes(stats.memoryAllocatedBytes)} / ${bytes(stats.memoryCachedBytes)}",
                "RAM 命中" to bytes(stats.memoryHitBytes),
                "RAM 缓存分集" to "${stats.memoryCachedEpisodes} 集 · 首页已预热 ${stats.homeFeedWarmedWorks} 部",
                "闪存使用 / 上限" to "${if (stats.diskCacheInitialized) bytes(stats.diskUsedBytes) else "尚未初始化"} / ${bytes(stats.diskLimitBytes)}",
                "闪存命中 / 网络读取" to "${bytes(stats.diskHitBytes)} / ${bytes(stats.networkBytes)}",
                "媒体正文预取累计" to bytes(stats.prefetchedBytes),
                "闪存状态" to stats.diskStatus,
                "闪存错误" to stats.diskError.ifBlank { "无" },
                "设备物理内存" to "${bytes(stats.deviceAvailableMemoryBytes)} 可用 / ${bytes(stats.deviceTotalMemoryBytes)} 总计",
            ).forEach { (label, value) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(label, color = AdvancedLabMuted, fontSize = 11.sp, modifier = Modifier.weight(0.9f))
                    Text(value, color = AdvancedLabText, fontSize = 11.sp, modifier = Modifier.weight(1.1f))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { onClearPreparedResources(); note = "资源预热与待执行预取已清理" },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF292315), contentColor = AdvancedLabGold),
                    modifier = Modifier.weight(1f),
                ) { Text("清预热", fontSize = 10.sp) }
                Button(
                    onClick = { onClearRam(); note = "RAM 字节缓存已清除" },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF292315), contentColor = AdvancedLabGold),
                    modifier = Modifier.weight(1f),
                ) { Text("清 RAM") }
                Button(
                    onClick = { onClearDisk(); note = "已请求清除非受保护媒体闪存缓存" },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF292315), contentColor = AdvancedLabGold),
                    modifier = Modifier.weight(1f),
                ) { Text("清闪存") }
            }
            Button(
                onClick = { onClearHomeSnapshot(); note = "首页元数据快照与清流片头索引已清理" },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF292315), contentColor = AdvancedLabGold),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("清首页冷启动缓存") }
            if (note.isNotBlank()) Text(note, color = AdvancedLabGold, fontSize = 11.sp)
            Button(
                onClick = {
                    val defaults = PlaybackLabConfig.forPreset(PlaybackLabPreset.DEFAULT).normalized()
                    draft = defaults
                    onApply(defaults)
                    note = "已恢复默认缓存与首页参数"
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF292315), contentColor = AdvancedLabGold),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("恢复默认缓存参数") }
            Button(
                onClick = { onApply(draft.normalized()); note = "高级缓存与首页参数已应用并保存" },
                enabled = dirty,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AdvancedLabGold,
                    contentColor = Color(0xFF101010),
                    disabledContainerColor = Color(0xFF353535),
                    disabledContentColor = AdvancedLabMuted,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (dirty) "应用高级参数" else "高级参数已生效") }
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
