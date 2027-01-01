package com.zionhuang.music.playback

import android.annotation.SuppressLint
import android.app.Application
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zionhuang.music.R
import com.zionhuang.music.constants.AutoLoadMoreKey
import com.zionhuang.music.constants.HideExplicitKey
import com.zionhuang.music.extensions.metadata
import com.zionhuang.music.models.MediaMetadata
import com.zionhuang.music.playback.queues.Queue
import com.zionhuang.music.utils.dataStore
import com.zionhuang.music.utils.get
import com.zionhuang.music.utils.reportException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Plays online tracks from the bottom bar through the visible YouTube embedded player.
 *
 * YouTube controls streaming, availability and ads: no direct media URL is ever resolved, and
 * playback pauses when the application is not visible. The queue survives a screen rotation, the
 * WebView does not: the new one resumes from the last known position.
 */
class OnlinePlayer(application: Application) : AndroidViewModel(application) {
    data class State(
        /** The bar is on screen, possibly still waiting for its first track. */
        val active: Boolean = false,
        val track: MediaMetadata? = null,
        val isPlaying: Boolean = false,
        val isEnded: Boolean = false,
        val positionMs: Long = 0,
        val durationMs: Long = 0,
        val hasNext: Boolean = false,
        val hasPrevious: Boolean = false,
        /** Error code of the YouTube player, or one of this class. */
        val error: Int? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var source: Queue? = null
    private var queue: OnlineQueue<MediaMetadata>? = null
    private var queueJob: Job? = null
    private var moreJob: Job? = null

    private var webView: WebView? = null
    private var pageReady = false
    private var scriptFailed = false
    private var inBackground = false
    private var token = 0

    fun play(newSource: Queue) {
        queueJob?.cancel()
        moreJob?.cancel()
        source = newSource
        queue = null
        // From here on, events of the previous track no longer matter.
        token++
        _state.value = State(active = true, isPlaying = true)
        val preload = newSource.preloadItem
        if (preload != null) {
            show(OnlineQueue(listOf(preload), 0))
        } else {
            // Silence the previous track while the new queue is being fetched.
            run(OnlinePlayerPage.pause())
        }

        queueJob = viewModelScope.launch {
            val app = getApplication<Application>()
            val loaded = try {
                val status = withContext(Dispatchers.IO) { newSource.getInitialStatus() }
                val hideExplicit = app.dataStore.get(HideExplicitKey, false)
                OnlineQueue.from(
                    items = status.items.mapNotNull { it.metadata },
                    startIndex = status.mediaItemIndex,
                    playing = preload,
                    id = { it.id },
                    isHidden = { hideExplicit && it.explicit },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportException(e)
                null
            }
            when {
                // The selected track is already playing: only what surrounds it changes.
                loaded != null && preload != null -> setQueue(loaded)
                loaded != null -> show(loaded)
                preload == null -> {
                    close()
                    Toast.makeText(app, R.string.official_music_open_failed, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun togglePlayPause() {
        val current = _state.value
        when {
            current.track == null -> _state.update { it.copy(isPlaying = !it.isPlaying) }
            current.error != null -> retry()
            current.isEnded -> {
                _state.update { it.copy(isEnded = false, isPlaying = true, positionMs = 0) }
                load()
            }
            current.isPlaying -> pause()
            else -> {
                _state.update { it.copy(isPlaying = true) }
                run(OnlinePlayerPage.play())
            }
        }
    }

    fun pause() {
        _state.update { it.copy(isPlaying = false) }
        run(OnlinePlayerPage.pause())
    }

    fun next() {
        queue?.next()?.let(::show)
    }

    fun previous() {
        queue?.previous()?.let(::show)
    }

    fun close() {
        queueJob?.cancel()
        moreJob?.cancel()
        source = null
        queue = null
        token++
        // The bar leaves the screen and releases the WebView.
        _state.value = State()
    }

    private fun retry() {
        _state.update { it.copy(error = null, isPlaying = true) }
        // The page may have failed to load the player script, so start over from it.
        webView?.let(::loadPage)
    }

    private fun show(newQueue: OnlineQueue<MediaMetadata>) {
        _state.update {
            State(active = true, track = newQueue.current, isPlaying = it.isPlaying || it.track != null)
        }
        setQueue(newQueue)
        load()
    }

    private fun setQueue(newQueue: OnlineQueue<MediaMetadata>) {
        queue = newQueue
        _state.update { it.copy(hasNext = newQueue.hasNext, hasPrevious = newQueue.hasPrevious) }
        loadMoreIfNeeded()
    }

    private fun loadMoreIfNeeded() {
        val source = source ?: return
        val queue = queue ?: return
        if (moreJob?.isActive == true || queue.items.lastIndex - queue.index > 2) return
        if (!source.hasNextPage()) return
        val dataStore = getApplication<Application>().dataStore
        if (!dataStore.get(AutoLoadMoreKey, true)) return
        moreJob = viewModelScope.launch {
            try {
                val hideExplicit = dataStore.get(HideExplicitKey, false)
                val more = withContext(Dispatchers.IO) { source.nextPage() }
                    .mapNotNull { it.metadata }
                    .filterNot { hideExplicit && it.explicit }
                this@OnlinePlayer.queue?.append(more)?.let { extended ->
                    this@OnlinePlayer.queue = extended
                    _state.update { it.copy(hasNext = extended.hasNext) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportException(e)
            }
        }
    }

    private fun load() {
        token++
        val current = _state.value
        val track = current.track ?: return
        if (scriptFailed) {
            // Without its script the page cannot play anything: reload it, then load the track.
            webView?.let(::loadPage)
            return
        }
        val script = OnlinePlayerPage.load(
            videoId = track.id,
            startSeconds = current.positionMs / 1000,
            autoplay = current.isPlaying && !inBackground,
            token = token,
        )
        if (script == null) {
            _state.update { it.copy(isPlaying = false, error = ERROR_INVALID_ID) }
        } else {
            run(script)
        }
    }

    private fun run(script: String) {
        if (pageReady) webView?.evaluateJavascript(script, null)
    }

    @SuppressLint("SetJavaScriptEnabled")
    internal fun attach(view: WebView) {
        webView = view
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            // Playback only ever starts after the user has selected a track.
            mediaPlaybackRequiresUserGesture = false
        }
        view.addJavascriptInterface(Bridge(view), OnlinePlayerPage.BRIDGE)
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                // Links selected inside the player open in the official app or in a browser.
                if (request.hasGesture()) OfficialMusicLauncher.openExternal(view.context, request.url)
                return true
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                // Without this the system would terminate the whole application.
                if (webView === view) close()
                return true
            }
        }
        loadPage(view)
    }

    private fun loadPage(view: WebView) {
        pageReady = false
        scriptFailed = false
        // The base URL identifies the embedding Android application to YouTube, as it requires.
        view.loadDataWithBaseURL(
            "https://${view.context.packageName}", OnlinePlayerPage.html, "text/html", "utf-8", null
        )
    }

    internal fun detach(view: WebView) {
        if (webView === view) {
            webView = null
            pageReady = false
        }
        view.destroy()
    }

    internal fun onVisible() {
        inBackground = false
        webView?.onResume()
    }

    /** @param recreating true on a configuration change, after which playback has to continue. */
    internal fun onHidden(recreating: Boolean) {
        if (recreating) return
        inBackground = true
        pause()
        webView?.onPause()
    }

    /**
     * Called by the page on a WebView thread. Since embedded frames can reach it too, it only
     * accepts numbers and only affects what the bar displays.
     */
    private inner class Bridge(private val view: WebView) {
        private fun post(eventToken: Int?, action: () -> Unit) {
            mainHandler.post {
                if (webView === view && (eventToken == null || eventToken == token)) action()
            }
        }

        @JavascriptInterface
        fun onPageReady() = post(null) {
            pageReady = true
            load()
        }

        /** The player script could not be loaded, whichever track was requested. */
        @JavascriptInterface
        fun onScriptError() = post(null) {
            scriptFailed = true
            _state.update { it.copy(isPlaying = false, error = ERROR_SCRIPT) }
        }

        @JavascriptInterface
        fun onState(eventToken: Int, playerState: Int) = post(eventToken) {
            when (playerState) {
                STATE_PLAYING, STATE_BUFFERING ->
                    if (inBackground) pause()
                    else _state.update { it.copy(isPlaying = true, isEnded = false, error = null) }

                STATE_PAUSED, STATE_CUED -> _state.update { it.copy(isPlaying = false) }
                STATE_ENDED -> {
                    val next = queue?.next()
                    if (next != null) show(next)
                    else _state.update { it.copy(isPlaying = false, isEnded = true) }
                }
            }
        }

        @JavascriptInterface
        fun onProgress(eventToken: Int, position: Double, duration: Double) = post(eventToken) {
            _state.update {
                it.copy(positionMs = (position * 1000).toLong(), durationMs = (duration * 1000).toLong())
            }
        }

        @JavascriptInterface
        fun onError(eventToken: Int, code: Int) = post(eventToken) {
            _state.update { it.copy(isPlaying = false, error = code) }
        }
    }

    companion object {
        private const val STATE_ENDED = 0
        private const val STATE_PLAYING = 1
        private const val STATE_PAUSED = 2
        private const val STATE_BUFFERING = 3
        private const val STATE_CUED = 5

        private const val ERROR_INVALID_ID = 2
        private const val ERROR_SCRIPT = -1

        /** The owner does not allow the track to be played outside YouTube. */
        fun isEmbeddingForbidden(error: Int) = error == 101 || error == 150
    }
}
