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
    fun `background service notifications are ignored`() {
        assertNull(classify(NoticeFacts(ongoing = true)))
        assertNull(classify(NoticeFacts(category = Notification.CATEGORY_SERVICE)))
    }

    @Test
    fun `finished download becomes a message`() {
        assertEquals(NoticeKind.MESSAGE, classify(NoticeFacts(hasProgress = true, ongoing = false)))
    }
}
