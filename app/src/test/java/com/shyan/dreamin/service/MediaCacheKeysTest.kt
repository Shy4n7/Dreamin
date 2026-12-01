package com.shyan.dreamin.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaCacheKeysTest {

    @Test
    fun `re-signed CDN url keeps the same key`() {
        val a = "https://aac.saavncdn.com/123/abc_320.mp4?Expires=1&Signature=x"
        val b = "https://aac.saavncdn.com/123/abc_320.mp4?Expires=2&Signature=y"
        assertEquals(MediaCacheKeys.forStream("s1", a), MediaCacheKeys.forStream("s1", b))
        assertEquals("s1|aac.saavncdn.com/123/abc_320.mp4", MediaCacheKeys.forStream("s1", a))
    }

    @Test
    fun `different file, host or song gets a different key`() {
        val base = MediaCacheKeys.forStream("s1", "https://aac.saavncdn.com/123/abc_320.mp4")
        assertNotEquals(base, MediaCacheKeys.forStream("s1", "https://aac.saavncdn.com/123/abc_160.mp4"))
        assertNotEquals(base, MediaCacheKeys.forStream("s1", "https://ac.cf.saavncdn.com/123/abc_320.mp4"))
        assertNotEquals(base, MediaCacheKeys.forStream("s2", "https://aac.saavncdn.com/123/abc_320.mp4"))
    }

    @Test
    fun `youtube key uses video id and format, not the signature`() {
        val a = "https://rr1---sn-x.googlevideo.com/videoplayback?expire=1&id=o-AB&itag=251&sig=1"
        val b = "https://rr5---sn-y.googlevideo.com/videoplayback?itag=251&sig=2&id=o-AB&expire=9"
        assertEquals("yt_v|yt|o-AB|251", MediaCacheKeys.forStream("yt_v", a))
        assertEquals(MediaCacheKeys.forStream("yt_v", a), MediaCacheKeys.forStream("yt_v", b))
        assertNotEquals(
            MediaCacheKeys.forStream("yt_v", a),
            MediaCacheKeys.forStream("yt_v", a.replace("itag=251", "itag=140"))
        )
    }

    @Test
    fun `local files and unidentifiable urls keep the default key`() {
        assertNull(MediaCacheKeys.forStream("s1", "/data/user/0/app/files/downloads/s1.m4a"))
        assertNull(MediaCacheKeys.forStream("s1", "file:///sdcard/a.m4a"))
        assertNull(MediaCacheKeys.forStream("s1", "https://rr1.googlevideo.com/videoplayback?itag=251"))
        assertNull(MediaCacheKeys.forStream("s1", "https://example.com"))
    }

    @Test
    fun `escaped slashes and spaces are normalized`() {
        assertEquals("https://a.com/x%20y.mp4", MediaCacheKeys.normalizeHttpUrl(" https:\\/\\/a.com\\/x y.mp4 "))
    }
}
