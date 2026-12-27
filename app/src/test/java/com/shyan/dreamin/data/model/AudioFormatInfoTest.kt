package com.shyan.dreamin.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFormatInfoTest {

    private fun shown(url: String) = AudioFormatInfo.of(StreamInfo.fromUrl(url))

    @Test fun jioSaavnShowsTheFileItReallyPlays() {
        val top = shown("https://aac.saavncdn.com/1/abc_320.mp4")
        assertEquals("JioSaavn", top.source)
        assertEquals("320 kbps", top.bitrateLabel)
        assertEquals("160 kbps", shown("https://aac.saavncdn.com/1/abc_160.mp4").bitrateLabel)
        assertEquals("160 kbps", shown("https:\\/\\/ac.cf.saavncdn.com\\/1\\/abc_160.mp4?Expires=1").bitrateLabel)
    }

    @Test fun youTubeBitrateComesFromTheLink() {
        // 4,000,000 bytes over 250 s is 128 kbps.
        val info = shown("https://rr1---sn-a.googlevideo.com/videoplayback?itag=251&clen=4000000&dur=250.0")
        assertEquals("YouTube Music", info.source)
        assertEquals("128 kbps", info.bitrateLabel)
    }

    @Test fun whatIsNotKnownSaysSo() {
        assertEquals("Unknown", shown("https://rr1---sn-a.googlevideo.com/videoplayback?itag=251").bitrateLabel)
        val file = shown("/data/user/0/com.shyan.dreamin/files/downloads/x.m4a")
        assertEquals("Downloaded file", file.source)
        assertEquals("Unknown", file.bitrateLabel)
        val nothing = AudioFormatInfo.of(null)
        assertEquals("Unknown", nothing.source)
        assertEquals("Unknown", nothing.codecLabel)
        assertEquals("Unknown", nothing.sampleRateLabel)
        assertEquals("Unknown", nothing.channelsLabel)
        assertEquals("", nothing.displayQualityBadge)
    }

    @Test fun theOpenedFileWinsOverTheLink() {
        val info = AudioFormatInfo.of(
            StreamInfo.fromUrl("https://aac.saavncdn.com/1/abc_320.mp4"),
            mimeType = "audio/mp4a-latm", averageBitrateBps = 159_800, sampleRateHz = 44_100, channelCount = 2
        )
        assertEquals("160k AAC", info.displayQualityBadge)
        assertEquals("44.1 kHz", info.sampleRateLabel)
        assertEquals("Stereo", info.channelsLabel)
        // Media3 reports -1 for values the file doesn't carry.
        val partial = AudioFormatInfo.of(null, mimeType = "audio/opus", averageBitrateBps = -1, sampleRateHz = -1, channelCount = -1)
        assertEquals("Opus", partial.displayQualityBadge)
        assertEquals("Unknown", partial.sampleRateLabel)
        assertTrue(AudioFormatInfo.of(null, mimeType = "audio/flac").isLossless)
    }
}
