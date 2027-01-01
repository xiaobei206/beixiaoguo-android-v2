package com.beixiaoguo.mobile.v2.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.beixiaoguo.player.v2.HandoffDeviceV2
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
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
    onSendToPhone: (HandoffDeviceV2, String) -> Unit = { _, _ -> },
    onRunSelfCheck: (suspend ((String) -> Unit) -> String)? = null,
    onExportCrashDiagnostics: (String?) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var showLanPeers by remember { mutableStateOf(false) }
    var checkBusy by remember { mutableStateOf(false) }
    var checkStatus by remember { mutableStateOf("") }
    var selfCheckResult by remember { mutableStateOf("") }
    var detailedLog by remember { mutableStateOf(false) }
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
        Surface(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.94f).padding(8.dp),
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF101010),
            contentColor = Color(0xFFF4F0E7),
        ) {
            Column(
                Modifier.fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "贝小果 V2 诊断与日志中心",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFE1BF72),
                        )
                        Text(
                            "Core V2 ABI v2 · 日志来自已脱敏诊断报告",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFB7B7B7),
                        )
                    }
                    TextButton(onClick = onDismiss) { Text("关闭", color = Color(0xFFE1BF72)) }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    healthSummary.forEach { (label, value) ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFF1B1B1B),
                        ) {
                            Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                Text(label, color = Color(0xFFB7B7B7), fontSize = 10.sp)
                                Text(value, color = Color(0xFFE1BF72), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (onRunSelfCheck != null) Button(
                        enabled = !checkBusy,
                        onClick = {
                            checkBusy = true
                            checkStatus = "正在执行只读全面体检…"
                            scope.launch {
                                val result = runCatching { onRunSelfCheck { progress -> checkStatus = progress } }
                                checkBusy = false
                                result.fold(
                                    onSuccess = {
                                        selfCheckResult = it
                                        checkStatus = "全面体检完成"
                                    },
                                    onFailure = { checkStatus = "体检失败：${it.javaClass.simpleName}" },
                                )
                            }
                        },
                    ) { Text(if (checkBusy) "体检中…" else "一键全面体检") }
                    OutlinedButton(onClick = { onCopy(fullReport) }) { Text("复制报告") }
                    OutlinedButton(onClick = { onExport(fullReport) }) { Text("导出 TXT") }
                    OutlinedButton(onClick = { onExportCrashDiagnostics(report) }) { Text("导出闪退专项报告") }
                    OutlinedButton(onClick = { onShare(fullReport) }) { Text("系统分享") }
                    OutlinedButton(onClick = onShowDecoders) { Text("解码器详情") }
                    OutlinedButton(onClick = { detailedLog = !detailedLog }) {
                        Text(if (detailedLog) "切换精简模式" else "切换详尽模式")
                    }
                    OutlinedButton(onClick = { showLanPeers = !showLanPeers }) {
                        Text(if (showLanPeers) "收起局域网" else "局域网发送")
                    }
                }
                if (checkStatus.isNotBlank()) Text(checkStatus, color = Color(0xFFE1BF72), fontSize = 11.sp)
                Text(
                    "正式版会在本机有限记录最近的闪退线索、系统退出原因、内存快照和播放器事件。点“导出闪退专项报告”后才生成文件；不会自动上传。",
                    color = Color(0xFFB7B7B7),
                    fontSize = 11.sp,
                )
                if (sendStatus.isNotBlank()) Text(sendStatus, color = Color(0xFFE1BF72), fontSize = 11.sp)

                if (showLanPeers) Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF1B1B1B),
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("局域网诊断接收端（${targets.size}）", color = Color(0xFFE1BF72), fontWeight = FontWeight.SemiBold)
                        if (targets.isEmpty()) Text(
                            "暂未发现已开启「接收诊断」的手机，请确认接收端已开启且处于同一局域网。",
                            color = Color(0xFFB7B7B7), fontSize = 11.sp,
                        ) else LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(targets, key = { it.deviceId }) { target ->
                                OutlinedButton(onClick = { onSendToPhone(target, fullReport) }) {
                                    Text("发送到 ${target.displayName}", maxLines = 1)
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = Color(0xFF39332A))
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
