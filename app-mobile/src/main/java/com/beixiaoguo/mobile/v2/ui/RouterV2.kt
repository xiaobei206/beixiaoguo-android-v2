package com.beixiaoguo.mobile.v2.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.beixiaoguo.domain.v2.WorkCardV2

enum class AppTab(val label: String) {
    FEED("推荐"),
    RANK("排行榜"),
    NEW("新剧"),
    SEARCH("搜索"),
    MINE("我的"),
}

sealed interface AppRoute {
    data class Series(val card: WorkCardV2) : AppRoute
}

class AppRouter {
    var tab by mutableStateOf(AppTab.FEED)
        private set
    private val stacks = AppTab.entries.associateWith { mutableStateListOf<AppRoute>() }

    var searchText by mutableStateOf("")
    var searchQuery by mutableStateOf("")

    fun path(target: AppTab): List<AppRoute> = stacks.getValue(target)
    val top: AppRoute? get() = stacks.getValue(tab).lastOrNull()
    val canGoBack: Boolean get() = stacks.getValue(tab).isNotEmpty() || tab != AppTab.FEED

    fun select(target: AppTab) {
        tab = target
    }

    /** Opens the root of a tab for an external deep link, discarding stale detail routes. */
    fun openTabRoot(target: AppTab) {
        tab = target
        stacks.getValue(target).clear()
    }

    fun reselect(target: AppTab) {
        if (tab != target) {
            tab = target
            return
        }
        stacks.getValue(target).clear()
    }

    fun openSeries(card: WorkCardV2) {
        val current = top as? AppRoute.Series
        if (current?.card?.hardKey == card.hardKey) return
        stacks.getValue(tab).add(AppRoute.Series(card))
    }

    /** Replaces the top Series route (e.g. season switch) so Back exits the drama in one tap. */
    fun replaceTopSeries(card: WorkCardV2) {
        val stack = stacks.getValue(tab)
        if (stack.isEmpty()) {
            stack.add(AppRoute.Series(card))
        } else {
            stack[stack.lastIndex] = AppRoute.Series(card)
        }
    }

    fun snapshotSeriesStacks(): Map<AppTab, List<WorkCardV2>> =
        stacks.mapValues { (_, list) -> list.mapNotNull { (it as? AppRoute.Series)?.card } }

    fun restore(targetTab: AppTab, seriesStacks: Map<AppTab, List<WorkCardV2>>) {
        tab = targetTab
        AppTab.entries.forEach { t ->
            val stack = stacks.getValue(t)
            stack.clear()
            seriesStacks[t].orEmpty().forEach { stack.add(AppRoute.Series(it)) }
        }
    }

    fun submitSearch(raw: String) {
        val q = raw.trim()
        if (q.isEmpty()) return
        searchText = q
        searchQuery = q
    }

    fun back() {
        val stack = stacks.getValue(tab)
        if (stack.isNotEmpty()) {
            stack.removeAt(stack.lastIndex)
        } else if (tab != AppTab.FEED) {
            tab = AppTab.FEED
        }
    }
}
