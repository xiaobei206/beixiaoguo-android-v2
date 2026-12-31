package com.beixiaoguo.mobile.v2.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBackIos
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.beixiaoguo.domain.v2.WorkCardV2
import com.beixiaoguo.mobile.v2.secureArtworkUrl
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun SearchInPlayerDialogV2(
    query: String,
    results: List<WorkCardV2>,
    loading: Boolean,
    error: String,
    hotTerms: List<String>,
    suggestions: List<String>,
    onChooseTerm: (String) -> Unit,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onOpenResult: (WorkCardV2) -> Unit,
    onDismiss: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    var visible by remember { mutableStateOf(false) }
    var dismissStarted by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { visible = true }

    fun dismissAnimated() {
        if (dismissStarted) return
        dismissStarted = true
        visible = false
        scope.launch {
            delay(220L)
            onDismiss()
        }
    }
    BackHandler { dismissAnimated() }

    Dialog(
        onDismissRequest = { dismissAnimated() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF101010),
            shape = RoundedCornerShape(0.dp),
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = slideInHorizontally(animationSpec = tween(230)) { it },
                exit = slideOutHorizontally(animationSpec = tween(200)) { it },
            ) {
                Column(
                    Modifier.fillMaxSize().background(Color(0xFF101010))
                        .statusBarsPadding().navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        IconButton(onClick = { dismissAnimated() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBackIos, contentDescription = "返回搜索前的播放", tint = Color.White)
                        }
                        OutlinedTextField(
                            value = query,
                            onValueChange = onQueryChange,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            singleLine = true,
                            label = { Text("剧名 / 关键词") },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus(); onSearch() }),
                        )
                        Button(onClick = { focusManager.clearFocus(); onSearch() }, enabled = !loading) { Text("搜索") }
                    }
                    val visibleTerms = if (query.isBlank()) hotTerms else suggestions
                    if (visibleTerms.isNotEmpty()) {
                        Text(
                            if (query.isBlank()) "热门搜索" else "联想词",
                            color = Color(0xFFB7B7B7),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(visibleTerms.distinct(), key = { it }) { term ->
                                FilterChip(
                                    selected = false,
                                    onClick = { focusManager.clearFocus(); onChooseTerm(term) },
                                    label = { Text(term, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                )
                            }
                        }
                    }
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                    Text(
                        if (query.isBlank()) "选择热搜词，或输入剧名开始搜索" else "搜索结果 · 点击海报直接切换播放",
                        color = Color(0xFFB7B7B7),
                        fontSize = 12.sp,
                    )
                    if (results.isNotEmpty()) {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 112.dp),
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            gridItems(results, key = { it.hardKey }) { result ->
                                Card(
                                    modifier = Modifier.fillMaxWidth().clickable { onOpenResult(result) },
                                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1B1B)),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        AsyncImage(
                                            model = secureArtworkUrl(result.coverUrl),
                                            contentDescription = result.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxWidth().height(154.dp)
                                                .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)),
                                        )
                                        Text(
                                            result.title,
                                            modifier = Modifier.padding(horizontal = 8.dp),
                                            color = Color.White,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            if (result.episodeCount > 0) "全${result.episodeCount}集" else "短剧",
                                            modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
                                            color = Color(0xFFB7B7B7),
                                            fontSize = 11.sp,
                                        )
                                    }
                                }
                            }
                        }
                    } else if (!loading && error.isBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "暂无结果。搜索后会在这里显示海报列表。",
                            color = Color(0xFF777777),
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }
    }
}
