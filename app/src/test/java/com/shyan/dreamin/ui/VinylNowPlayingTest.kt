package com.shyan.dreamin.ui

import com.shyan.dreamin.ui.components.DownloadStatus
import com.shyan.dreamin.ui.components.downloadDescription
import com.shyan.dreamin.ui.components.downloadLabel
import com.shyan.dreamin.ui.components.downloadStatusOf
import com.shyan.dreamin.ui.components.recordAngle
import com.shyan.dreamin.ui.theme.readableAccentOnDark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VinylNowPlayingTest {

    private fun lightness(argb: Int): Float {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        return (maxOf(r, g, b) + minOf(r, g, b)) / 2f
    }

    @Test
    fun `a dark cover color is lifted so it reads on the black background`() {
        val lifted = readableAccentOnDark(0xFF2E1065.toInt())
        assertEquals(0.62f, lightness(lifted), 0.01f)
        // The hue stays violet: blue is still the strongest channel and red beats green.
        val r = (lifted shr 16) and 0xFF
        val g = (lifted shr 8) and 0xFF
        val b = lifted and 0xFF
        assertTrue(b > r && r > g)
    }

    @Test
    fun `a color that is already light enough is left alone`() {
        assertEquals(0xFF8B5CF6.toInt(), readableAccentOnDark(0xFF8B5CF6.toInt()))
    }

    @Test
    fun `a grey cover gives a light grey accent`() {
        val lifted = readableAccentOnDark(0xFF333333.toInt())
        assertEquals(0xFF9E9E9E.toInt(), lifted)
    }

    @Test
    fun `the record turns at a calm steady speed and wraps at a full turn`() {
        assertEquals(0f, recordAngle(0.0), 0.001f)
        assertEquals(120f, recordAngle(1.0), 0.001f)
        assertEquals(0f, recordAngle(3.0), 0.001f)
        assertEquals(60f, recordAngle(3.5), 0.001f)
    }

    @Test
    fun `download status follows saved first, then saving`() {
        assertEquals(DownloadStatus.Saved, downloadStatusOf(isDownloaded = true, isDownloading = true, progress = 0.4f))
        assertEquals(DownloadStatus.Saving(0.4f), downloadStatusOf(isDownloaded = false, isDownloading = true, progress = 0.4f))
        assertEquals(DownloadStatus.NotSaved, downloadStatusOf(isDownloaded = false, isDownloading = false, progress = null))
    }

    @Test
    fun `download labels match the button`() {
        assertEquals("Save", downloadLabel(DownloadStatus.NotSaved))
        assertEquals("Saving", downloadLabel(DownloadStatus.Saving(null)))
        assertEquals("62%", downloadLabel(DownloadStatus.Saving(0.62f)))
        assertEquals("29%", downloadLabel(DownloadStatus.Saving(29 / 100f)))
        assertEquals("Saving, 29 percent", downloadDescription(DownloadStatus.Saving(29 / 100f)))
        assertEquals("Saved", downloadLabel(DownloadStatus.Saved))
    }
}
