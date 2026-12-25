package app.materialisland.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeRoomTest {
    @Test
    fun `text and picture stay inside the overlay at any font size`() {
        for (height in listOf(360, 411, 480)) for (line in listOf(17f, 20f, 26f, 37.3f)) for (photo in listOf(true, false)) for (bar in listOf(true, false)) {
            val room = noticeRoom(height, line, photo, bar)
            val used = 160 + 2.9f * line + room.textLines * line +
                (if (room.photoDp > 0) room.photoDp + 16 else 0) + if (bar) 40 else 0
            assertTrue("$height $line $photo $bar: $used", used <= height || room == NoticeRoom(3, 0))
        }
    }

    @Test
    fun `more text without a picture, and no picture where it would be tiny`() {
        assertEquals(NoticeRoom(12, 0), noticeRoom(480, 20f, hasPhoto = false, hasBar = false))
        assertEquals(NoticeRoom(3, 186), noticeRoom(480, 20f, hasPhoto = true, hasBar = false))
        assertEquals(0, noticeRoom(360, 37.3f, hasPhoto = true, hasBar = false).photoDp)
    }

    @Test
    fun `the largest font leaves room for the buttons`() {
        // Measured with 7 lines on a phone: 250 dp around the text, which was 20 more than there was.
        assertEquals(5, noticeRoom(480, 37.3f, hasPhoto = false, hasBar = false).textLines)
    }

    @Test
    fun `age of a message`() {
        assertEquals("now", ago(-5_000))
        assertEquals("now", ago(59_000))
        assertEquals("1 min", ago(60_000))
        assertEquals("2 h", ago(150 * 60_000))
        assertEquals("3 d", ago(80L * 3_600_000))
    }
}
