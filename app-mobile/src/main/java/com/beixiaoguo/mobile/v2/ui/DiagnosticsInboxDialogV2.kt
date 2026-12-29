package com.beixiaoguo.mobile.v2.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beixiaoguo.mobile.v2.cast.PhoneDiagnosticReportV2

@Composable
internal fun DiagnosticsInboxDialogV2(
    reports: List<PhoneDiagnosticReportV2>,
    diagnosticsEnabled: Boolean,
    onRequestClearAll: () -> Unit,
    onDeleteReport: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedReport by remember { mutableStateOf<PhoneDiagnosticReportV2?>(null) }
    var reportPendingDelete by remember { mutableStateOf<PhoneDiagnosticReportV2?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("诊断收件箱（${reports.size}）") },
        text = {
            if (reports.isEmpty()) {
                Text(if (diagnosticsEnabled) "接收器已启用，暂无已接收报告。" else "暂无报告。可在右上角菜单启用局域网诊断接收。")
            } else {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    reports.take(20).forEach { item ->
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(item.sourceName + " · " + item.receivedAt, fontWeight = FontWeight.SemiBold)
                            Text(item.report.take(360), fontSize = 10.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = { selectedReport = item }) { Text("查看详情") }
                                TextButton(onClick = { reportPendingDelete = item }) { Text("删除") }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
        dismissButton = { if (reports.isNotEmpty()) TextButton(onClick = onRequestClearAll) { Text("清空全部") } },
    )
    val selected = selectedReport
    if (selected != null) AlertDialog(
        onDismissRequest = { selectedReport = null },
        title = { Text(selected.sourceName + " · " + selected.receivedAt) },
        text = { Text(selected.report, modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), fontSize = 10.sp) },
        confirmButton = { TextButton(onClick = { reportPendingDelete = selected; selectedReport = null }) { Text("删除此报告") } },
        dismissButton = { TextButton(onClick = { selectedReport = null }) { Text("关闭") } },
    )
    val pendingDelete = reportPendingDelete
    if (pendingDelete != null) AlertDialog(
        onDismissRequest = { reportPendingDelete = null },
        title = { Text("删除诊断报告") },
        text = { Text("确定删除来自 ${pendingDelete.sourceName} 的这条诊断报告？") },
        confirmButton = {
            TextButton(onClick = {
                onDeleteReport(pendingDelete.reportId)
                reportPendingDelete = null
                selectedReport = null
            }) { Text("确认删除") }
        },
        dismissButton = { TextButton(onClick = { reportPendingDelete = null }) { Text("取消") } },
    )
}
