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

    /** Convert a canonical Music link into the documented, visible YouTube embed. */
    fun embed(url: String, autoplay: Boolean = true, startSeconds: Long = 0): String? {
        val trackMatch = Regex("https://music\\.youtube\\.com/watch\\?v=([A-Za-z0-9_-]{11})(?:&list=([A-Za-z0-9_-]{2,128}))?").matchEntire(url)
        val playlistMatch = Regex("https://music\\.youtube\\.com/playlist\\?list=([A-Za-z0-9_-]{2,128})").matchEntire(url)
        val mode = if (autoplay) "1" else "0"
        if (trackMatch != null) {
            val video = trackMatch.groupValues[1]
            val playlist = trackMatch.groupValues[2]
            return "https://www.youtube.com/embed/$video?autoplay=$mode&playsinline=1" +
                (if (playlist.isNotEmpty()) "&list=$playlist&listType=playlist" else "") +
                (if (startSeconds > 0) "&start=$startSeconds" else "")
        }
        if (playlistMatch != null) {
            val playlist = playlistMatch.groupValues[1]
            return "https://www.youtube.com/embed/videoseries?list=$playlist&listType=playlist&autoplay=$mode&playsinline=1"
        }
        return null
    }

    fun from(videoId: String?, playlistId: String? = null): String? =
        track(videoId, playlistId) ?: playlist(playlistId)
}
