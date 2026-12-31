package com.zionhuang.music.playback

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.zionhuang.music.MainActivity
import com.zionhuang.music.R

/**
 * Hosts the standard, visible YouTube embedded player for selected Music catalog IDs.
 * YouTube controls playback, availability, ads, and the complete player UI.
 * No direct media URLs, JavaScript bridge, or background playback.
 */
class OfficialMusicPlayerActivity : ComponentActivity() {
    private lateinit var root: FrameLayout
    private lateinit var content: LinearLayout
    private lateinit var webView: WebView
    private var musicUrl: String? = null
    private var firstResume = true
    private var fullscreenView: View? = null
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra(EXTRA_MUSIC_URL)
        if (url == null || OfficialMusicLink.embed(url) == null) {
            finish()
            return
        }
        musicUrl = url
        firstResume = savedInstanceState == null

        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }
        val toolbar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(4), dp(16), dp(4))
        }
        val back = Button(this).apply {
            text = getString(R.string.embedded_music_back)
            setOnClickListener { finish() }
        }
        val title = TextView(this).apply {
            text = getString(R.string.embedded_music_title)
            setTextColor(Color.WHITE)
            textSize = 20f
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        toolbar.addView(back, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        toolbar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        content.addView(toolbar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        webView = WebView(this).apply {
            setBackgroundColor(Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            // Autoplay is requested only after the user selects a track.
            settings.mediaPlaybackRequiresUserGesture = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (!request.isForMainFrame) return false
                    val uri = request.url
                    if (uri.scheme == "https" && uri.host == "www.youtube.com" &&
                        uri.path?.startsWith("/embed/") == true && uri.userInfo == null) return false
                    // Embedded links explicitly selected by the user go to the
                    // official YouTube app or a browser, not to an arbitrary WebView page.
                    if (request.hasGesture() && (uri.scheme == "https" || uri.scheme == "http")) {
                        openExternal(uri)
                    }
                    return true
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                    if (fullscreenView != null) {
                        callback.onCustomViewHidden()
                        return
                    }
                    fullscreenView = view
                    fullscreenCallback = callback
                    content.visibility = View.GONE
                    root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                }
                override fun onHideCustomView() {
                    leaveFullscreen()
                }
            }
        }
        content.addView(webView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(root)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (fullscreenView != null) leaveFullscreen() else finish()
            }
        })
    }

    override fun onResume() {
        super.onResume()
        if (!::webView.isInitialized) return
        webView.onResume()
        val destination = musicUrl?.let { OfficialMusicLink.embed(it, firstResume) } ?: return
        firstResume = false
        // Identify the actual embedding Android application to YouTube.
        webView.loadUrl(destination, mapOf("Referer" to "https://$packageName"))
    }

    override fun onPause() {
        if (::webView.isInitialized) {
            leaveFullscreen()
            // Remove the player when it is no longer visible; it must not
            // keep playing or showing ads in the background.
            webView.loadUrl("about:blank")
            webView.onPause()
        }
        super.onPause()
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            leaveFullscreen()
            webView.stopLoading()
            content.removeView(webView)
            webView.destroy()
        }
        super.onDestroy()
    }

    private fun leaveFullscreen() {
        fullscreenView?.let { root.removeView(it) }
        fullscreenView = null
        content.visibility = View.VISIBLE
        val callback = fullscreenCallback
        fullscreenCallback = null
        callback?.onCustomViewHidden()
    }

    private fun openExternal(uri: Uri) {
        val viewIntent = Intent(Intent.ACTION_VIEW, uri)
        val isYouTube = uri.host in setOf("www.youtube.com", "youtube.com", "m.youtube.com", "music.youtube.com", "youtu.be")
        val candidates = buildList {
            if (isYouTube) {
                val pkg = if (uri.host == "music.youtube.com") "com.google.android.apps.youtube.music" else "com.google.android.youtube"
                add(Intent(viewIntent).setPackage(pkg))
            }
            add(Intent.createChooser(viewIntent, null).putExtra(
                Intent.EXTRA_EXCLUDE_COMPONENTS,
                arrayOf(ComponentName(this@OfficialMusicPlayerActivity, MainActivity::class.java))
            ))
        }
        for (candidate in candidates) {
            try {
                startActivity(candidate)
                return
            } catch (_: ActivityNotFoundException) {
                // Try the next official destination.
            } catch (_: SecurityException) {
                // Try the next official destination.
            }
        }
        Toast.makeText(this, R.string.official_music_open_failed, Toast.LENGTH_LONG).show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    companion object {
        private const val EXTRA_MUSIC_URL = "official_music_url"

        fun open(context: Context, url: String): Boolean {
            if (OfficialMusicLink.embed(url) == null) return false
            return try {
                val intent = Intent(context, OfficialMusicPlayerActivity::class.java)
                    .putExtra(EXTRA_MUSIC_URL, url)
                if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            } catch (_: ActivityNotFoundException) {
                false
            } catch (_: SecurityException) {
                false
            }
        }
    }
}
