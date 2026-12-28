package app.materialisland.sources

import android.media.AudioManager.MODE_IN_CALL
import android.media.AudioManager.MODE_IN_COMMUNICATION
import android.media.AudioManager.MODE_NORMAL
import android.media.AudioManager.MODE_RINGTONE
import app.materialisland.island.NoticeAction.Ends
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallsTest {
    @Test
    fun `declining a second call leaves the first alone`() {
        assertTrue(endsTheRightCall(Ends.RINGING, MODE_RINGTONE))
        assertFalse(endsTheRightCall(Ends.RINGING, MODE_IN_CALL))
        assertFalse(endsTheRightCall(Ends.RINGING, MODE_IN_COMMUNICATION))
    }

    @Test
    fun `hanging up is left to the app during an internet call`() {
        assertTrue(endsTheRightCall(Ends.ONGOING, MODE_IN_CALL))
        assertTrue(endsTheRightCall(Ends.ONGOING, MODE_NORMAL))
        assertFalse(endsTheRightCall(Ends.ONGOING, MODE_IN_COMMUNICATION))
    }

    @Test
    fun `finds the button to hang up by its name`() {
        assertTrue(saysHangUp("End call"))
        assertTrue(saysHangUp(" HANG UP "))
        assertFalse(saysHangUp("Speaker"))
        assertFalse(saysHangUp("Send message"))
    }
}
