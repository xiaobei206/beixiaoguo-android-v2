@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.beixiaoguo.mobile.v2

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.beixiaoguo.domain.v2.WorkCardV2
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
internal fun V2PageHeading(title: String, subtitle: String = "") {
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 8.dp)) {
        Text(title, color = MaterialTheme.colorScheme.onBackground, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        if (subtitle.isNotBlank()) Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
    }
}
@Composable
internal fun FilterPillV2(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(24.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        tonalElevation = if (selected) 2.dp else 0.dp) {
        Text(label, modifier = Modifier.padding(horizontal = 15.dp, vertical = 9.dp), fontSize = 12.sp, maxLines = 1)
    }
}
@Composable
internal fun V2EmptyState(message: String) {
    Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) { Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}
@Composable
internal fun PosterGridCardV2(card: WorkCardV2, subtitle: String = if (card.episodeCount > 0) "全" + card.episodeCount + "集" else "短剧", rank: Int? = null, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).combinedClickable(onClick = onClick, onLongClick = onLongClick), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            val safeUrl = secureArtworkUrl(card.coverUrl)
            if (safeUrl.isNotBlank()) AsyncImage(model = safeUrl, contentDescription = card.title, modifier = Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.68f)))))
            if (rank != null && rank in 1..3) {
                Surface(modifier = Modifier.align(Alignment.TopStart).padding(6.dp).size(27.dp), shape = RoundedCornerShape(8.dp),
                    color = when(rank) { 1 -> Color(0xFFD9AE45); 2 -> Color(0xFFB8C2CB); else -> Color(0xFFB77A4F) }) {
                    Box(contentAlignment = Alignment.Center) { Text(rank.toString(), color = Color(0xFF151515), fontWeight = FontWeight.ExtraBold, fontSize = 13.sp) }
                }
            }
            if (card.episodeCount > 0) Surface(modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp), shape = RoundedCornerShape(5.dp), color = Color.Black.copy(alpha = 0.62f)) {
                Text(card.episodeCount.toString() + " 集", color = Color.White, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp), fontSize = 10.sp)
            }
        }
        Text(card.title, modifier = Modifier.padding(horizontal = 3.dp), color = MaterialTheme.colorScheme.onBackground, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (subtitle.isNotBlank()) Text(subtitle, modifier = Modifier.padding(horizontal = 3.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
internal fun formatReleaseDayLabel(raw: String): String {
    val parsed = runCatching { SimpleDateFormat("yyyyMMdd", Locale.ROOT).parse(raw) }.getOrNull() ?: return raw
    val today = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
    val target = Calendar.getInstance().apply { time = parsed; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
    return when (((target.timeInMillis - today.timeInMillis) / 86_400_000L).toInt()) {
        -1 -> "昨天"
        0 -> "今天"
        1 -> "明天"
        else -> SimpleDateFormat("M月d日", Locale.CHINA).format(Date(target.timeInMillis))
    }
}
