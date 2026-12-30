package com.beixiaoguo.mobile.v2.ui

import android.app.ActivityManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.beixiaoguo.domain.v2.LibraryPlaybackSettingsV2
import com.beixiaoguo.domain.v2.PlaybackLabProfileV2
import com.beixiaoguo.player.v2.PlaybackLabConfig
import com.beixiaoguo.player.v2.PlaybackLabStats
import com.beixiaoguo.player.v2.PlaybackLabStore
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.util.Locale

private val LabGoldV2 = Color(0xFFE1BF72)
private val LabBackgroundV2 = Color(0xFF101010)
private val LabPanelV2 = Color(0xFF1B1B1B)
private val LabTextV2 = Color(0xFFF4F0E7)
private val LabMutedV2 = Color(0xFFB7B7B7)
private val LabDividerV2 = Color(0xFF39332A)

@Composable
internal fun PlaybackLabDialogV2(
    settings: LibraryPlaybackSettingsV2,
    activeNetworkIsWifi: Boolean,
    runtimeStatus: String,
    labStore: PlaybackLabStore,
    onApplyConfig: (forWifi: Boolean, config: PlaybackLabConfig) -> Unit,
    onRefreshRuntimeStatus: () -> Unit,
    onDismiss: () -> Unit,
    onClearCatalogCache: () -> Unit,
    onClearRamCache: () -> Unit,
    onClearDiskCache: () -> Unit,
    onResetNetworkPool: () -> Unit,
    onClearPreparedResources: () -> Unit,
    onReadPlaybackLabStats: () -> PlaybackLabStats,
    onClearHomeColdStartCache: () -> Unit,
) {
    val context = LocalContext.current
    val labState by labStore.state.collectAsState()
    var editingWifi by remember { mutableStateOf(activeNetworkIsWifi) }
    var labStats by remember { mutableStateOf(onReadPlaybackLabStats()) }
    val runtimeSummary = remember(runtimeStatus) { buildHumanRuntimeSummaryV2(context, runtimeStatus) }

    LaunchedEffect(activeNetworkIsWifi) {
        editingWifi = activeNetworkIsWifi
        labStore.setNetworkMode(activeNetworkIsWifi)
    }
    // One-time migration from previously saved technical settings; after migration the lab store is authoritative.
    LaunchedEffect(settings, labState, labStore) {
        listOf(true, false).forEach { wifi ->
            val legacy = settings.profileFor(wifi)
            val current = labStore.state.value.configFor(wifi)
            if (!current.settingsMigrationComplete) {
                val legacyDefaults = PlaybackLabProfileV2()
                val hasLegacyOverrides =
                    legacy.coreRangeCacheLimitMiB != legacyDefaults.coreRangeCacheLimitMiB ||
                    legacy.coreNativeTotalCacheMiB != legacyDefaults.coreNativeTotalCacheMiB ||
                    legacy.coreProxyMaxActiveStreams != legacyDefaults.coreProxyMaxActiveStreams ||
                    legacy.preferredVariantLabel != legacyDefaults.preferredVariantLabel ||
                    legacy.prewarmEnabled != legacyDefaults.prewarmEnabled ||
                    legacy.resourcePrewarmDepth != legacyDefaults.resourcePrewarmDepth ||
                    legacy.resourcePrewarmDelaySeconds != legacyDefaults.resourcePrewarmDelaySeconds ||
                    legacy.warmupFirstFrameEnabled != legacyDefaults.warmupFirstFrameEnabled ||
                    legacy.seamlessQueueEnabled != legacyDefaults.seamlessQueueEnabled ||
                    legacy.queueLeadSeconds != legacyDefaults.queueLeadSeconds ||
                    legacy.suppressControlsOnAutoNext != legacyDefaults.suppressControlsOnAutoNext
                val migrated = if (hasLegacyOverrides) {
                    current.copy(
                        profileId = "custom",
                        settingsMigrationComplete = true,
                        coreRangeCacheLimitMiB = legacy.coreRangeCacheLimitMiB,
                        coreNativeTotalCacheMiB = legacy.coreNativeTotalCacheMiB,
                        coreProxyMaxActiveStreams = legacy.coreProxyMaxActiveStreams,
                        preferredVariantLabel = legacy.preferredVariantLabel,
                        prewarmEnabled = legacy.prewarmEnabled,
                        resourceDepth = legacy.resourcePrewarmDepth.coerceIn(1, 3),
                        delaySeconds = legacy.resourcePrewarmDelaySeconds.coerceIn(0, 60),
                        relayPrerenderFirstFrame = legacy.warmupFirstFrameEnabled,
                        transitionModeId = if (legacy.seamlessQueueEnabled) "queue" else "classic",
                        queueLeadSeconds = legacy.queueLeadSeconds.coerceIn(0, 120),
                        suppressControlsOnAutoNext = legacy.suppressControlsOnAutoNext,
                    ).normalized()
                } else {
                    current.copy(settingsMigrationComplete = true).normalized()
                }
                labStore.update(migrated, forWifi = wifi)
            }
        }
    }
    LaunchedEffect(onReadPlaybackLabStats) {
        while (true) {
            labStats = runCatching { onReadPlaybackLabStats() }.getOrElse { labStats }
            delay(1_500L)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.96f).fillMaxHeight(0.94f).widthIn(max = 820.dp),
            color = LabBackgroundV2,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, LabDividerV2),
        ) {
            Column(Modifier.fillMaxWidth().fillMaxHeight().padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("播放实验室", color = LabGoldV2, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                        Text("PLAYBACK LAB · CORE V2", color = LabMutedV2, fontSize = 10.sp)
                    }
                    TextButton(onClick = onDismiss) { Text("关闭", color = LabTextV2) }
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(false to "移动数据模式", true to "Wi-Fi 模式").forEach { (wifi, title) ->
                        val selected = editingWifi == wifi
                        Surface(
                            modifier = Modifier.weight(1f).clickable { editingWifi = wifi },
                            color = if (selected) Color(0xFF292315) else LabPanelV2,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (selected) LabGoldV2 else LabDividerV2),
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(title, color = if (selected) LabGoldV2 else LabTextV2, fontWeight = FontWeight.SemiBold)
                                Text(
                                    if (selected) "正在编辑此配置" else if (activeNetworkIsWifi == wifi) "当前系统网络" else "点击编辑",
                                    color = LabMutedV2, fontSize = 10.sp,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                PlaybackLabControlsV2(
                    config = labState.configFor(editingWifi),
                    stats = labStats,
                    runtimeSummary = runtimeSummary,
                    onApply = { config -> onApplyConfig(editingWifi, config.copy(settingsMigrationComplete = true)) },
                    onRefreshRuntimeStatus = onRefreshRuntimeStatus,
                    onClearCatalogCache = onClearCatalogCache,
                    onClearRamCache = onClearRamCache,
                    onClearDiskCache = onClearDiskCache,
                    onResetNetworkPool = onResetNetworkPool,
                    onClearPreparedResources = onClearPreparedResources,
                    onClearHomeSnapshot = onClearHomeColdStartCache,
                    networkConfigIsWifi = editingWifi,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        }
    }
}

private fun buildHumanRuntimeSummaryV2(context: Context, raw: String): List<Pair<String, String>> {
    val root = runCatching { JSONObject(raw) }.getOrNull()
        ?: return listOf("运行状态" to "暂无可解析数据")
    val pool = root.optJSONObject("playerPool")
    val proxy = root.optJSONObject("mediaProxyStatus")
    val diagnostics = proxy?.optJSONObject("diagnostics")
    val range = diagnostics?.optJSONObject("range_cache")
    val streams = proxy?.optJSONArray("streams")
    val memory = ActivityManager.MemoryInfo()
    (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.getMemoryInfo(memory)
    fun gib(value: Long): String =
        if (value <= 0L) "—" else String.format(Locale.ROOT, "%.1f GiB", value / (1024.0 * 1024.0 * 1024.0))
    val isPlaying = root.optBoolean("playing", false)
    val decoder = root.optString("decoder").takeIf { it.isNotBlank() && it != "null" } ?: "未知"
    val decoderHardware = when (root.opt("decoderHardware")) {
        true -> "硬解"
        false -> "软解"
        else -> "未知"
    }
    val codec = root.optString("codec").takeIf { it.isNotBlank() && it != "null" } ?: "自动"
    val playbackSpeed = root.optDouble("playbackSpeed", 1.0)
        .takeIf { it.isFinite() && it > 0.0 } ?: 1.0
    val bufferedAheadMs = root.optLong("bufferedAheadMs", -1L).takeIf { it >= 0L }
    val droppedVideoFrames = root.optLong("droppedVideoFrames", -1L).takeIf { it >= 0L }
    val rebufferCount = root.optInt("rebufferCount", -1).takeIf { it >= 0 }
    val mainFrame = if (pool?.optBoolean("activeFirstFrame", false) == true) "已出首帧" else "等待首帧"
    val warmup = when (pool?.optString("warmupState").orEmpty()) {
        "ready" -> "副槽首帧已就绪"
        "warming" -> "副槽预热中"
        else -> "副槽空闲"
    }
    val lastWarmupLatencyMs = pool?.optLong("lastSwitchLatencyMs", -1L) ?: -1L
    val activeStreams = proxy?.optInt("active_streams", -1)?.takeIf { it >= 0 }?.toString() ?: "—"
    val maxStreams = proxy?.optInt("max_active_streams", -1)?.takeIf { it >= 0 }?.toString() ?: "—"
    fun sumStreamLong(key: String): Long? {
        if (streams == null || streams.length() == 0) return null
        var sum = 0L
        var found = false
        for (i in 0 until streams.length()) {
            val value = streams.optJSONObject(i)?.optLong(key, -1L) ?: -1L
            if (value >= 0L) {
                sum = if (Long.MAX_VALUE - sum < value) Long.MAX_VALUE else sum + value
                found = true
            }
        }
        return if (found) sum else null
    }
    fun maxStreamLong(key: String): Long? {
        if (streams == null || streams.length() == 0) return null
        var maximum = Long.MIN_VALUE
        var found = false
        for (i in 0 until streams.length()) {
            val value = streams.optJSONObject(i)?.optLong(key, -1L) ?: -1L
            if (value >= 0L) {
                maximum = maxOf(maximum, value)
                found = true
            }
        }
        return if (found) maximum else null
    }
    // Byte counters are aggregate totals; Range limit is a per-stream cap, never a sum.
    val cachedBytes = sumStreamLong("range_cache_bytes")
        ?: range?.optLong("cached_bytes", -1L)?.takeIf { it >= 0L }
        ?: proxy?.optLong("range_cache_bytes", -1L)?.takeIf { it >= 0L }
    val rangeHits = sumStreamLong("range_cache_hits")
        ?: range?.optLong("hits", -1L)?.takeIf { it >= 0L }
        ?: proxy?.optLong("range_cache_hits", -1L)?.takeIf { it >= 0L }
    val rangeMisses = sumStreamLong("range_cache_misses")
        ?: range?.optLong("misses", -1L)?.takeIf { it >= 0L }
        ?: proxy?.optLong("range_cache_misses", -1L)?.takeIf { it >= 0L }
    val actualRangeLimitBytes = proxy?.optLong("range_cache_per_stream_limit_bytes", -1L)?.takeIf { it >= 0L }
        ?: maxStreamLong("range_cache_limit_bytes")
        ?: proxy?.optLong("range_cache_limit_bytes", -1L)?.takeIf { it >= 0L }
    val configuredRangeLimitBytes = root.optLong("coreRangeCacheLimitConfiguredBytes", -1L).takeIf { it >= 0L }
    val globalCacheUsedBytes = proxy?.optLong("range_cache_total_bytes", -1L)?.takeIf { it >= 0L }
    val globalCacheLimitBytes = proxy?.optLong("range_cache_total_limit_bytes", -1L)?.takeIf { it >= 0L }
    val rangeCacheWarning = root.optString("coreRangeCacheWarning").takeIf { it.isNotBlank() && it != "null" }
    fun mib(value: Long): String = String.format(Locale.ROOT, "%.1f MiB", value / (1024.0 * 1024.0))
    val memoryText = if (memory.totalMem > 0L) {
        "${gib(memory.availMem)} 可用 / ${gib(memory.totalMem)} 总计"
    } else "系统未提供内存统计"
    return listOf(
        "播放 / 解码" to "${if (isPlaying) "播放中" else "暂停或待机"} · $decoder（$decoderHardware）/ $codec",
        "倍速 / 缓冲" to "${String.format(Locale.ROOT, "%.2fx", playbackSpeed)} · ${bufferedAheadMs?.let { "$it ms" } ?: "—"}",
        "丢帧 / 重缓冲" to "${droppedVideoFrames?.toString() ?: "—"} / ${rebufferCount?.toString() ?: "—"}",
        "主槽 / 副槽" to "$mainFrame · $warmup",
        "上次切槽交接耗时" to if (lastWarmupLatencyMs >= 0L) "$lastWarmupLatencyMs ms" else "暂无记录",
        "Core 并发代理" to "活动流 $activeStreams / $maxStreams",
        "Range 缓存" to "${cachedBytes?.let { String.format(Locale.ROOT, "%.0f KiB", it / 1024.0) } ?: "—"} · 命中 ${rangeHits?.toString() ?: "—"} · 未命中 ${rangeMisses?.toString() ?: "—"}",
        "Core Range 上限" to "${actualRangeLimitBytes?.let(::mib) ?: "运行时未报告"} · 配置 ${configuredRangeLimitBytes?.let { "${mib(it)} / 流" } ?: "—"}",
        "Core 全局缓存" to "${globalCacheUsedBytes?.let(::mib) ?: "—"} / ${globalCacheLimitBytes?.let(::mib) ?: "—"}",
        "Core Range 配置状态" to (rangeCacheWarning ?: "已应用；以各流运行时状态为准"),
        "设备物理内存" to memoryText,
    )
}
