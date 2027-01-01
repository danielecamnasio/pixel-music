package com.zionhuang.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OnlinePlayerPageTest {
    @Test
    fun loadsOnlyWellFormedIdentifiers() {
        assertEquals("music.load('AbC123_-xYZ',12,true,3)", OnlinePlayerPage.load("AbC123_-xYZ", 12, true, 3))
        assertEquals("music.load('AbC123_-xYZ',0,false,1)", OnlinePlayerPage.load("AbC123_-xYZ", -5, false, 1))
        assertNull(OnlinePlayerPage.load("');alert(1)//", 0, true, 1))
        assertNull(OnlinePlayerPage.load("", 0, true, 1))
    }

    @Test
    fun fullScreenPlayerCanContinueFromAPosition() {
        assertEquals(
            "https://www.youtube.com/embed/AbC123_-xYZ?autoplay=1&playsinline=1&start=42",
            OfficialMusicLink.embed(OfficialMusicLink.track("AbC123_-xYZ")!!, startSeconds = 42)
        )
    }
}
