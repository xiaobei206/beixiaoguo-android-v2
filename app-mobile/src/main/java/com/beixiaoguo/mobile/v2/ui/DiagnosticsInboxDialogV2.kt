package com.beixiaoguo.mobile.v2.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("诊断收件箱（${reports.size}）") },
        text = {
            if (reports.isEmpty()) {
                Text(if (diagnosticsEnabled) "接收器已启用，暂无已接收报告。" else "暂无报告。可在右上角菜单启用局域网诊断接收。")
            } else {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    reports.take(20).forEach { item ->
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(item.sourceName + " · " + item.receivedAt, fontWeight = FontWeight.SemiBold)
                            Text(item.report.take(1200), fontSize = 10.sp, maxLines = 6, overflow = TextOverflow.Ellipsis)
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onRequestClearAll) { Text("清空全部") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}
