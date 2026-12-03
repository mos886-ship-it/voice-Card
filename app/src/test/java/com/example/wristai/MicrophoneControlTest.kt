package com.example.wristai

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MicrophoneControlTest {
    @Test fun aSecondCaptureCannotTakeTheMicAndStaleReleaseDoesNotFreeIt() {
        val control = MicrophoneControl()
        val old = control.acquire(MicrophoneControl.Owner.PHONE_RECORDING)
        assertNotNull(old)
        assertNull(control.acquire(MicrophoneControl.Owner.REMOTE_TALK))
        control.release(old)
        val current = control.acquire(MicrophoneControl.Owner.REMOTE_TALK)
        assertNotNull(current)
        control.release(old)
        assertNull(control.acquire(MicrophoneControl.Owner.LIVE_TRANSLATION))
        control.release(current)
        assertNotNull(control.acquire(MicrophoneControl.Owner.LIVE_TRANSLATION))
    }
}
