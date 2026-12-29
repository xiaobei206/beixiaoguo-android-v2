package com.beixiaoguo.mobile.v2.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beixiaoguo.player.v2.HandoffDeviceV2

@Composable
internal fun DiagnosticsCenterDialogV2(
    report: String,
    onCopy: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit,
    onShowDecoders: () -> Unit,
    onDismiss: () -> Unit,
    targets: List<HandoffDeviceV2> = emptyList(),
    sendStatus: String = "",
    onSendToPhone: (HandoffDeviceV2) -> Unit = {},
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("诊断与日志中心") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    report,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 250.dp).verticalScroll(rememberScrollState()),
                    fontSize = 10.sp,
                )
                HorizontalDivider()
                Text("发送到手机诊断收件箱")
                if (targets.isEmpty()) {
                    Text("暂未发现已开启诊断接收的手机。请保持同一局域网，并确认接收端已打开诊断接收。", fontSize = 11.sp)
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(targets, key = { it.shortCode }) { target ->
                            TextButton(onClick = { onSendToPhone(target) }) {
                                Text("发送到 ${target.displayName}", maxLines = 1)
                            }
                        }
                    }
                }
                if (sendStatus.isNotBlank()) Text(sendStatus, fontSize = 11.sp)
            }
        },
        confirmButton = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onCopy) { Text("复制") }
                    TextButton(onClick = onExport) { Text("导出 TXT") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onShare) { Text("分享") }
                    TextButton(onClick = onShowDecoders) { Text("解码器") }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}
