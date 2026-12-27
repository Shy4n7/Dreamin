package com.shyan.dreamin.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamFailureTest {
    private val plain = "https://aac.saavncdn.com/1/abc_320.mp4"
    private val signed = "https://ac.cf.saavncdn.com/1/abc_320.mp4?Expires=1&Signature=x"

    @Test fun missingFileIsGivenUpAtOnce() {
        for (status in listOf(403, 404, 410)) assertTrue(shouldGiveUpOnFile(2004, status, plain, alreadyRetried = false))
        assertTrue("a page instead of audio", shouldGiveUpOnFile(2003, null, plain, alreadyRetried = false))
        assertTrue("not a playable container", shouldGiveUpOnFile(3003, null, plain, alreadyRetried = false))
    }

    @Test fun droppedConnectionNeverLowersTheQuality() {
        for (code in listOf(2000, 2001, 2002)) {
            assertFalse(shouldGiveUpOnFile(code, null, plain, alreadyRetried = false))
            assertFalse(shouldGiveUpOnFile(code, null, plain, alreadyRetried = true))
        }
    }

    @Test fun busyServerGetsOneRetryFirst() {
        assertFalse(shouldGiveUpOnFile(2004, 503, plain, alreadyRetried = false))
        assertTrue(shouldGiveUpOnFile(2004, 503, plain, alreadyRetried = true))
    }

    @Test fun signedLinkMayOnlyHaveExpired() {
        assertFalse(shouldGiveUpOnFile(2004, 403, signed, alreadyRetried = false))
        assertTrue(shouldGiveUpOnFile(2004, 403, signed, alreadyRetried = true))
    }

    @Test fun audioOutputFaultIsNotTheFile() {
        assertFalse(shouldGiveUpOnFile(5001, null, plain, alreadyRetried = true))
    }
}
