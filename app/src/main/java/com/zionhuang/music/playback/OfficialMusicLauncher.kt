package com.zionhuang.music.playback

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.zionhuang.music.MainActivity
import com.zionhuang.music.R

/** Opens links outside Music: in the official YouTube applications, or in a browser. */
internal object OfficialMusicLauncher {
    fun openExternal(context: Context, uri: Uri) {
        if (uri.scheme != "https" && uri.scheme != "http") return
        val viewIntent = Intent(Intent.ACTION_VIEW, uri)
        val isYouTube = uri.host in setOf("www.youtube.com", "youtube.com", "m.youtube.com", "music.youtube.com", "youtu.be")
        val candidates = buildList {
            if (isYouTube) {
                val pkg = if (uri.host == "music.youtube.com") "com.google.android.apps.youtube.music" else "com.google.android.youtube"
                add(Intent(viewIntent).setPackage(pkg))
            }
            add(Intent.createChooser(viewIntent, null).putExtra(
                Intent.EXTRA_EXCLUDE_COMPONENTS,
                arrayOf(ComponentName(context, MainActivity::class.java))
            ))
        }
        for (candidate in candidates) {
            try {
                context.startActivity(candidate)
                return
            } catch (_: ActivityNotFoundException) {
                // Try the next official destination.
            } catch (_: SecurityException) {
                // Try the next official destination.
            }
        }
        Toast.makeText(context, R.string.official_music_open_failed, Toast.LENGTH_LONG).show()
    }
}
