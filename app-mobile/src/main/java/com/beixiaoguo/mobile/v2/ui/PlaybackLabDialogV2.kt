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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beixiaoguo.domain.v2.LibraryPlaybackSettingsV2
import com.beixiaoguo.domain.v2.PlaybackLabProfileV2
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
) {
    val context = LocalContext.current
    var editingWifi by remember(settings.activeNetworkIsWifi) { mutableStateOf(settings.activeNetworkIsWifi) }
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
                        val selected = draft == preset.profile && !dirty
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
                                if (selected) Text("已选", color = LabGoldV2, fontSize = 12.sp)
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
                    Text(
                        "缓存边界：当前 V2 Core 不开放动态调整代理 RAM/闪存缓存容量的接口；受保护 CENC 媒体不会由此页面设置为磁盘缓存，避免出现看似可调、实际不生效的假参数。",
                        color = LabMutedV2,
                        fontSize = 11.sp,
                    )
                    HorizontalDivider(color = LabDividerV2)
                    Text("播放策略", color = LabGoldV2, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("默认倍速")
                            Text("${"%.1f".format(Locale.ROOT, draft.speed)}×", color = LabGoldV2, fontSize = 12.sp)
                        }
                        Text("${"%.1f".format(Locale.ROOT, draft.speed.coerceIn(0.5f, 5f))}×", color = LabTextV2)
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
                            Text("距结尾 ${draft.queueLeadSeconds} 秒", color = LabGoldV2, fontWeight = FontWeight.SemiBold)
                        }
                        Slider(
                            value = draft.queueLeadSeconds.coerceIn(5, 45).toFloat(),
                            onValueChange = { value ->
                                editProfile { it.copy(queueLeadSeconds = kotlin.math.round(value).toInt().coerceIn(5, 45)) }
                            },
                            valueRange = 5f..45f,
                            steps = 39,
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
