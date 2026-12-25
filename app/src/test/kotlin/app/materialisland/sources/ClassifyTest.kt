package app.materialisland.sources

import android.app.Notification
import app.materialisland.island.NoticeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClassifyTest {
    @Test
    fun `media and group summaries are handled elsewhere`() {
        assertNull(classify(NoticeFacts(hasMediaSession = true, ongoing = true)))
        assertNull(classify(NoticeFacts(groupSummary = true)))
    }

    @Test
    fun `calls are recognised with and without call style`() {
        assertEquals(NoticeKind.CALL, classify(NoticeFacts(template = "android.app.Notification\$CallStyle")))
        assertEquals(NoticeKind.CALL, classify(NoticeFacts(category = Notification.CATEGORY_CALL, ongoing = true)))
        assertEquals(NoticeKind.CALL, classify(NoticeFacts(category = Notification.CATEGORY_CALL, fullScreen = true)))
        // An alarm wants the screen, too.
        assertEquals(NoticeKind.MESSAGE, classify(NoticeFacts(category = Notification.CATEGORY_ALARM, fullScreen = true)))
    }

    @Test
    fun `missed call is an ordinary message`() {
        assertEquals(NoticeKind.MESSAGE, classify(NoticeFacts(category = Notification.CATEGORY_CALL)))
    }

    @Test
    fun `ongoing work is sorted by what it shows`() {
        assertEquals(NoticeKind.PROGRESS, classify(NoticeFacts(ongoing = true, hasProgress = true)))
        assertEquals(NoticeKind.TIMER, classify(NoticeFacts(ongoing = true, hasChronometer = true)))
        assertEquals(
            NoticeKind.NAVIGATION,
            classify(NoticeFacts(ongoing = true, category = Notification.CATEGORY_NAVIGATION, hasProgress = true)),
        )
        assertEquals(NoticeKind.LIVE, classify(NoticeFacts(ongoing = true, promoted = true)))
    }

    @Test
    fun `a clock's own count is a timer, ongoing or not`() {
        assertEquals(NoticeKind.TIMER, classify(NoticeFacts(customCount = true)))
        assertEquals(NoticeKind.TIMER, classify(NoticeFacts(customCount = true, ongoing = true)))
        assertNull(classify(NoticeFacts(customCount = true, groupSummary = true)))
    }

    @Test
    fun `counts are read from text`() {
        assertEquals(16_000L, parseCount("00:16"))
        assertEquals(3_723_000L, parseCount(" 1:02:03 "))
        assertEquals(-5_000L, parseCount("\u221200:05"))
        assertEquals(75_000L, parseCount("\u0661:\u0661\u0665"))
        listOf("Tea", "16", "10:15 AM", "1:2:3", "").forEach { assertNull(it, parseCount(it)) }
    }

    @Test
    fun `background service notifications are ignored`() {
        assertNull(classify(NoticeFacts(ongoing = true)))
        assertNull(classify(NoticeFacts(category = Notification.CATEGORY_SERVICE)))
    }

    @Test
    fun `finished download becomes a message`() {
        assertEquals(NoticeKind.MESSAGE, classify(NoticeFacts(hasProgress = true, ongoing = false)))
    }
}
