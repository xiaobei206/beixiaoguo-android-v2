package com.beixiaoguo.mobile.v2.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beixiaoguo.player.v2.HandoffDeviceV2

@Composable
internal fun CastHandoffDialogV2(
    devices: List<HandoffDeviceV2>,
    busy: Boolean,
    status: String,
    onSend: (HandoffDeviceV2) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("局域网投屏 / 接力") },
        text = {
            Column(Modifier.heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("自动发现同一局域网内的贝小果 V2 设备。接力失败会恢复本机播放。", fontSize = 12.sp)
                if (devices.isEmpty()) Text("暂未发现可接力设备。请确认手机与 TV 在同一局域网，并打开接力服务。", fontSize = 12.sp)
                else LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(devices, key = { it.deviceId }) { device ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(device.displayName, maxLines = 1)
                                Text(device.shortCode, fontSize = 10.sp)
                            }
                            OutlinedButton(enabled = !busy, onClick = { onSend(device) }) { Text("接力") }
                        }
                    }
                }
                if (busy) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator()
                    Text("正在接力…", fontSize = 12.sp)
                }
                if (status.isNotBlank()) Text(status, fontSize = 11.sp)
            }
        },
        confirmButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("关闭") } },
    )
}
