package com.beixiaoguo.mobile.v2.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.LaunchedEffect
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
import com.beixiaoguo.player.v2.CacheEngineMode
import com.beixiaoguo.player.v2.DiskCacheMode
import com.beixiaoguo.player.v2.EpisodeTransitionMode
import com.beixiaoguo.player.v2.PlaybackLabConfig
import com.beixiaoguo.player.v2.PlaybackLabPreset
import com.beixiaoguo.player.v2.PlaybackLabStats
import kotlin.math.roundToInt
import kotlin.math.abs
import java.util.Locale

internal val DIRECT_RAM_LIMIT_OPTIONS_MIB = listOf(
    64, 128, 256, 384, 512, 768, 1024, 1536, 2048, 3072, 4096, 5120, 6144, 7168, 8192,
)

internal fun directRamLimitIndexFor(valueMiB: Int): Int =
    DIRECT_RAM_LIMIT_OPTIONS_MIB.indices.minByOrNull { index ->
        abs(DIRECT_RAM_LIMIT_OPTIONS_MIB[index] - valueMiB)
    } ?: 0

internal fun directRamLimitLabel(valueMiB: Int): String {
    val normalizedMiB = DIRECT_RAM_LIMIT_OPTIONS_MIB[directRamLimitIndexFor(valueMiB)]
    return String.format(Locale.ROOT, "%.1f GiB (%d MiB)", normalizedMiB / 1024.0, normalizedMiB)
}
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
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlaybackLabControlsV2(
    config: PlaybackLabConfig,
    stats: PlaybackLabStats,
    runtimeSummary: List<Pair<String, String>>,
    onApply: (PlaybackLabConfig) -> Unit,
    onRefreshRuntimeStatus: () -> Unit,
    onClearCatalogCache: () -> Unit,
    onClearRamCache: () -> Unit,
    onClearDiskCache: () -> Unit,
    onResetNetworkPool: () -> Unit,
    onClearPreparedResources: () -> Unit,
    onClearHomeSnapshot: () -> Unit,
    networkConfigIsWifi: Boolean,
    modifier: Modifier = Modifier,
) {
    var draft by remember(config) { mutableStateOf(config.normalized()) }
    var note by remember { mutableStateOf("") }
    var geekExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(networkConfigIsWifi) { note = "" }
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
        modifier = modifier.fillMaxWidth().fillMaxHeight(),
        color = AdvancedLabPanel,
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CacheEngineMode.entries.forEach { engine ->
                    val selected = draft.cacheEngine == engine
                    Surface(
                        modifier = Modifier.weight(1f).clickable {
                            draft = when (engine) {
                                CacheEngineMode.CORE_DIRECT -> draft.copy(
                                    profileId = "custom",
                                    cacheEngineId = engine.id,
                                    coreRangeCacheLimitMiB = if (draft.cacheEngine == CacheEngineMode.DIRECT_RAM) 16 else draft.coreRangeCacheLimitMiB.coerceIn(4, 64),
                                    ramCacheEnabled = false,
                                    diskModeId = DiskCacheMode.OFF.id,
                                    diskLimitMiB = 0,
                                    mediaPrefetchEnabled = false,
                                    mediaPrefetchDepth = 0,
                                    homeColdStartCacheModeId = "metadata_only",
                                ).normalized()
                                CacheEngineMode.DIRECT_RAM -> draft.copy(
                                    profileId = "custom",
                                    cacheEngineId = engine.id,
                                    coreRangeCacheLimitMiB = 4,
                                    ramCacheEnabled = true,
                                ).normalized()
                            }
                            note = "已切换到「${engine.title}」，点击底部应用后生效"
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) Color(0xFF292315) else AdvancedLabPanel,
                        border = BorderStroke(1.dp, if (selected) AdvancedLabGold else AdvancedLabDivider),
                    ) {
                        Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(engine.title, color = if (selected) AdvancedLabGold else AdvancedLabText,
                                fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(engine.subtitle, color = AdvancedLabMuted, fontSize = 9.sp)
                            Text(if (selected) "已启用" else "点击切换",
                                color = if (selected) AdvancedLabGold else AdvancedLabMuted, fontSize = 9.sp)
                        }
                    }
                }
            }
            Text(
                if (draft.cacheEngine == CacheEngineMode.DIRECT_RAM)
                    "DirectRAM 仅保留 Core 的 4 MiB 元数据缓存，不与堆外 RAM 双缓冲正文；堆外缓存额度受设备可用内存约束。"
                else
                    "Rust Core 直驱仅使用原生 Range 内存滑窗；Kotlin RAM 与视频闪存缓存关闭。",
                color = AdvancedLabMuted, fontSize = 10.sp,
            )
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
            Text("一键方案", color = AdvancedLabText, fontWeight = FontWeight.Medium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PlaybackLabPreset.oneTap.forEach { preset ->
                    val presetConfig = (if (draft.cacheEngine == CacheEngineMode.CORE_DIRECT) {
                        PlaybackLabConfig.forCoreDirectPreset(preset)
                    } else {
                        PlaybackLabConfig.forPreset(preset)
                    }).normalized()
                    val presetTitle = when {
                        draft.cacheEngine == CacheEngineMode.CORE_DIRECT && preset == PlaybackLabPreset.DEFAULT -> "省流直通"
                        draft.cacheEngine == CacheEngineMode.CORE_DIRECT && preset == PlaybackLabPreset.OPTIMIZED -> "均衡直驱"
                        draft.cacheEngine == CacheEngineMode.CORE_DIRECT && preset == PlaybackLabPreset.FLAGSHIP -> "满血滑窗"
                        preset == PlaybackLabPreset.DEFAULT -> "轻量大内存 1G"
                        preset == PlaybackLabPreset.OPTIMIZED -> "均衡狂飙 3G"
                        else -> "旗舰挥霍 6G · 0 写盘"
                    }
                    val presetDetail = if (draft.cacheEngine == CacheEngineMode.CORE_DIRECT) {
                        "${presetConfig.coreRangeCacheLimitMiB} MiB Range / 流 · 预热 ${presetConfig.resourceDepth} 集"
                    } else {
                        "${presetConfig.ramLimitMiB} MiB DirectRAM · ${DiskCacheMode.fromId(presetConfig.diskModeId).title}"
                    }
                    val selected = draft.profileId == preset.id && draft.cacheEngine == presetConfig.cacheEngine && !dirty
                    Surface(
                        modifier = Modifier.weight(1f).clickable {
                            draft = presetConfig
                            onApply(presetConfig)
                            note = "已应用「${presetTitle}」"
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) Color(0xFF292315) else AdvancedLabPanel,
                        border = BorderStroke(1.dp, if (selected) AdvancedLabGold else AdvancedLabDivider),
                    ) {
                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(presetTitle, color = AdvancedLabText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(presetDetail, color = AdvancedLabMuted, fontSize = 10.sp)
                            Text(if (draft.cacheEngine == CacheEngineMode.CORE_DIRECT) "仅 Core 内存缓存" else "堆外内存池",
                                color = AdvancedLabGold, fontSize = 9.sp)
                        }
                    }
                }
            }
            Text("默认画质（当前网络独立保存）", color = AdvancedLabText, fontWeight = FontWeight.Medium)
            Text("自动最高会优先请求当前片源可提供的最高档位；Wi-Fi 与移动数据互不覆盖。", color = AdvancedLabMuted, fontSize = 10.sp)
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf("" to "自动最高", "1080p" to "1080P", "720p" to "720P", "540p" to "540P", "480p" to "480P").forEach { (value, label) ->
                    FilterChip(
                        selected = draft.preferredVariantLabel.equals(value, ignoreCase = true),
                        onClick = { change { it.copy(preferredVariantLabel = value) } },
                        label = { Text(label, fontSize = 10.sp) },
                    )
                }
            }
            Text(
                if (draft.cacheEngine == CacheEngineMode.CORE_DIRECT)
                    "媒体仍由 Core V2 代理读取；仅使用 Rust 原生内存滑窗，Kotlin RAM 与视频闪存缓存关闭。"
                else
                    "DirectRAM 缓存媒体正文；CENC 受保护媒体永不写入闪存，明文视频闪存缓存可在下方单独开关。",
                color = AdvancedLabMuted, fontSize = 11.sp,
            )
            HorizontalDivider(color = AdvancedLabDivider)

            Text("Rust 原生 Range 缓存", color = AdvancedLabText, fontWeight = FontWeight.Medium)
            val perStreamMaximum = if (draft.cacheEngine == CacheEngineMode.DIRECT_RAM) 4 else 64
            SliderLineV2(
                title = if (draft.cacheEngine == CacheEngineMode.DIRECT_RAM) "Core 元数据缓存上限" else "单流缓存上限（>4 MiB 缓存正文块）",
                valueText = if (draft.coreRangeCacheLimitMiB == 0) "关闭" else "${draft.coreRangeCacheLimitMiB} MiB / 流",
                value = draft.coreRangeCacheLimitMiB.coerceIn(0, perStreamMaximum).toFloat(),
                range = 0f..perStreamMaximum.toFloat(),
                steps = perStreamMaximum - 1,
                onValueChange = { raw ->
                    change {
                        it.copy(
                            coreRangeCacheLimitMiB = raw.roundToInt().coerceIn(0, perStreamMaximum),
                            coreNativeTotalCacheMiB = if (raw.roundToInt() <= 0) 0 else it.coreNativeTotalCacheMiB.coerceIn(64, 1024),
                        )
                    }
                },
            )
            TextButton(onClick = { geekExpanded = !geekExpanded }) {
                Text(if (geekExpanded) "收起极客高级设置" else "展开极客高级设置", color = AdvancedLabGold)
            }
            if (geekExpanded) {
                SliderLineV2(
                    title = "原生全局缓存总上限",
                    valueText = if (draft.coreRangeCacheLimitMiB == 0) "单流缓存已关闭" else "${draft.coreNativeTotalCacheMiB.coerceIn(64, 1024)} MiB",
                    value = draft.coreNativeTotalCacheMiB.coerceIn(64, 1024).toFloat(),
                    range = 64f..1024f,
                    steps = 14,
                    enabled = draft.coreRangeCacheLimitMiB > 0,
                    onValueChange = { raw ->
                        change { it.copy(coreNativeTotalCacheMiB = raw.roundToInt().coerceIn(64, 1024)) }
                    },
                )
                SliderLineV2(
                    title = "代理并发流上限（双模式共用）",
                    valueText = "${draft.coreProxyMaxActiveStreams.coerceIn(4, 64)} 条",
                    value = draft.coreProxyMaxActiveStreams.coerceIn(4, 64).toFloat(),
                    range = 4f..64f,
                    steps = 59,
                    onValueChange = { raw ->
                        change { it.copy(coreProxyMaxActiveStreams = raw.roundToInt().coerceIn(4, 64)) }
                    },
                )
                Text(
                    "并发流超过 16 会增加内存与连接数，建议维持默认值；DirectRAM 的正文数据仍只由堆外 RAM 缓存。",
                    color = AdvancedLabMuted,
                    fontSize = 10.sp,
                )
            }
            HorizontalDivider(color = AdvancedLabDivider)
            Text("提前准备后续剧集与首页刷剧加速", color = AdvancedLabText, fontWeight = FontWeight.Medium)
            SettingSwitchV2(
                title = "自动提前准备后续剧集",
                description = "提前拿到后续剧集的播放地址，不会因此下载整集视频。",
                checked = draft.prewarmEnabled,
                onCheckedChange = { enabled -> change { it.copy(prewarmEnabled = enabled) } },
            )
            SliderLineV2(
                title = "提前准备后续集数",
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
            Text(
                "首页刷剧加速保留独立的资源预热配置；正片是否等待下一集首帧，仅由下方方案 B 控制。",
                color = AdvancedLabMuted, fontSize = 10.sp,
            )
            SliderLineV2(
                title = "记住首页剧单数量",
                valueText = "${draft.homeFeedMetaDepth.coerceIn(0, 24)} 部",
                value = draft.homeFeedMetaDepth.coerceIn(0, 24).toFloat(),
                range = 0f..24f,
                steps = 23,
                onValueChange = { raw -> change { it.copy(homeFeedMetaDepth = raw.roundToInt().coerceIn(0, 24)) } },
            )
            HorizontalDivider(color = AdvancedLabDivider)
            Text("正片连播切集策略", color = AdvancedLabText, fontWeight = FontWeight.Medium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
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
            when (draft.transitionModeId) {
                EpisodeTransitionMode.CLASSIC.id -> Unit
                EpisodeTransitionMode.QUEUE.id -> {
                    SliderLineV2(
                        title = "提前排队时机",
                        valueText = if (draft.queueLeadSeconds == 0) "资源就绪即入队" else "${draft.queueLeadSeconds} 秒",
                        value = draft.queueLeadSeconds.coerceIn(0, 120).toFloat(),
                        range = 0f..120f,
                        steps = 119,
                        onValueChange = { raw -> change { it.copy(queueLeadSeconds = raw.roundToInt().coerceIn(0, 120)) } },
                    )
                    SettingSwitchV2(
                        title = "跨季无缝连播",
                        description = "本季结束前提前准备下一季第一个可播放剧集。",
                        checked = draft.queueCrossSeason,
                        onCheckedChange = { enabled -> change { it.copy(queueCrossSeason = enabled) } },
                    )
                }
                EpisodeTransitionMode.DUAL_RELAY.id -> {
                    SliderLineV2(
                        title = "副播放器提前准备",
                        valueText = "${draft.relayLeadSeconds.coerceIn(3, 60)} 秒",
                        value = draft.relayLeadSeconds.coerceIn(3, 60).toFloat(),
                        range = 3f..60f,
                        steps = 56,
                        onValueChange = { raw -> change { it.copy(relayLeadSeconds = raw.roundToInt().coerceIn(3, 60)) } },
                    )
                    SettingSwitchV2(
                        title = "预渲染下一集首帧",
                        description = "副播放器先解码出画面；未就绪时不会强行切换。",
                        checked = draft.relayPrerenderFirstFrame,
                        onCheckedChange = { enabled -> change { it.copy(relayPrerenderFirstFrame = enabled) } },
                    )
                    SliderLineV2(
                        title = "提前交接",
                        valueText = "${draft.relayHandoffLeadMs.coerceIn(0, 300)} ms",
                        value = draft.relayHandoffLeadMs.coerceIn(0, 300).toFloat(),
                        range = 0f..300f,
                        steps = 29,
                        onValueChange = { raw -> change { it.copy(relayHandoffLeadMs = raw.roundToInt().coerceIn(0, 300)) } },
                    )
                    SettingSwitchV2(
                        title = "跨季无缝接力",
                        description = "由副播放器提前预热下一季第一个可播放剧集。",
                        checked = draft.queueCrossSeason,
                        onCheckedChange = { enabled -> change { it.copy(queueCrossSeason = enabled) } },
                    )
                }
                else -> Unit
            }
            SettingSwitchV2(
                title = "自动连播不弹出控制栏",
                description = "下一集开始时减少界面打扰。",
                checked = draft.suppressControlsOnAutoNext,
                onCheckedChange = { enabled -> change { it.copy(suppressControlsOnAutoNext = enabled) } },
            )
            if (draft.cacheEngine == CacheEngineMode.DIRECT_RAM) {
            HorizontalDivider(color = AdvancedLabDivider)
            Text("堆外物理内存池（DirectByteBuffer）", color = AdvancedLabText, fontWeight = FontWeight.Medium)
            Text("视频正文只保存在进程内存；CENC 受保护媒体永不写入闪存。", color = AdvancedLabMuted, fontSize = 10.sp)
            SettingSwitchV2(
                title = "启用 RAM 内存缓存",
                description = "临时保存视频片段，加速回看与短距离拖动；退出进程后自动清空。",
                checked = draft.ramCacheEnabled,
                onCheckedChange = { enabled -> change { it.copy(ramCacheEnabled = enabled) } },
            )
            SliderLineV2(
                title = "内存目标上限",
                valueText = directRamLimitLabel(draft.ramLimitMiB),
                value = directRamLimitIndexFor(draft.ramLimitMiB).toFloat(),
                range = 0f..14f,
                steps = 13,
                enabled = draft.ramCacheEnabled,
                onValueChange = { raw ->
                    val index = raw.roundToInt().coerceIn(0, DIRECT_RAM_LIMIT_OPTIONS_MIB.lastIndex)
                    change { it.copy(ramLimitMiB = DIRECT_RAM_LIMIT_OPTIONS_MIB[index]) }
                },
            )
            SliderLineV2(
                title = "已看剧集保留",
                valueText = if (draft.backCacheEpisodes == 0) "自动淘汰" else "${draft.backCacheEpisodes} 集",
                value = draft.backCacheEpisodes.toFloat(),
                range = 0f..50f,
                steps = 49,
                enabled = draft.ramCacheEnabled,
                onValueChange = { raw -> change { it.copy(backCacheEpisodes = raw.roundToInt().coerceIn(0, 50)) } },
            )
            SettingSwitchV2(
                title = "预取后续视频正文",
                description = "除播放链接外，提前把后续视频片段读入 RAM；只按设置的预算执行。",
                checked = draft.mediaPrefetchEnabled,
                onCheckedChange = { enabled -> change { it.copy(mediaPrefetchEnabled = enabled) } },
            )
            SliderLineV2(
                title = "额外预取集数",
                valueText = "${draft.mediaPrefetchDepth.coerceIn(0, 50)} 集",
                value = draft.mediaPrefetchDepth.coerceIn(0, 50).toFloat(),
                range = 0f..50f,
                steps = 49,
                enabled = draft.mediaPrefetchEnabled,
                onValueChange = { raw -> change { it.copy(mediaPrefetchDepth = raw.roundToInt().coerceIn(0, 50)) } },
            )
            SliderLineV2(
                title = "每集预取上限",
                valueText = if (draft.prefetchLimitMiB == 0) "尽量整集（受 RAM 预算限制）" else "${draft.prefetchLimitMiB} MiB",
                value = draft.prefetchLimitMiB.coerceIn(0, 1024).toFloat(),
                range = 0f..1024f,
                steps = 63,
                enabled = draft.mediaPrefetchEnabled,
                onValueChange = { raw -> change { it.copy(prefetchLimitMiB = raw.roundToInt().coerceIn(0, 1024)) } },
            )
            Text("闪存缓存（只缓存明文媒体）", color = AdvancedLabText, fontWeight = FontWeight.Medium)
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf(DiskCacheMode.OFF, DiskCacheMode.ON_DEMAND, DiskCacheMode.ACTIVE).forEach { mode ->
                    FilterChip(
                        selected = draft.diskModeId == mode.id,
                        onClick = { change { it.copy(diskModeId = mode.id) } },
                        label = { Text(mode.title, fontSize = 10.sp) },
                    )
                }
            }
            Text(DiskCacheMode.fromId(draft.diskModeId).summary, color = AdvancedLabMuted, fontSize = 10.sp)
            SliderLineV2(
                title = "闪存缓存上限",
                valueText = "${draft.diskLimitMiB} MiB",
                value = draft.diskLimitMiB.coerceIn(0, 16384).toFloat(),
                range = 0f..16384f,
                steps = 63,
                enabled = draft.diskModeId != DiskCacheMode.OFF.id,
                onValueChange = { raw -> change { it.copy(diskLimitMiB = raw.roundToInt().coerceIn(0, 16384)) } },
            )
            }
            HorizontalDivider(color = AdvancedLabDivider)
            Text("首页重启秒开（唯一配置区）", color = AdvancedLabText, fontWeight = FontWeight.Medium)
            if (draft.cacheEngine == CacheEngineMode.DIRECT_RAM) {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf("off" to "关闭", "metadata_only" to "仅剧单封面", "metadata_and_starter" to "剧单 + 明文片头").forEach { (id, title) ->
                        FilterChip(
                            selected = draft.homeColdStartCacheModeId == id,
                            onClick = { change { it.copy(homeColdStartCacheModeId = id) } },
                            label = { Text(title, fontSize = 9.sp) },
                        )
                    }
                }
                SliderLineV2(
                    title = "明文片头缓存上限",
                    valueText = "${draft.homeColdStartStarterLimitMiB} MiB",
                    value = draft.homeColdStartStarterLimitMiB.toFloat(),
                    range = 8f..256f,
                    steps = 30,
                    enabled = draft.homeColdStartCacheModeId == "metadata_and_starter",
                    onValueChange = { raw -> change { it.copy(homeColdStartStarterLimitMiB = raw.roundToInt().coerceIn(8, 256)) } },
                )
            } else {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf("off" to "关闭", "metadata_only" to "仅剧单封面").forEach { (id, title) ->
                        FilterChip(
                            selected = draft.homeColdStartCacheModeId == id,
                            onClick = { change { it.copy(homeColdStartCacheModeId = id) } },
                            label = { Text(title, fontSize = 10.sp) },
                        )
                    }
                }
                Text("Rust 核心直驱仅支持关闭或保留剧单元数据；视频片头不写入闪存。", color = AdvancedLabMuted, fontSize = 10.sp)
            }
            HorizontalDivider(color = AdvancedLabDivider)
            Text("实时运行状态", color = AdvancedLabGold, fontWeight = FontWeight.SemiBold)
            val runtimeRows = if (draft.cacheEngine == CacheEngineMode.CORE_DIRECT) {
                listOf(
                    "Core Range 滑窗" to "${draft.coreRangeCacheLimitMiB} MiB / 流",
                    "已准备的播放资源" to "${stats.resourceCacheEntries} 条",
                    "切集策略" to EpisodeTransitionMode.fromId(draft.transitionModeId).shortTitle,
                    "资源预解析" to if (draft.prewarmEnabled) "${draft.resourceDepth.coerceIn(1, 3)} 集 · 延时 ${draft.delaySeconds}s" else "关闭",
                )
            } else {
                listOf(
                    "DirectRAM 已缓存" to "${bytes(stats.memoryCachedBytes)} / ${bytes(stats.memoryEffectiveBudgetBytes)}",
                    "堆外已分配 / 命中" to "${bytes(stats.memoryAllocatedBytes)} / ${bytes(stats.memoryHitBytes)}",
                    "RAM 已缓存剧集" to "${stats.memoryCachedEpisodes} 集",
                    "闪存缓存" to "${bytes(stats.diskUsedBytes)} / ${bytes(stats.diskLimitBytes)}",
                    "正文预取累计" to bytes(stats.prefetchedBytes),
                    "切集策略" to EpisodeTransitionMode.fromId(draft.transitionModeId).shortTitle,
                )
            }
            runtimeRows.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(label, color = AdvancedLabMuted, fontSize = 11.sp, modifier = Modifier.weight(0.9f))
                    Text(value, color = AdvancedLabText, fontSize = 11.sp, modifier = Modifier.weight(1.1f))
                }
            }
            runtimeSummary.filterNot { (label, _) ->
                if (draft.cacheEngine == CacheEngineMode.CORE_DIRECT) {
                    label.contains("RAM", ignoreCase = true) || label.contains("闪存") || label.contains("正文预取")
                } else {
                    label.contains("Core Range", ignoreCase = true) || label.contains("Range 缓存")
                }
            }.forEach { (label, value) ->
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
            if (draft.cacheEngine == CacheEngineMode.DIRECT_RAM) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { onClearRamCache(); note = "已清理视频 RAM 缓存" },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF292315), contentColor = AdvancedLabGold),
                    modifier = Modifier.weight(1f),
                ) { Text("清 RAM", fontSize = 10.sp) }
                if (draft.diskModeId != DiskCacheMode.OFF.id) {
                    Button(
                        onClick = { onClearDiskCache(); note = "已清理明文视频闪存缓存" },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF292315), contentColor = AdvancedLabGold),
                        modifier = Modifier.weight(1f),
                    ) { Text("清闪存", fontSize = 10.sp) }
                }
            }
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
            }
            HorizontalDivider(color = AdvancedLabDivider)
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
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = {
                        draft = (if (draft.cacheEngine == CacheEngineMode.CORE_DIRECT) {
                            PlaybackLabConfig.forCoreDirectPreset(PlaybackLabPreset.DEFAULT)
                        } else {
                            PlaybackLabConfig.forPreset(PlaybackLabPreset.DEFAULT)
                        }).normalized()
                        note = "已恢复当前引擎的默认参数，点击“应用参数”后生效"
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
