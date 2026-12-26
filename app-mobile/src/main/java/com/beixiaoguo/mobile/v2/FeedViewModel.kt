package com.beixiaoguo.mobile.v2

import android.view.TextureView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beixiaoguo.domain.v2.CoreCatalogV2
import com.beixiaoguo.domain.v2.EpisodeV2
import com.beixiaoguo.domain.v2.WorkCardV2
import com.beixiaoguo.player.v2.DualPlayerPool
import com.beixiaoguo.player.v2.Media3CodecCapabilitiesV2
import com.beixiaoguo.player.v2.PlaybackOrchestrator
import com.beixiaoguo.player.v2.PlaybackPosition
import com.beixiaoguo.player.v2.PlayerPoolSnapshot
import com.beixiaoguo.player.v2.PreparedMediaStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class FeedUiState(
    val cards: List<WorkCardV2> = emptyList(),
    val currentIndex: Int = 0,
    val loading: Boolean = false,
    val error: String = "",
    val playbackError: String = "",
    val playerSnapshot: PlayerPoolSnapshot = PlayerPoolSnapshot(),
)

private data class PreparedFeedEpisode(
    val card: WorkCardV2,
    val episode: EpisodeV2,
    val media: PreparedMediaStream,
)

/**
 * Feed state is low-frequency. Playback position is published on its own flow and
 * is never collected into Compose's root UI tree.
 */
class FeedViewModel(
    private val catalog: CoreCatalogV2,
    private val playback: PlaybackOrchestrator,
    private val pool: DualPlayerPool,
) : ViewModel() {
    private val mutableState = MutableStateFlow(FeedUiState(loading = true))
    val state: StateFlow<FeedUiState> = mutableState.asStateFlow()

    private val preparedByKey = linkedMapOf<String, PreparedFeedEpisode>()
    private val preparingByKey = linkedMapOf<String, kotlinx.coroutines.Job>()
    private val textureByKey = linkedMapOf<String, TextureView>()
    private var selectedChannel = "推荐"
    private var refreshInProgress = false
    private var loadMoreInProgress = false

    init {
        refresh()
        viewModelScope.launch {
            pool.snapshot.collect { snapshot ->
                mutableState.value = mutableState.value.copy(playerSnapshot = snapshot)
            }
        }
        // Keep high-frequency position independent of UI state and rendering.
        viewModelScope.launch {
            while (isActive) {
                delay(250L)
                val slot = pool.activeSlot
                val key = slot.boundKey
                if (key.isNotBlank()) {
                    val duration = slot.player.duration.takeIf { it > 0L } ?: 0L
                    playback.publishPosition(
                        PlaybackPosition(
                            episodeId = preparedByKey[key]?.episode?.id.orEmpty(),
                            positionMs = slot.player.currentPosition.coerceAtLeast(0L),
                            bufferedPositionMs = slot.player.bufferedPosition.coerceAtLeast(0L),
                            durationMs = duration,
                        )
                    )
                }
            }
        }
    }

    fun refresh() {
        if (refreshInProgress) return
        refreshInProgress = true
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(loading = true, error = "", playbackError = "")
            try {
                val page = catalog.discoverPage(selectedChannel)
                releaseEverythingExcept(emptySet())
                mutableState.value = mutableState.value.copy(
                    cards = page.items,
                    currentIndex = 0,
                    loading = false,
                    error = if (page.items.isEmpty()) "当前频道暂无可展示的短剧。" else "",
                    playbackError = "",
                )
                ensureWindow()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.value = mutableState.value.copy(
                    loading = false,
                    error = "目录加载失败（" + error.javaClass.simpleName + "）",
                )
            } finally {
                refreshInProgress = false
            }
        }
    }

    fun onPageSettled(index: Int) {
        val snapshot = mutableState.value
        if (snapshot.cards.isEmpty()) return
        val nextIndex = index.coerceIn(0, snapshot.cards.lastIndex)
        val card = snapshot.cards[nextIndex]
        val wasPromoted = pool.promoteWarmupIfMatches(card.hardKey)
        mutableState.value = snapshot.copy(currentIndex = nextIndex, playbackError = "")
        if (!wasPromoted) {
            preparedByKey[card.hardKey]?.let { prepared ->
                textureByKey[card.hardKey]?.let { texture ->
                    pool.attachActiveTexture(card.hardKey, texture)
                    if (pool.activeSlot.boundKey != card.hardKey) {
                        pool.startActive(card.hardKey, prepared.media)
                    }
                    cleanupOutsideWindow()
                }
            }
        }
        ensureWindow()
        maybeLoadMore()
    }

    fun onTextureAvailable(card: WorkCardV2, texture: TextureView, isCurrent: Boolean, isNext: Boolean) {
        textureByKey[card.hardKey] = texture
        if (isCurrent) {
            pool.attachActiveTexture(card.hardKey, texture)
            preparedByKey[card.hardKey]?.let { prepared ->
                if (mutableState.value.cards.getOrNull(mutableState.value.currentIndex)?.hardKey == card.hardKey &&
                    pool.activeSlot.boundKey != card.hardKey
                ) {
                    pool.startActive(card.hardKey, prepared.media)
                    cleanupOutsideWindow()
                }
            }
        } else if (isNext && pool.enableDualCore) {
            pool.attachWarmupTexture(card.hardKey, texture)
            preparedByKey[card.hardKey]?.let { prepared -> pool.prepareWarmup(card.hardKey, prepared.media) }
        }
    }

    fun onTextureReleased(card: WorkCardV2, texture: TextureView) {
        if (textureByKey[card.hardKey] === texture) textureByKey.remove(card.hardKey)
        pool.detachTexture(texture)
    }

    fun togglePlayback() {
        pool.pauseOrResume()
    }

    fun retrySelected() {
        val card = mutableState.value.cards.getOrNull(mutableState.value.currentIndex) ?: return
        preparedByKey.remove(card.hardKey)?.let { previous ->
            pool.discardIfBound(card.hardKey)
            viewModelScope.launch { runCatching { playback.releaseMediaStream(previous.media.streamId) } }
        }
        mutableState.value = mutableState.value.copy(playbackError = "")
        requestPrepared(card)
    }

    private fun ensureWindow() {
        val snapshot = mutableState.value
        val current = snapshot.cards.getOrNull(snapshot.currentIndex) ?: return
        val next = snapshot.cards.getOrNull(snapshot.currentIndex + 1)
        requestPrepared(current)
        if (pool.enableDualCore && next != null) requestPrepared(next)
        cleanupOutsideWindow()
    }

    private fun requestPrepared(card: WorkCardV2) {
        val key = card.hardKey
        preparedByKey[key]?.let { applyPrepared(it); return }
        if (preparingByKey.containsKey(key)) return
        val job = viewModelScope.launch {
            try {
                val detail = catalog.getSeriesDetailModel(card)
                val episode = detail.episodes.firstOrNull { it.playable }
                    ?: throw IllegalStateException("该短剧暂时没有可播放分集。")
                val media = playback.prepareEpisode(episode.id, Media3CodecCapabilitiesV2.playbackOptionsJson())
                val prepared = PreparedFeedEpisode(card, episode, media)
                if (!isWithinWindow(key)) {
                    pool.discardIfBound(key)
                    runCatching { playback.releaseMediaStream(media.streamId) }
                    return@launch
                }
                preparedByKey[key] = prepared
                applyPrepared(prepared)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val currentKey = mutableState.value.cards.getOrNull(mutableState.value.currentIndex)?.hardKey
                if (key == currentKey) {
                    mutableState.value = mutableState.value.copy(
                        playbackError = "播放准备失败（" + error.javaClass.simpleName + "）",
                    )
                }
            } finally {
                preparingByKey.remove(key)
            }
        }
        preparingByKey[key] = job
    }

    private fun applyPrepared(prepared: PreparedFeedEpisode) {
        val key = prepared.card.hardKey
        val snapshot = mutableState.value
        val currentKey = snapshot.cards.getOrNull(snapshot.currentIndex)?.hardKey
        val nextKey = snapshot.cards.getOrNull(snapshot.currentIndex + 1)?.hardKey
        val texture = textureByKey[key]
        if (key == currentKey && texture != null) {
            pool.attachActiveTexture(key, texture)
            if (pool.activeSlot.boundKey != key) pool.startActive(key, prepared.media)
            mutableState.value = mutableState.value.copy(playbackError = "")
            cleanupOutsideWindow()
        } else if (key == nextKey && pool.enableDualCore && texture != null) {
            pool.attachWarmupTexture(key, texture)
            pool.prepareWarmup(key, prepared.media)
        }
    }

    private fun isWithinWindow(key: String): Boolean {
        val snapshot = mutableState.value
        val current = snapshot.cards.getOrNull(snapshot.currentIndex)?.hardKey
        val next = snapshot.cards.getOrNull(snapshot.currentIndex + 1)?.hardKey
        return key == current || (pool.enableDualCore && key == next)
    }

    private fun maybeLoadMore() {
        val snapshot = mutableState.value
        if (loadMoreInProgress || snapshot.cards.size < 4 || snapshot.currentIndex < snapshot.cards.size - 3) return
        // Cursor pagination is kept separate from the current player preparation path.
        loadMoreInProgress = true
        viewModelScope.launch {
            try {
                // The API response cursor will be plumbed through the catalog ViewModel
                // along with search/filter screens; this phase avoids speculative requests.
            } finally {
                loadMoreInProgress = false
            }
        }
    }

    private fun cleanupOutsideWindow() {
        val snapshot = mutableState.value
        val currentKey = snapshot.cards.getOrNull(snapshot.currentIndex)?.hardKey
        val nextKey = snapshot.cards.getOrNull(snapshot.currentIndex + 1)?.hardKey
        releaseEverythingExcept(setOfNotNull(currentKey, nextKey))
    }

    private fun releaseEverythingExcept(keep: Set<String>) {
        val keysToRelease = preparedByKey.keys.filter { it !in keep && it != pool.activeSlot.boundKey }
        for (key in keysToRelease) {
            pool.discardIfBound(key)
            val prepared = preparedByKey.remove(key) ?: continue
            viewModelScope.launch { runCatching { playback.releaseMediaStream(prepared.media.streamId) } }
        }
    }
}
