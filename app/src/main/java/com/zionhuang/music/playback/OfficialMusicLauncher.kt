package com.zionhuang.music.playback

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/** Delegates playback to the official Android application, or its official website. */
internal object OfficialMusicLauncher {
    private const val MUSIC_PACKAGE = "com.google.android.apps.youtube.music"

    fun open(context: Context, url: String): Boolean {
        val uri = Uri.parse(url)
        if (uri.scheme != "https" || uri.host != "music.youtube.com" ||
            uri.userInfo != null || uri.path !in listOf("/watch", "/playlist")) return false

        val viewIntent = Intent(Intent.ACTION_VIEW, uri)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val officialAppIntent = Intent(viewIntent).setPackage(MUSIC_PACKAGE)
        return tryOpen(context, officialAppIntent) || tryOpen(context, viewIntent)
    }

    private fun tryOpen(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
