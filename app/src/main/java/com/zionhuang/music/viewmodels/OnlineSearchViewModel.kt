package com.zionhuang.music.viewmodels

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.YouTube.SearchFilter.Companion.FILTER_SONG
import com.zionhuang.innertube.models.filterExplicit
import com.zionhuang.innertube.pages.SearchSummaryPage
import com.zionhuang.music.constants.HideExplicitKey
import com.zionhuang.music.models.ItemsPage
import com.zionhuang.music.utils.dataStore
import com.zionhuang.music.utils.get
import com.zionhuang.music.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.collections.set

@HiltViewModel
class OnlineSearchViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    val query = savedStateHandle.get<String>("query")!!
    val filter = MutableStateFlow<YouTube.SearchFilter?>(null)
    var summaryPage by mutableStateOf<SearchSummaryPage?>(null)
        private set
    var summaryLoading by mutableStateOf(true)
        private set
    var summaryFailed by mutableStateOf(false)
        private set
    val viewStateMap = mutableStateMapOf<String, ItemsPage?>()
    private val loadingMoreFilters = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            // A slow unfiltered search must not delay a newly selected filter.
            filter.collectLatest { selected ->
                if (selected == null) {
                    if (summaryPage == null) loadSummary()
                } else {
                    loadFiltered(selected)
                }
            }
        }
    }

    private suspend fun loadSummary() = coroutineScope {
        summaryLoading = true
        summaryFailed = false
        // Normally use only the single, complete summary request. If it is
        // slow, reuse a song-filter response as an immediately usable preview.
        val preview = launch {
            delay(350)
            if (summaryPage == null) loadFiltered(FILTER_SONG)
        }
        try {
            val result = YouTube.searchSummary(query)
            currentCoroutineContext().ensureActive()
            if (result.isSuccess) {
                val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                currentCoroutineContext().ensureActive()
                summaryPage = result.getOrThrow().filterExplicit(hideExplicit)
                preview.cancelAndJoin()
            } else {
                result.exceptionOrNull()?.let { reportException(it) }
                summaryFailed = true
                // Keep any successfully retrieved song preview on failure.
                preview.join()
            }
        } finally {
            summaryLoading = false
        }
    }

    private suspend fun loadFiltered(selected: YouTube.SearchFilter) {
        if (viewStateMap[selected.value] != null) return
        val result = YouTube.search(query, selected)
        currentCoroutineContext().ensureActive()
        result.onSuccess {
            val hideExplicit = context.dataStore.get(HideExplicitKey, false)
            currentCoroutineContext().ensureActive()
            viewStateMap[selected.value] = ItemsPage(
                it.items.distinctBy { item -> item.id }.filterExplicit(hideExplicit),
                it.continuation
            )
        }.onFailure {
            reportException(it)
        }
    }

    fun loadMore() {
        val selected = filter.value?.value ?: return
        viewModelScope.launch {
            if (!loadingMoreFilters.add(selected)) return@launch
            try {
                val viewState = viewStateMap[selected] ?: return@launch
                val continuation = viewState.continuation ?: return@launch
                val searchResult = YouTube.searchContinuation(continuation).getOrNull() ?: return@launch
                currentCoroutineContext().ensureActive()
                val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                currentCoroutineContext().ensureActive()
                viewStateMap[selected] = ItemsPage(
                    (viewState.items + searchResult.items)
                        .distinctBy { it.id }
                        .filterExplicit(hideExplicit),
                    searchResult.continuation
                )
            } finally {
                loadingMoreFilters.remove(selected)
            }
        }
    }
}
