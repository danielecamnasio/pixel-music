package com.zionhuang.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineQueueTest {
    private fun from(items: List<String>, start: Int, playing: String? = null, hidden: Set<String> = emptySet()) =
        OnlineQueue.from(items, start, playing, { it }, { it in hidden })

    @Test
    fun movesBetweenTracksAndStopsAtBothEnds() {
        val first = OnlineQueue(listOf("a", "b"), 0)
        assertNull(first.previous())
        val last = first.next()!!
        assertEquals("b", last.current)
        assertNull(last.next())
        assertTrue(last.append(listOf("c")).hasNext)
        assertEquals("a", last.previous()!!.current)
    }

    @Test
    fun startsFromSelectedTrack() {
        assertEquals(OnlineQueue(listOf("a", "b", "c"), 1), from(listOf("a", "b", "c"), 1))
        assertEquals("a", from(listOf("a"), -1)!!.current)
        assertNull(from(emptyList(), 0))
    }

    @Test
    fun keepsTrackAlreadyPlaying() {
        assertEquals(OnlineQueue(listOf("a", "b"), 1), from(listOf("a", "b"), 0, playing = "b"))
        assertEquals(OnlineQueue(listOf("x", "a", "b"), 0), from(listOf("a", "b"), 1, playing = "x"))
        assertEquals(OnlineQueue(listOf("x"), 0), from(emptyList(), 0, playing = "x"))
        // The same track twice: the one indicated by the catalog wins.
        assertEquals(2, from(listOf("a", "b", "a"), 2, playing = "a")!!.index)
    }

    @Test
    fun hidesTracksWithoutLosingTheSelectedOne() {
        val queue = from(listOf("a", "b", "c", "d"), 2, hidden = setOf("a", "c", "d"))!!
        assertEquals(listOf("b", "c"), queue.items)
        assertEquals("c", queue.current)
        assertFalse(queue.hasNext)
    }
}
