package com.zionhuang.music.playback

/**
 * Public watch/playlist addresses only. This class never resolves or downloads media.
 */
object OfficialMusicLink {
    private val videoIdPattern = Regex("[A-Za-z0-9_-]{11}")
    private val playlistIdPattern = Regex("[A-Za-z0-9_-]{2,128}")

    fun track(videoId: String?, playlistId: String? = null): String? {
        val video = videoId?.takeIf(videoIdPattern::matches) ?: return null
        val playlist = playlistId?.takeIf(playlistIdPattern::matches)
        return "https://music.youtube.com/watch?v=$video" +
            (playlist?.let { "&list=$it" } ?: "")
    }

    fun playlist(playlistId: String?): String? =
        playlistId?.takeIf(playlistIdPattern::matches)?.let {
            "https://music.youtube.com/playlist?list=$it"
        }

    fun from(videoId: String?, playlistId: String? = null): String? =
        track(videoId, playlistId) ?: playlist(playlistId)
}
