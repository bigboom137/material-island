package app.materialisland.sources

import app.materialisland.island.ProgressTrack.Point
import app.materialisland.island.ProgressTrack.Segment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NoticePartsTest {
    private val red = 0xFF0000
    private fun lengths(vararg values: Int) = values.map { TrackPart(it, null) }

    @Test
    fun `segments share the bar by their length`() {
        val track = trackOf(listOf(TrackPart(50, red), TrackPart(150, null)), listOf(TrackPart(100, red)))!!
        assertEquals(listOf(Segment(0f, 0.25f, red), Segment(0.25f, 1f, null)), track.segments)
        assertEquals(listOf(Point(0.5f, red)), track.points)
    }

    @Test
    fun `a bar with nothing special about it is a plain one`() {
        assertNull(trackOf(emptyList(), emptyList()))
        assertNull(trackOf(lengths(0, -5), emptyList()))
    }

    @Test
    fun `points alone count to a hundred, and those off the bar are left out`() {
        val track = trackOf(emptyList(), lengths(25, 101, -1))!!
        assertEquals(listOf(Segment(0f, 1f, null)), track.segments)
        assertEquals(listOf(Point(0.25f, null)), track.points)
    }

    @Test
    fun `too many segments become one`() {
        assertEquals(listOf(Segment(0f, 1f, red)), trackOf(List(11) { TrackPart(1, red) }, emptyList())!!.segments)
        assertEquals(listOf(Segment(0f, 1f, null)), trackOf(List(11) { TrackPart(1, it) }, emptyList())!!.segments)
    }

    @Test
    fun `huge lengths do not overflow`() {
        val track = trackOf(lengths(Int.MAX_VALUE, Int.MAX_VALUE), emptyList())!!
        assertEquals(listOf(0.5f, 1f), track.segments.map { it.to })
    }

    @Test
    fun `the segment under way is cut in two`() {
        val track = trackOf(lengths(50, 50), emptyList())!!
        assertEquals(
            listOf(TrackPiece(0f, 0.5f, null, false), TrackPiece(0.5f, 0.75f, null, false), TrackPiece(0.75f, 1f, null, true)),
            track.pieces(0.75f),
        )
        assertEquals(listOf(false, true), track.pieces(0.5f).map { it.ahead })
        assertEquals(listOf(false, false), track.copy(dimsAhead = false).pieces(0.75f).map { it.ahead })
    }

    @Test
    fun `sender is named only where the title does not already`() {
        assertEquals("Ada: Hi", messageLine("Ada", "Family", "Hi"))
        assertEquals("Hi", messageLine("Ada", null, "Hi"))
        assertEquals("Hi", messageLine("Ada", "Ada", "Hi"))
        assertEquals("Hi", messageLine("", "Family", "Hi"))
        assertEquals("Ada", messageLine("Ada", "Family", ""))
    }

    @Test
    fun `a message is as old as the app says, but never from the future`() {
        assertEquals(500L, sentAt(500, showsTime = true, postedAt = 1_000))
        assertEquals(1_000L, sentAt(500, showsTime = false, postedAt = 1_000))
        assertEquals(1_000L, sentAt(5_000, showsTime = true, postedAt = 1_000))
        assertEquals(1_000L, sentAt(0, showsTime = true, postedAt = 1_000))
    }

    @Test
    fun `large icons keep their proportions`() {
        assertEquals(100 to 100, coverSize(48, 48, 100))
        assertEquals(178 to 100, coverSize(320, 180, 100))
        assertEquals(100 to 400, coverSize(10, 1000, 100))
        assertEquals(100 to 100, coverSize(-1, -1, 100))
    }

    @Test
    fun `charged is said once on the way up`() {
        val levels = listOf(null, 78, 79, 80, 81, 100)
        fun said(target: Int) = levels.zipWithNext().filter { (before, now) -> chargesTo(target, before, now!!) }.map { it.second }
        assertEquals(listOf(80), said(80))
        assertEquals(listOf(100), said(90))
        assertEquals(emptyList<Int>(), said(0))
        // It was there before the charger was.
        assertEquals(false, chargesTo(80, null, 85))
    }
}
