package com.beixiaoguo.mobile.v2.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import android.app.ActivityManager
import android.content.Context
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beixiaoguo.domain.v2.LibraryPlaybackSettingsV2
import com.beixiaoguo.domain.v2.PlaybackLabProfileV2
import com.beixiaoguo.player.v2.EpisodeTransitionMode
import com.beixiaoguo.player.v2.PlaybackLabConfig
import com.beixiaoguo.player.v2.PlaybackLabStats
import com.beixiaoguo.player.v2.PlaybackLabStore
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

private val LabGoldV2 = Color(0xFFE1BF72)
private val LabBackgroundV2 = Color(0xFF101010)
private val LabPanelV2 = Color(0xFF1B1B1B)
private val LabTextV2 = Color(0xFFF4F0E7)
private val LabDividerV2 = Color(0xFF39332A)

private data class LabPresetV2(
    val id: String,
    val title: String,
    val badge: String = "",
    val summary: String,
    val profile: PlaybackLabProfileV2,
)
private val LabMutedV2 = Color(0xFFB7B7B7)

@Composable
internal fun PlaybackLabDialogV2(
    settings: LibraryPlaybackSettingsV2,
    runtimeStatus: String,
    onUpdateSettings: (LibraryPlaybackSettingsV2) -> Unit,
    onRefreshRuntimeStatus: () -> Unit,
    onDismiss: () -> Unit,
    onClearCatalogCache: (() -> Unit)? = null,
    onResetNetworkPool: (() -> Unit)? = null,
    onClearPreparedResources: (() -> Unit)? = null,
    onApplyNetworkProfile: ((forWifi: Boolean, profile: PlaybackLabProfileV2) -> Unit)? = null,
    legacyLabStore: PlaybackLabStore,
    onReadPlaybackLabStats: () -> PlaybackLabStats,
    onClearMediaRamCache: () -> Unit,
    onClearMediaDiskCache: () -> Unit,
    onClearHomeColdStartCache: () -> Unit,
) {
    val context = LocalContext.current
    val legacyLabState by legacyLabStore.state.collectAsState()
    var labStats by remember { mutableStateOf(onReadPlaybackLabStats()) }
    var editingWifi by remember { mutableStateOf(settings.activeNetworkIsWifi) }
    LaunchedEffect(settings.activeNetworkIsWifi, legacyLabStore) {
        legacyLabStore.setNetworkMode(settings.activeNetworkIsWifi)
        val saved = settings.profileFor(settings.activeNetworkIsWifi)
        val persistedLab = legacyLabStore.state.value.configFor(settings.activeNetworkIsWifi)
        if (persistedLab.profileId == "default") {
            legacyLabStore.update(
                persistedLab.copy(
                    profileId = "custom",
                    transitionModeId = if (saved.seamlessQueueEnabled) EpisodeTransitionMode.QUEUE.id else EpisodeTransitionMode.CLASSIC.id,
                    queueLeadSeconds = saved.queueLeadSeconds,
                    relayPrerenderFirstFrame = saved.warmupFirstFrameEnabled,
                    suppressControlsOnAutoNext = saved.suppressControlsOnAutoNext,
                ).normalized(),
                forWifi = settings.activeNetworkIsWifi,
            )
        }
    }
    LaunchedEffect(onReadPlaybackLabStats) {
        while (true) {
            labStats = runCatching { onReadPlaybackLabStats() }.getOrElse { labStats }
            delay(1_500L)
        }
    }
    val savedProfile = settings.profileFor(editingWifi)
    var draft by remember(editingWifi, savedProfile) { mutableStateOf(savedProfile) }
    val dirty = draft.normalized() != savedProfile
    var actionNote by remember { mutableStateOf("") }

    fun editProfile(transform: (PlaybackLabProfileV2) -> PlaybackLabProfileV2) {
        draft = transform(draft).normalized()
    }

    fun applyDraft(profile: PlaybackLabProfileV2 = draft) {
        val safe = profile.normalized()
        if (onApplyNetworkProfile != null) {
            onApplyNetworkProfile(editingWifi, safe)
        } else {
            onUpdateSettings(settings.withProfileFor(editingWifi, safe))
        }
        legacyLabStore.update(
            legacyLabState.configFor(editingWifi).copy(
                prewarmEnabled = safe.prewarmEnabled,
                delaySeconds = safe.resourcePrewarmDelaySeconds,
                resourceDepth = safe.resourcePrewarmDepth.coerceAtLeast(1),
                transitionModeId = if (safe.seamlessQueueEnabled) EpisodeTransitionMode.QUEUE.id else EpisodeTransitionMode.CLASSIC.id,
                queueLeadSeconds = safe.queueLeadSeconds,
                relayPrerenderFirstFrame = safe.warmupFirstFrameEnabled,
                suppressControlsOnAutoNext = safe.suppressControlsOnAutoNext,
            ).normalized(),
            forWifi = editingWifi,
        )
        draft = safe
        actionNote = "参数已应用并保存到${if (editingWifi) "Wi-Fi" else "移动数据"}配置"
    }

    val presets = remember {
        listOf(
            LabPresetV2(
                "default", "默认方案", "推荐",
                "自动清晰度、双槽首帧预热和 1 部资源预解析；连播提前 15 秒。",
                PlaybackLabProfileV2(),
            ),
            LabPresetV2(
                "optimized", "流畅优化",
                summary = "偏好 1080P，预解析 2 部，双槽首帧预热开启，队列提前 20 秒。",
                profile = PlaybackLabProfileV2(
                    preferredVariantLabel = "1080p", resourcePrewarmDepth = 2,
                    warmupFirstFrameEnabled = true, seamlessQueueEnabled = true, queueLeadSeconds = 20,
                ),
            ),
            LabPresetV2(
                "flagship", "旗舰性能",
                summary = "偏好原画，预解析 3 部，双槽首帧预热开启，队列提前 30 秒。",
                profile = PlaybackLabProfileV2(
                    preferredVariantLabel = "原画", resourcePrewarmDepth = 3,
                    warmupFirstFrameEnabled = true, seamlessQueueEnabled = true, queueLeadSeconds = 30,
                ),
            ),
            LabPresetV2(
                "saver", "省流稳定", "省流",
                "偏好 720P，关闭首页预解析和双槽首帧预热，减少后台请求。",
                PlaybackLabProfileV2(
                    preferredVariantLabel = "720p", prewarmEnabled = false, resourcePrewarmDepth = 0,
                    warmupFirstFrameEnabled = false, seamlessQueueEnabled = false, queueLeadSeconds = 15,
                ),
            ),
        )
    }
    val qualityOptions = listOf(
        "" to "自动",
        "360p" to "360P",
        "480p" to "480P",
        "540p" to "540P",
        "720p" to "720P",
        "1080p" to "1080P",
        "原画" to "原画",
    )
    val runtimeCards = remember(runtimeStatus) { buildHumanRuntimeSummaryV2(context, runtimeStatus) }
    val labSwitchColors = SwitchDefaults.colors(
        checkedThumbColor = LabBackgroundV2,
        checkedTrackColor = LabGoldV2,
        uncheckedThumbColor = LabMutedV2,
        uncheckedTrackColor = Color(0xFF2B2B2B),
        uncheckedBorderColor = Color(0xFF555555),
    )
    val labSliderColors = SliderDefaults.colors(
        thumbColor = LabGoldV2,
        activeTrackColor = LabGoldV2,
        inactiveTrackColor = Color(0xFF484848),
        activeTickColor = LabBackgroundV2,
        inactiveTickColor = Color(0xFF686868),
    )
    val isKnownQuality = qualityOptions.any { it.first.equals(draft.preferredVariantLabel, ignoreCase = true) }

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
                HorizontalDivider(color = LabDividerV2)
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text("一键方案", color = LabGoldV2, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    presets.forEach { preset ->
                        val selected = draft.normalized() == preset.profile.normalized()
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable {
                                draft = preset.profile.normalized()
                                actionNote = "已选择「${preset.title}」，点击底部“应用参数”后生效"
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) Color(0xFF292315) else LabPanelV2,
                            border = BorderStroke(1.dp, if (selected) LabGoldV2 else LabDividerV2),
                        ) {
                            Row(
                                Modifier.padding(13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    Modifier.size(34.dp).background(
                                        if (selected) Color(0xFF40351C) else Color(0xFF282828),
                                        RoundedCornerShape(10.dp),
                                    ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(if (selected) "✓" else "▶", color = if (selected) LabGoldV2 else LabMutedV2)
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(preset.title, color = if (selected) LabGoldV2 else LabTextV2,
                                            fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                        if (preset.badge.isNotBlank()) Text(preset.badge, color = LabMutedV2, fontSize = 10.sp)
                                    }
                                    Text(preset.summary, color = LabMutedV2, fontSize = 11.sp)
                                }
                                if (selected) Text(if (dirty) "待应用" else "已生效", color = LabGoldV2, fontSize = 12.sp)
                            }
                        }
                    }
                    HorizontalDivider(color = LabDividerV2)
                    Text("网络配置", color = LabGoldV2, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = editingWifi,
                            onClick = { if (!editingWifi) { editingWifi = true; actionNote = "正在编辑 Wi-Fi 配置" } },
                            label = { Text("Wi-Fi") },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = LabPanelV2,
                                labelColor = LabTextV2,
                                selectedContainerColor = Color(0xFF292315),
                                selectedLabelColor = LabGoldV2,
                            ),
                        )
                        FilterChip(
                            selected = !editingWifi,
                            onClick = { if (editingWifi) { editingWifi = false; actionNote = "正在编辑移动数据配置" } },
                            label = { Text("移动数据") },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = LabPanelV2,
                                labelColor = LabTextV2,
                                selectedContainerColor = Color(0xFF292315),
                                selectedLabelColor = LabGoldV2,
                            ),
                        )
                    }
                    Text(
                        if (editingWifi == settings.activeNetworkIsWifi) {
                            "当前系统网络：${if (settings.activeNetworkIsWifi) "Wi-Fi" else "移动数据"} · 正在编辑生效配置"
                        } else {
                            "当前系统网络：${if (settings.activeNetworkIsWifi) "Wi-Fi" else "移动数据"} · 本页只编辑另一种网络，切网后自动生效"
                        },
                        color = LabMutedV2,
                        fontSize = 11.sp,
                    )
                    HorizontalDivider(color = LabDividerV2)
                    Text("清晰度与默认倍速", color = LabGoldV2, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(qualityOptions, key = { it.first }) { (value, label) ->
                            FilterChip(
                                selected = draft.preferredVariantLabel.equals(value, ignoreCase = true),
                                onClick = { editProfile { it.copy(preferredVariantLabel = value) } },
                                label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = LabPanelV2,
                                    labelColor = LabTextV2,
                                    selectedContainerColor = Color(0xFF292315),
                                    selectedLabelColor = LabGoldV2,
                                ),
                            )
                        }
                        if (!isKnownQuality && draft.preferredVariantLabel.isNotBlank()) {
                            item(key = "custom-current-quality") {
                                FilterChip(
                                    selected = true,
                                    onClick = {},
                                    label = { Text("当前：${draft.preferredVariantLabel.take(24)}") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = LabPanelV2,
                                        labelColor = LabTextV2,
                                        selectedContainerColor = Color(0xFF292315),
                                        selectedLabelColor = LabGoldV2,
                                    ),
                                )
                            }
                        }
                    }
                    Text(
                        "此项只设置偏好标签；最终可用清晰度由当前 Core 返回的真实档位决定。",
                        color = LabMutedV2,
                        fontSize = 11.sp,
                    )
                    HorizontalDivider(color = LabDividerV2)
                    Text("Core 原生 Range 缓存", color = LabGoldV2, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("每路媒体流缓存上限")
                            Text(
                                "设置已注册及新注册 Core 代理流的原生 Range 缓存容量；不等同于应用层 RAM 字节缓存。",
                                color = LabMutedV2,
                                fontSize = 11.sp,
                            )
                        }
                        Text(
                            if (draft.coreRangeCacheLimitMiB == 0) "关闭"
                            else "${draft.coreRangeCacheLimitMiB} MiB / 流",
                            color = LabGoldV2,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Slider(
                        value = draft.coreRangeCacheLimitMiB.coerceIn(0, 8).toFloat(),
                        onValueChange = { value ->
                            editProfile { it.copy(coreRangeCacheLimitMiB = kotlin.math.round(value).toInt().coerceIn(0, 8)) }
                        },
                        valueRange = 0f..8f,
                        steps = 7,
                        colors = labSliderColors,
                    )
                    Text(
                        "0 = 清空并关闭 Core Range 缓存；1–8 MiB 为每路流上限。此项由 Core V2 原生 ABI 真实生效，不会开启 CENC/明文媒体磁盘缓存。",
                        color = LabMutedV2,
                        fontSize = 11.sp,
                    )
                    HorizontalDivider(color = LabDividerV2)
                    Text("播放策略", color = LabGoldV2, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("默认倍速")
                            Text("0.5× – 5.0×，应用于首页与正片播放", color = LabMutedV2, fontSize = 11.sp)
                        }
                        Text("${formatSpeedV2(draft.speed)}×", color = LabGoldV2, fontWeight = FontWeight.SemiBold)
                    }
                    Slider(
                        value = draft.speed.coerceIn(0.5f, 5f),
                        onValueChange = { value -> editProfile { it.copy(speed = kotlin.math.round(value * 10f) / 10f) } },
                        valueRange = 0.5f..5.0f,
                        steps = 44,
                        colors = labSliderColors,
                    )
                    HorizontalDivider(color = LabDividerV2)
                    Text("资源预热", color = LabGoldV2, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("主动预解析后续作品")
                            Text(
                                "只提前向 Core 解析后续作品的可播放资源，不下载整集视频；双槽首帧预热仍只作用于紧邻的下一部。",
                                fontSize = 11.sp,
                                color = LabMutedV2,
                            )
                        }
                        Switch(
                            checked = draft.prewarmEnabled,
                            onCheckedChange = { enabled ->
                                editProfile {
                                    it.copy(
                                        prewarmEnabled = enabled,
                                        resourcePrewarmDepth = if (enabled && it.resourcePrewarmDepth == 0) 1 else it.resourcePrewarmDepth,
                                        warmupFirstFrameEnabled = if (enabled) it.warmupFirstFrameEnabled else false,
                                    )
                                }
                            },
                            colors = labSwitchColors,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("双槽首帧预解码")
                            Text("让副 ExoPlayer 提前出下一条首帧；关闭后仍可预解析资源，但不请求副槽首帧。", fontSize = 11.sp, color = LabMutedV2)
                        }
                        Switch(
                            checked = draft.warmupFirstFrameEnabled && draft.prewarmEnabled,
                            enabled = draft.prewarmEnabled && draft.resourcePrewarmDepth > 0,
                            onCheckedChange = { enabled -> editProfile { it.copy(warmupFirstFrameEnabled = enabled) } },
                            colors = labSwitchColors,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("预解析深度", modifier = Modifier.weight(1f))
                        Text(
                            if (!draft.prewarmEnabled || draft.resourcePrewarmDepth == 0) "关闭"
                            else "${draft.resourcePrewarmDepth} 部",
                            color = LabGoldV2,
                        )
                    }
                    Slider(
                        value = draft.resourcePrewarmDepth.coerceIn(0, 3).toFloat(),
                        onValueChange = { value ->
                            val depth = kotlin.math.round(value).toInt().coerceIn(0, 3)
                            editProfile {
                                it.copy(
                                    resourcePrewarmDepth = depth,
                                    prewarmEnabled = depth > 0,
                                    warmupFirstFrameEnabled = if (depth > 0) it.warmupFirstFrameEnabled else false,
                                )
                            }
                        },
                        valueRange = 0f..3f,
                        steps = 2,
                        enabled = draft.prewarmEnabled,
                        colors = labSliderColors,
                    )
                    Text("0 = 关闭；1–3 = 预解析当前作品后最多 1–3 部。提前解析会增加瞬时 Core 请求和保留的流注册数量。", color = LabMutedV2, fontSize = 11.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("预热延迟", modifier = Modifier.weight(1f))
                        Text(
                            if (!draft.prewarmEnabled) "未启用"
                            else if (draft.resourcePrewarmDelaySeconds == 0) "立即"
                            else "${draft.resourcePrewarmDelaySeconds} 秒",
                            color = LabGoldV2,
                        )
                    }
                    Slider(
                        value = draft.resourcePrewarmDelaySeconds.coerceIn(0, 60).toFloat(),
                        onValueChange = { value -> editProfile { it.copy(resourcePrewarmDelaySeconds = kotlin.math.round(value).toInt().coerceIn(0, 60)) } },
                        valueRange = 0f..60f,
                        steps = 59,
                        enabled = draft.prewarmEnabled,
                        colors = labSliderColors,
                    )
                    Text("延迟只影响 Feed 后续作品资源解析的启动时间，不延迟当前作品起播。0 秒保持 V2 原有的立即预热行为。", color = LabMutedV2, fontSize = 11.sp)
                    HorizontalDivider(color = LabDividerV2)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("自动连播")
                            Text("播放到结尾后自动衔接下一集", fontSize = 11.sp, color = LabMutedV2)
                        }
                        Switch(checked = draft.autoplay, onCheckedChange = { value ->
                            editProfile { it.copy(autoplay = value, seamlessQueueEnabled = if (value) it.seamlessQueueEnabled else false) }
                        }, colors = labSwitchColors)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("无缝队列预排")
                            Text("播放到结尾前，通过 Core V2 预解析下一集并进入同一播放器队列。", fontSize = 11.sp, color = LabMutedV2)
                        }
                        Switch(
                            checked = draft.seamlessQueueEnabled && draft.autoplay,
                            enabled = draft.autoplay,
                            onCheckedChange = { enabled -> editProfile { it.copy(seamlessQueueEnabled = enabled) } },
                            colors = labSwitchColors,
                        )
                    }
                    if (draft.autoplay && draft.seamlessQueueEnabled) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("队列提前入队时间", modifier = Modifier.weight(1f))
                            Text(if (draft.queueLeadSeconds == 0) "资源就绪即入队" else "距结尾 ${draft.queueLeadSeconds} 秒", color = LabGoldV2, fontWeight = FontWeight.SemiBold)
                        }
                        Slider(
                            value = draft.queueLeadSeconds.coerceIn(0, 120).toFloat(),
                            onValueChange = { value ->
                                editProfile { it.copy(queueLeadSeconds = kotlin.math.round(value).toInt().coerceIn(0, 120)) }
                            },
                            valueRange = 0f..120f,
                            steps = 119,
                            colors = labSliderColors,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("自动连播时隐藏控制栏")
                            Text("下一集开始时减少界面打扰", fontSize = 11.sp, color = LabMutedV2)
                        }
                        Switch(checked = draft.suppressControlsOnAutoNext, onCheckedChange = { value -> editProfile { it.copy(suppressControlsOnAutoNext = value) } }, colors = labSwitchColors)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("弹幕", modifier = Modifier.weight(1f))
                        Switch(checked = draft.danmakuEnabled, onCheckedChange = { value -> editProfile { it.copy(danmakuEnabled = value) } }, colors = labSwitchColors)
                    }
                    HorizontalDivider(color = LabDividerV2)
                    Text("实时运行状态（Core V2 · 双槽池）", color = LabGoldV2, fontWeight = FontWeight.SemiBold)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = LabPanelV2,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, LabDividerV2),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            runtimeCards.forEach { (label, value) ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(label, color = LabMutedV2, fontSize = 11.sp, modifier = Modifier.weight(0.8f))
                                    Text(value, color = LabTextV2, fontSize = 11.sp, fontWeight = FontWeight.Medium,
                                        modifier = Modifier.weight(1.2f))
                                }
                            }
                            HorizontalDivider(color = LabDividerV2)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { onRefreshRuntimeStatus(); actionNote = "已请求刷新实时状态" },
                                    modifier = Modifier.weight(1f),
                                    border = BorderStroke(1.dp, LabDividerV2),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = LabGoldV2),
                                ) { Text("刷新状态", fontSize = 11.sp, maxLines = 1) }
                                if (onClearPreparedResources != null) OutlinedButton(
                                    onClick = { onClearPreparedResources(); actionNote = "已清理当前未播放的预热资源" },
                                    modifier = Modifier.weight(1f),
                                    border = BorderStroke(1.dp, LabDividerV2),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = LabTextV2),
                                ) { Text("清预热流", fontSize = 11.sp, maxLines = 1) }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (onClearCatalogCache != null) OutlinedButton(
                                    onClick = { onClearCatalogCache(); actionNote = "已清理内存目录缓存" },
                                    modifier = Modifier.weight(1f),
                                    border = BorderStroke(1.dp, LabDividerV2),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = LabTextV2),
                                ) { Text("清目录缓存", fontSize = 11.sp, maxLines = 1) }
                                if (onResetNetworkPool != null) OutlinedButton(
                                    onClick = { onResetNetworkPool(); actionNote = "已请求重置 Core 网络池" },
                                    modifier = Modifier.weight(1f),
                                    border = BorderStroke(1.dp, LabDividerV2),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = LabTextV2),
                                ) { Text("重置网络池", fontSize = 11.sp, maxLines = 1) }
                            }
                        }
                    }
                    HorizontalDivider(color = LabDividerV2)
                    PlaybackLabAdvancedControlsV2(
                        config = legacyLabState.configFor(editingWifi),
                        stats = labStats,
                        onApply = { next ->
                            val safe = next.normalized()
                            legacyLabStore.update(safe, forWifi = editingWifi)
                            val nextProfile = savedProfile.copy(
                                prewarmEnabled = safe.prewarmEnabled,
                                resourcePrewarmDelaySeconds = safe.delaySeconds,
                                resourcePrewarmDepth = if (safe.prewarmEnabled) safe.resourceDepth.coerceIn(1, 3) else 0,
                                seamlessQueueEnabled = safe.transitionModeId != EpisodeTransitionMode.CLASSIC.id,
                                warmupFirstFrameEnabled = safe.relayPrerenderFirstFrame,
                                queueLeadSeconds = if (safe.transitionModeId == EpisodeTransitionMode.DUAL_RELAY.id) {
                                    safe.relayLeadSeconds.coerceIn(3, 60)
                                } else safe.queueLeadSeconds.coerceIn(0, 120),
                                suppressControlsOnAutoNext = safe.suppressControlsOnAutoNext,
                            ).normalized()
                            if (onApplyNetworkProfile != null) onApplyNetworkProfile(editingWifi, nextProfile)
                            else onUpdateSettings(settings.withProfileFor(editingWifi, nextProfile))
                            draft = nextProfile
                            actionNote = "高级缓存与连播参数已应用到${if (editingWifi) "Wi-Fi" else "移动数据"}配置"
                        },
                        onClearRam = onClearMediaRamCache,
                        onClearDisk = onClearMediaDiskCache,
                        onClearPreparedResources = { onClearPreparedResources?.invoke() },
                        onClearHomeSnapshot = onClearHomeColdStartCache,
                    )
                    if (actionNote.isNotBlank()) Text(actionNote, color = LabGoldV2, fontSize = 11.sp)
                }
                HorizontalDivider(color = LabDividerV2)
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = {
                            draft = PlaybackLabProfileV2()
                            actionNote = "已将当前网络配置恢复为默认草稿，尚未应用"
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = LabMutedV2),
                    ) { Text("恢复默认") }
                    Button(
                        onClick = { applyDraft() },
                        enabled = dirty,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LabGoldV2,
                            contentColor = LabBackgroundV2,
                            disabledContainerColor = Color(0xFF353535),
                            disabledContentColor = LabMutedV2,
                        ),
                    ) { Text(if (dirty) "应用参数" else "已生效") }
                }
                if (dirty) {
                    Text("存在尚未应用的修改", modifier = Modifier.align(Alignment.End).padding(top = 2.dp),
                        color = LabGoldV2, fontSize = 10.sp)
                }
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
    // Streams are the per-stream counters; summing them avoids showing only the last stream.
    val cachedBytes = sumStreamLong("range_cache_bytes")
        ?: range?.optLong("cached_bytes", -1L)?.takeIf { it >= 0L }
        ?: proxy?.optLong("range_cache_bytes", -1L)?.takeIf { it >= 0L }
    val rangeHits = sumStreamLong("range_cache_hits")
        ?: range?.optLong("hits", -1L)?.takeIf { it >= 0L }
        ?: proxy?.optLong("range_cache_hits", -1L)?.takeIf { it >= 0L }
    val rangeMisses = sumStreamLong("range_cache_misses")
        ?: range?.optLong("misses", -1L)?.takeIf { it >= 0L }
        ?: proxy?.optLong("range_cache_misses", -1L)?.takeIf { it >= 0L }
    val actualRangeLimitBytes = sumStreamLong("range_cache_limit_bytes")
        ?: proxy?.optLong("range_cache_limit_bytes", -1L)?.takeIf { it >= 0L }
    val configuredRangeLimitBytes = root.optLong("coreRangeCacheLimitConfiguredBytes", -1L).takeIf { it >= 0L }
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
        "Core 并发代理" to "活动流 $activeStreams / $maxStreams",
        "Range 缓存" to "${cachedBytes?.let { String.format(Locale.ROOT, "%.0f KiB", it / 1024.0) } ?: "—"} · 命中 ${rangeHits?.toString() ?: "—"} · 未命中 ${rangeMisses?.toString() ?: "—"}",
        "Core Range 上限" to "${actualRangeLimitBytes?.let(::mib) ?: "运行时未报告"} · 配置 ${configuredRangeLimitBytes?.let { "${mib(it)} / 流" } ?: "—"}",
        "Core Range 配置状态" to (rangeCacheWarning ?: "已应用；以各流运行时状态为准"),
        "设备物理内存" to memoryText,
    )
}
