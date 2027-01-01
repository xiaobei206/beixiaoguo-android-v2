package com.beixiaoguo.mobile.v2.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.beixiaoguo.player.v2.HandoffDeviceV2
import kotlinx.coroutines.launch

@Composable
internal fun DiagnosticsCenterDialogV2(
    report: String,
    onCopy: (String) -> Unit,
    onExport: (String) -> Unit,
    onShare: (String) -> Unit,
    onShowDecoders: () -> Unit,
    onDismiss: () -> Unit,
    targets: List<HandoffDeviceV2> = emptyList(),
    sendStatus: String = "",
    exportStatus: String = "",
    onSendToPhone: (HandoffDeviceV2, String) -> Unit = { _, _ -> },
    onRunSelfCheck: (suspend ((String) -> Unit) -> String)? = null,
    crashDiagnosticsEnabled: Boolean = false,
    onCrashDiagnosticsEnabledChange: (Boolean) -> Unit = {},
    onExportCrashDiagnostics: (String?) -> Unit = {},
    onClearCrashDiagnostics: suspend () -> Boolean = { false },
) {
    val scope = rememberCoroutineScope()
    var showLanPeers by remember { mutableStateOf(false) }
    var checkBusy by remember { mutableStateOf(false) }
    var checkStatus by remember { mutableStateOf("") }
    var localNotice by remember { mutableStateOf("") }
    var selfCheckResult by remember { mutableStateOf("") }
    var detailedLog by remember { mutableStateOf(false) }
    val gold = Color(0xFFE1BF72)
    val panelColor = Color(0xFF1B1B1B)
    val mutedColor = Color(0xFFB7B7B7)
    val dividerColor = Color(0xFF39332A)
    val textColor = Color(0xFFF4F0E7)
    val outlinedColors = ButtonDefaults.outlinedButtonColors(contentColor = textColor)
    val outlinedBorder = BorderStroke(1.dp, dividerColor)
    val healthSummary = remember(report) {
        val root = runCatching { org.json.JSONObject(report) }.getOrNull()
        val pool = root?.optJSONObject("playerPool")
        listOf(
            "播放状态" to if (root?.optBoolean("playing", false) == true) "播放中" else "未在播放",
            "当前进度" to "${(root?.optLong("positionMs", 0L) ?: 0L).coerceAtLeast(0L) / 1000L}s",
            "首帧状态" to if (pool?.optBoolean("activeFirstFrame", false) == true) "已渲染" else "待渲染",
            "解码器" to root?.optString("decoder").orEmpty().ifBlank { "暂无数据" }.take(48),
        )
    }
    val fullReport = remember(report, selfCheckResult) {
        val formatted = runCatching { org.json.JSONObject(report).toString(2) }.getOrDefault(report)
        if (selfCheckResult.isBlank()) formatted
        else "[ACTIVE_SELF_CHECK]\n$selfCheckResult\n\n[CORE_V2_SNAPSHOT]\n$formatted"
    }
    val prettyReport = remember(fullReport, detailedLog) {
        if (detailedLog) fullReport else {
            val lines = fullReport.lines()
            lines.take(32).joinToString("\n") + if (lines.size > 32) "\n… 精简模式隐藏了其余 ${lines.size - 32} 行，请切换详尽模式。" else ""
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        PlayerTheme {
        Surface(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.94f).padding(8.dp),
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF101010),
            contentColor = textColor,
        ) {
            Column(
                Modifier.fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "诊断与日志中心",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFE1BF72),
                        )
                        Text(
                            "Core V2 ABI v2 · 仅本机脱敏保存，不会自动上传",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFB7B7B7),
                        )
                    }
                    TextButton(onClick = onDismiss) { Text("关闭", color = Color(0xFFE1BF72)) }
                }
                // 2×2 equal-width runtime overview cards.
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    healthSummary.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { (label, value) ->
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    color = panelColor,
                                ) {
                                    Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                        Text(label, color = mutedColor, fontSize = 10.sp, maxLines = 1)
                                        Text(value, color = gold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }

                // Dedicated opt-in crash and memory recorder card.
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = panelColor,
                    border = BorderStroke(1.dp, if (crashDiagnosticsEnabled) gold.copy(alpha = 0.55f) else Color(0xFF2C2C2C)),
                ) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("闪退与内存专项检测", color = Color(0xFFF4F0E7), fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold)
                                Text(
                                    if (crashDiagnosticsEnabled) "已开启 · 播放时定期采样堆/PSS 与异常"
                                    else "已关闭 · 不做后台采样或诊断写盘，排查闪退时再开启",
                                    color = mutedColor, fontSize = 10.sp,
                                )
                            }
                            Switch(
                                checked = crashDiagnosticsEnabled,
                                onCheckedChange = { next ->
                                    onCrashDiagnosticsEnabledChange(next)
                                    localNotice = if (next) "已开启闪退与内存专项检测" else "已关闭专项检测（历史记录已保留）"
                                },
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { localNotice = ""; onExportCrashDiagnostics(report) },
                                colors = outlinedColors,
                                border = outlinedBorder,
                                modifier = Modifier.weight(1f).heightIn(min = 36.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            ) { Text("导出专项报告", fontSize = 12.sp, maxLines = 1) }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val cleared = runCatching { onClearCrashDiagnostics() }.getOrDefault(false)
                                        localNotice = if (cleared) "已清空本机闪退与内存记录" else "清空专项记录失败"
                                    }
                                },
                                colors = outlinedColors,
                                border = outlinedBorder,
                                modifier = Modifier.weight(1f).heightIn(min = 36.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            ) { Text("清空记录", fontSize = 12.sp, maxLines = 1) }
                        }
                    }
                }

                // Main tools: one primary health check and one secondary decoder action.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onRunSelfCheck != null) {
                        Button(
                            enabled = !checkBusy,
                            onClick = {
                                checkBusy = true
                                checkStatus = "正在执行只读全面体检…"
                                scope.launch {
                                    val result = runCatching { onRunSelfCheck { progress -> checkStatus = progress } }
                                    checkBusy = false
                                    result.fold(
                                        onSuccess = { selfCheckResult = it; checkStatus = "全面体检完成" },
                                        onFailure = { checkStatus = "体检失败：" + it.javaClass.simpleName },
                                    )
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = gold, contentColor = Color(0xFF101010)),
                            modifier = Modifier.weight(1f).heightIn(min = 38.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        ) { Text(if (checkBusy) "体检中…" else "一键全面体检", fontSize = 12.sp, maxLines = 1) }
                    }
                    OutlinedButton(
                        onClick = onShowDecoders,
                        colors = outlinedColors,
                        border = outlinedBorder,
                        modifier = Modifier.weight(1f).heightIn(min = 38.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) { Text("解码器详情", fontSize = 12.sp, maxLines = 1) }
                }

                // Four compact report actions with equal widths.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { onCopy(fullReport); localNotice = "诊断报告已复制" },
                        colors = outlinedColors,
                        border = outlinedBorder,
                        modifier = Modifier.weight(1f).heightIn(min = 34.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)) { Text("复制", fontSize = 12.sp, maxLines = 1) }
                    OutlinedButton(onClick = { onExport(fullReport) },
                        colors = outlinedColors,
                        border = outlinedBorder,
                        modifier = Modifier.weight(1f).heightIn(min = 34.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)) { Text("导出", fontSize = 12.sp, maxLines = 1) }
                    OutlinedButton(onClick = { onShare(fullReport) },
                        colors = outlinedColors,
                        border = outlinedBorder,
                        modifier = Modifier.weight(1f).heightIn(min = 34.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)) { Text("分享", fontSize = 12.sp, maxLines = 1) }
                    OutlinedButton(onClick = { showLanPeers = !showLanPeers },
                        colors = outlinedColors,
                        border = outlinedBorder,
                        modifier = Modifier.weight(1f).heightIn(min = 34.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)) {
                        Text(if (showLanPeers) "收起" else "局域网", fontSize = 12.sp, maxLines = 1)
                    }
                }

                val feedback = listOf(checkStatus, exportStatus, sendStatus, localNotice)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                if (feedback.isNotBlank()) {
                    Text(feedback, color = gold, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }

                if (showLanPeers) Surface(
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = panelColor,
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("局域网诊断接收端（${targets.size}）", color = gold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        if (targets.isEmpty()) Text(
                            "暂未发现已开启「接收诊断」的手机，请确认接收端已开启且处于同一局域网。",
                            color = mutedColor, fontSize = 11.sp,
                        ) else LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(targets, key = { it.deviceId }) { target ->
                                OutlinedButton(
                                    onClick = { onSendToPhone(target, fullReport) },
                                    colors = outlinedColors,
                                    border = outlinedBorder,
                                ) {
                                    Text("发送到 ${target.displayName}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = dividerColor)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("诊断日志", color = mutedColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = { detailedLog = !detailedLog },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.heightIn(min = 28.dp),
                    ) { Text(if (detailedLog) "切换精简" else "切换详尽", color = gold, fontSize = 11.sp) }
                }
                Text(
                    prettyReport,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                        .background(Color(0xFF0B0D10), RoundedCornerShape(10.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp),
                    color = Color(0xFFD7E2D9),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                )
            }
        }
        }
    }
}
