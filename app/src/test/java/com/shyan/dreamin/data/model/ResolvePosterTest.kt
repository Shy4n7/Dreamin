package com.shyan.dreamin.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ResolvePosterTest {
    @Test fun ytThumbUpgradedToHqNotMaxres() {
        assertEquals(
            "https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg",
            Song.resolvePoster("x", "https://i.ytimg.com/vi/abcdefghijk/mqdefault.jpg")
        )
    }

    @Test fun signedYtThumbUnchanged() {
        val raw = "https://i.ytimg.com/vi/abcdefghijk/sddefault.jpg?sqp=abc&rs=xyz"
        assertEquals(raw, Song.resolvePoster("x", raw))
    }
}
