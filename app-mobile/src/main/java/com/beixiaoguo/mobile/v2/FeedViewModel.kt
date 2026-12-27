package com.beixiaoguo.mobile.v2

import android.view.TextureView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beixiaoguo.domain.v2.CoreCatalogV2
import com.beixiaoguo.domain.v2.EpisodeV2
import com.beixiaoguo.domain.v2.LibraryRecord
import com.beixiaoguo.domain.v2.LibraryStoreV2
import com.beixiaoguo.domain.v2.WorkCardV2
import com.beixiaoguo.player.v2.PlayerPoolSnapshot
import com.beixiaoguo.player.v2.PreparedMediaStream
import com.beixiaoguo.player.v2.PlaybackStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

data class FeedUiState(
    val cards: List<WorkCardV2> = emptyList(),
    val currentIndex: Int = 0,
    val loading: Boolean = false,
    val error: String = "",
    val playbackError: String = "",
    val cursor: String = "",
    val hasMore: Boolean = false,
    val favoriteKeys: Set<String> = emptySet(),
    val availableVariants: List<String> = emptyList(),
    val selectedVariantLabel: String = "",
    val playerSnapshot: PlayerPoolSnapshot = PlayerPoolSnapshot(),
)

private data class PreparedFeedEpisode(
    val card: WorkCardV2,
    val episode: EpisodeV2,
    val media: PreparedMediaStream,
    val resumePositionMs: Long = 0L,
)

/** Low-frequency catalog/feed state. PlayerViewModel owns playback and position flows. */
class FeedViewModel(
    private val catalog: CoreCatalogV2,
    private val player: PlayerViewModel,
    private val libraryStore: LibraryStoreV2,
    private val awaitLibraryReady: suspend () -> Unit,
) : ViewModel() {
    private val mutableState = MutableStateFlow(FeedUiState(loading = true))
    val state: StateFlow<FeedUiState> = mutableState.asStateFlow()
    private val preparedByKey = linkedMapOf<String, PreparedFeedEpisode>()
    private val preparingByKey = linkedMapOf<String, kotlinx.coroutines.Job>()
    private val textureByKey = linkedMapOf<String, TextureView>()
    private var selectedChannel = "推荐"
    private var refreshInProgress = false
    private var loadMoreInProgress = false
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        player.onActiveMediaReplaced = { key, replacement ->
            val existing = preparedByKey[key]
            if (existing != null) preparedByKey[key] = existing.copy(media = replacement)
            if (mutableState.value.cards.getOrNull(mutableState.value.currentIndex)?.hardKey == key &&
                player.activeKey() == key
            ) {
                mutableState.value = mutableState.value.copy(playbackError = "")
            }
        }
        refresh()
        viewModelScope.launch {
            awaitLibraryReady()
            libraryStore.records.collect { records ->
                val favoriteKeys = records.values.asSequence().filter { it.isFavorite }.map { it.workId }.toSet()
                mutableState.value = mutableState.value.copy(favoriteKeys = favoriteKeys)
            }
        }
        viewModelScope.launch {
            awaitLibraryReady()
            while (isActive) {
                delay(5_000L)
                val snapshot = mutableState.value
                val card = snapshot.cards.getOrNull(snapshot.currentIndex) ?: continue
                val prepared = preparedByKey[card.hardKey] ?: continue
                if (!player.isActiveBinding(card.hardKey, prepared.media.streamId)) continue
                val position = player.position.value
                if (position.episodeId != prepared.episode.id || position.positionMs <= 0L) continue
                val existing = libraryStore.records.value[card.hardKey]
                val sameEpisode = existing?.lastEpisodeId == prepared.episode.id
                if (sameEpisode && kotlin.math.abs(position.positionMs - (existing?.positionMs ?: 0L)) < 8_000L) continue
                libraryStore.upsert(
                    LibraryRecord(
                        workId = card.hardKey,
                        title = card.title,
                        lastEpisodeId = prepared.episode.id,
                        positionMs = position.positionMs.coerceAtLeast(0L),
                        isFavorite = existing?.isFavorite ?: false,
                        updatedAtMs = System.currentTimeMillis(),
                    )
                )
            }
        }
        viewModelScope.launch {
            player.snapshot.collect { snapshot ->
                mutableState.value = mutableState.value.copy(playerSnapshot = snapshot)
            }
        }
        viewModelScope.launch {
            player.uiState.collect { playbackState ->
                val currentKey = mutableState.value.cards.getOrNull(mutableState.value.currentIndex)?.hardKey
                val recovered = playbackState.errorMessage.isBlank() &&
                    playbackState.status == PlaybackStatus.PLAYING &&
                    !currentKey.isNullOrBlank() && currentKey == player.activeKey()
                mutableState.value = mutableState.value.copy(
                    availableVariants = playbackState.availableVariants,
                    selectedVariantLabel = playbackState.variantTitle,
                    playbackError = when {
                        playbackState.errorMessage.isNotBlank() -> playbackState.errorMessage
                        recovered -> ""
                        else -> mutableState.value.playbackError
                    },
                )
            }
        }
    }

    fun refresh() {
        if (refreshInProgress) return
        refreshInProgress = true
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(loading = true, error = "", playbackError = "")
            try {
                awaitLibraryReady()
                val page = catalog.discoverPage(selectedChannel)
                val activeKey = player.activeKey()
                if (activeKey.isNotBlank()) player.stopActiveIfBound(activeKey)
                releaseEverythingExcept(emptySet())
                mutableState.value = mutableState.value.copy(
                    cards = page.items,
                    currentIndex = 0,
                    loading = false,
                    error = if (page.items.isEmpty()) "当前频道暂无可展示的短剧。" else "",
                    playbackError = "",
                    cursor = page.cursor,
                    hasMore = page.hasMore && page.cursor.isNotBlank(),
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
        val wasPromoted = player.promoteWarmupIfMatches(card.hardKey)
        mutableState.value = snapshot.copy(currentIndex = nextIndex, playbackError = "")
        if (!wasPromoted) {
            preparedByKey[card.hardKey]?.let { prepared ->
                textureByKey[card.hardKey]?.let { texture ->
                    player.bindTextureForKey(card.hardKey, texture)
                    if (!player.isActiveBinding(card.hardKey, prepared.media.streamId)) {
                        player.startActive(card.hardKey, prepared.media, prepared.resumePositionMs)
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
        player.bindTextureForKey(card.hardKey, texture)
        if (isCurrent) {
            preparedByKey[card.hardKey]?.let { prepared ->
                if (mutableState.value.cards.getOrNull(mutableState.value.currentIndex)?.hardKey == card.hardKey &&
                    !player.isActiveBinding(card.hardKey, prepared.media.streamId)
                ) {
                    player.startActive(card.hardKey, prepared.media, prepared.resumePositionMs)
                    cleanupOutsideWindow()
                }
            }
        } else if (isNext && player.supportsWarmup) {
            preparedByKey[card.hardKey]?.let { prepared -> player.prepareWarmup(card.hardKey, prepared.media, prepared.resumePositionMs) }
        }
    }

    fun onTextureReleased(card: WorkCardV2, texture: TextureView) {
        if (textureByKey[card.hardKey] === texture) textureByKey.remove(card.hardKey)
        player.detachTexture(texture)
    }

    fun togglePlayback() = player.togglePlayback()

    fun cycleQuality() {
        val snapshot = mutableState.value
        val options = snapshot.availableVariants
        if (options.size < 2) return
        val currentIndex = options.indexOf(snapshot.selectedVariantLabel)
        val next = options[(currentIndex + 1).mod(options.size)]
        player.switchVariant(next)
    }

    fun toggleFavorite(card: WorkCardV2) {
        viewModelScope.launch {
            awaitLibraryReady()
            val existing = libraryStore.records.value[card.hardKey]
            libraryStore.upsert(
                LibraryRecord(
                    workId = card.hardKey,
                    title = card.title,
                    lastEpisodeId = existing?.lastEpisodeId.orEmpty(),
                    positionMs = existing?.positionMs ?: 0L,
                    isFavorite = !(existing?.isFavorite ?: false),
                    updatedAtMs = System.currentTimeMillis(),
                )
            )
        }
    }

    fun retrySelected() {
        val card = mutableState.value.cards.getOrNull(mutableState.value.currentIndex) ?: return
        val key = card.hardKey
        val pending = preparingByKey.remove(key)
        pending?.cancel()
        val previous = preparedByKey.remove(key)
        if (previous != null) {
            player.stopActiveIfBound(key)
            player.discardIfBound(key)
        }
        mutableState.value = mutableState.value.copy(playbackError = "")
        viewModelScope.launch {
            pending?.join()
            if (previous != null) runCatching { player.releaseMediaStream(previous.media.streamId) }
            if (mutableState.value.cards.getOrNull(mutableState.value.currentIndex)?.hardKey == key) {
                requestPrepared(card)
            }
        }
    }

    fun flushLibraryForBackground() {
        viewModelScope.launch {
            runCatching {
                awaitLibraryReady()
                val snapshot = mutableState.value
                val card = snapshot.cards.getOrNull(snapshot.currentIndex)
                val prepared = card?.let { preparedByKey[it.hardKey] }
                val position = player.position.value
                if (card != null && prepared != null &&
                    player.isActiveBinding(card.hardKey, prepared.media.streamId) &&
                    position.episodeId == prepared.episode.id && position.positionMs > 0L
                ) {
                    val existing = libraryStore.records.value[card.hardKey]
                    libraryStore.upsert(
                        LibraryRecord(
                            workId = card.hardKey,
                            title = card.title,
                            lastEpisodeId = prepared.episode.id,
                            positionMs = position.positionMs.coerceAtLeast(0L),
                            isFavorite = existing?.isFavorite ?: false,
                            updatedAtMs = System.currentTimeMillis(),
                        )
                    )
                }
                libraryStore.flushNow()
            }
        }
    }

    private fun ensureWindow() {
        val snapshot = mutableState.value
        val current = snapshot.cards.getOrNull(snapshot.currentIndex) ?: return
        val next = snapshot.cards.getOrNull(snapshot.currentIndex + 1)
        requestPrepared(current)
        if (player.supportsWarmup && next != null) requestPrepared(next)
        cleanupOutsideWindow()
    }

    private fun requestPrepared(card: WorkCardV2) {
        val key = card.hardKey
        preparedByKey[key]?.let { applyPrepared(it); return }
        if (preparingByKey.containsKey(key)) return
        val job = viewModelScope.launch {
            try {
                awaitLibraryReady()
                val detail = catalog.getSeriesDetailModel(card)
                val saved = libraryStore.records.value[key]
                val episode = detail.episodes.firstOrNull { it.playable && it.id == saved?.lastEpisodeId }
                    ?: detail.episodes.firstOrNull { it.playable }
                    ?: throw IllegalStateException("该短剧暂时没有可播放分集。")
                val savedPosition = saved?.positionMs ?: 0L
                val resumePositionMs = if (
                    saved?.lastEpisodeId == episode.id &&
                    savedPosition > 5_000L &&
                    (episode.durationMs <= 0L || savedPosition < episode.durationMs - 10_000L)
                ) (savedPosition - 3_000L).coerceAtLeast(0L) else 0L
                val media = player.prepareEpisode(episode.id)
                val prepared = PreparedFeedEpisode(card, episode, media, resumePositionMs)
                if (!isWithinWindow(key)) {
                    player.discardIfBound(key)
                    runCatching { player.releaseMediaStream(media.streamId) }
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
            player.bindTextureForKey(key, texture)
            if (!player.isActiveBinding(key, prepared.media.streamId)) player.startActive(key, prepared.media, prepared.resumePositionMs)
            mutableState.value = mutableState.value.copy(playbackError = "")
            cleanupOutsideWindow()
        } else if (key == nextKey && player.supportsWarmup && texture != null) {
            player.bindTextureForKey(key, texture)
            player.prepareWarmup(key, prepared.media, prepared.resumePositionMs)
        }
    }

    private fun isWithinWindow(key: String): Boolean {
        val snapshot = mutableState.value
        val current = snapshot.cards.getOrNull(snapshot.currentIndex)?.hardKey
        val next = snapshot.cards.getOrNull(snapshot.currentIndex + 1)?.hardKey
        return key == current || (player.supportsWarmup && key == next)
    }

    private fun maybeLoadMore() {
        val snapshot = mutableState.value
        if (loadMoreInProgress || !snapshot.hasMore || snapshot.cursor.isBlank()) return
        if (snapshot.currentIndex < snapshot.cards.size - 3) return
        loadMoreInProgress = true
        val requestedCursor = snapshot.cursor
        viewModelScope.launch {
            try {
                val page = catalog.discoverPage(selectedChannel, requestedCursor)
                val latest = mutableState.value
                if (latest.cursor != requestedCursor) return@launch
                val known = latest.cards.mapTo(HashSet()) { it.hardKey }
                val added = page.items.filter { known.add(it.hardKey) }
                val nextCursor = page.cursor.takeIf { it.isNotBlank() && it != requestedCursor }.orEmpty()
                mutableState.value = latest.copy(
                    cards = latest.cards + added,
                    cursor = nextCursor,
                    hasMore = page.hasMore && nextCursor.isNotBlank() && added.isNotEmpty(),
                )
                ensureWindow()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.value = mutableState.value.copy(
                    error = "继续加载失败（" + error.javaClass.simpleName + "）",
                )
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

    override fun onCleared() {
        preparingByKey.values.forEach { it.cancel() }
        preparingByKey.clear()
        player.pauseForBackground()
        val activeKey = player.activeKey()
        if (activeKey.isNotBlank()) player.stopActiveIfBound(activeKey)
        preparedByKey.keys.forEach { player.discardIfBound(it) }
        textureByKey.values.distinct().forEach { texture -> player.detachTexture(texture) }
        val streamIds = preparedByKey.values.map { it.media.streamId }.distinct()
        preparedByKey.clear()
        textureByKey.clear()
        cleanupScope.launch {
            try {
                streamIds.forEach { streamId -> runCatching { player.releaseMediaStream(streamId) } }
            } finally {
                cleanupScope.cancel()
            }
        }
        super.onCleared()
    }

    private fun releaseEverythingExcept(keep: Set<String>) {
        val keysToRelease = preparedByKey.keys.filter { it !in keep && it != player.activeKey() }
        for (key in keysToRelease) {
            player.discardIfBound(key)
            val prepared = preparedByKey.remove(key) ?: continue
            viewModelScope.launch { runCatching { player.releaseMediaStream(prepared.media.streamId) } }
        }
    }
}
