package com.zionhuang.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfficialMusicLinkTest {
    @Test
    fun opensSelectedTrackOnOfficialHost() {
        assertEquals(
            "https://music.youtube.com/watch?v=AbC123_-xYZ",
            OfficialMusicLink.track("AbC123_-xYZ")
        )
    }

    @Test
    fun preservesValidOnlinePlaylistContext() {
        assertEquals(
            "https://music.youtube.com/watch?v=AbC123_-xYZ&list=PLabc123",
            OfficialMusicLink.from("AbC123_-xYZ", "PLabc123")
        )
        assertEquals(
            "https://music.youtube.com/playlist?list=PLabc123",
            OfficialMusicLink.from(null, "PLabc123")
        )
    }

    @Test
    fun rejectsUntrustedIdentifiersAndUrlInjection() {
        assertNull(OfficialMusicLink.track("https://example.org"))
        assertNull(OfficialMusicLink.track("abc"))
        assertNull(OfficialMusicLink.playlist("PLx&redirect=other"))
        assertNull(OfficialMusicLink.from(null, null))
        assertEquals(
            "https://music.youtube.com/watch?v=AbC123_-xYZ",
            OfficialMusicLink.track("AbC123_-xYZ", "PLx&redirect=other")
        )
    }
}
