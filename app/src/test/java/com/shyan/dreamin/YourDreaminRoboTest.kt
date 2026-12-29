package com.shyan.dreamin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.shyan.dreamin.data.model.*
import com.shyan.dreamin.ui.components.*
import com.shyan.dreamin.ui.screens.*
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class, qualifiers = "w432dp-h960dp-400dpi")
class YourDreaminRoboTest : RoboPictures() {
    private val did = mutableListOf<String>()
    private var state by mutableStateOf(YourDreaminState("Shyan", emptyList(), true, HomeLayout().hide(HomeSection.Trending).hide(HomeSection.RecentlyPlayed), 42, 403_000_000, System.currentTimeMillis() - 17L * 86_400_000))
    private val both = listOf(Need.Update("1.7"), Need.RunInBackground)
    private fun page(accent: Long = 0xFFFF5A4F, scale: Float = 1f) {
        checkNotNull(context); rule.mainClock.autoAdvance = false
        rule.setContent { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale), LocalBackupActions provides BackupActions({ did += "save" }, { did += "restore" })) {
            Box(Modifier.fillMaxSize().background(Color(0xFF07070A)).background(Brush.verticalGradient(0f to Color(0x77A81F1F), 0.3f to Color.Transparent))) {
                YourDreaminScreen(state, Color(accent), remember { LitHeader() }, true, 90.dp, { did += "back" }, { did += "name $it" }, { state = state.copy(isLightOn = state.isLightOn?.not()) }, { did += "home" }, { did += "downloads" })
            } } }
        frames(60)
    }
    private fun dialogShot(name: String) {
        val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()); looper.idle(); val w = org.robolectric.shadows.ShadowDialog.getLatestDialog()?.window ?: return shot(name)
        val v = w.decorView; val all = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); var r = -1
        android.view.PixelCopy.request(w, all, { r = it }, android.os.Handler(android.os.Looper.getMainLooper())); looper.idle(); check(r == 0)
        val o = java.io.ByteArrayOutputStream(); android.graphics.Bitmap.createScaledBitmap(all, 720, 720 * all.height / all.width, true).compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, o)
        android.util.Base64.encodeToString(o.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, p -> println("SHOT $name %03d ".format(i) + p) }
    }
    private fun text(t: String) = rule.onNodeWithText(t)

    @Test fun quiet() {
        page(); shot("p1_quiet"); text(java.time.LocalDate.now().minusDays(17).format(java.time.format.DateTimeFormatter.ofPattern("MMM d", java.util.Locale.ENGLISH))).assertExists(); text("403 MB").assertExists(); text("4 of 6 sections").assertExists()
        text("Moving light").performClick(); frames(40); assertEquals(false, state.isLightOn); text("Preload on mobile data").performClick(); frames(40); shot("p2_off")
        text("Your Home").performClick(); text("Downloads").performClick(); frames(5); assertEquals(listOf("home", "downloads"), did)
        rule.onNodeWithContentDescription("Back").performClick(); assertEquals("back", did.last())
    }
    @Test fun needsYou() { state = state.copy(needs = both); page(0xFF7DA2FF); shot("p3_needs"); text("Dreamin 1.7 is out").assertExists(); text("Your phone may stop the music").assertExists(); toEnd(); shot("p4_end") }
    @Test fun sound() { page(); text("Sound").performClick(); frames(80); dialogShot("p5_sound"); toEnd(); rule.onNodeWithContentDescription("Volume boost").performClick(); frames(30); dialogShot("p6_volume"); assertTrue(com.shyan.dreamin.service.AudioFxManager.uiState.value.isLoudnessNormalizationEnabled) }
    @Test fun backup() { page(); text("Backup").performClick(); frames(80); dialogShot("p7_backup"); text("Restore from a file").performClick(); frames(80); assertEquals(listOf("restore"), did); text("Restore from a file").assertDoesNotExist() }
    @Test fun news() { page(); toEnd(); text("What's new").performClick(); frames(80); dialogShot("p8_news") }
    @Test fun name() { page(); text("Shyan").performClick(); frames(40); dialogShot("p9_name") }
    @Test fun nothingYet() { state = YourDreaminState("", emptyList(), null, HomeLayout(), 0, 0, null); page(0xFFB39DFF); shot("q1_new"); text("Add your name").assertExists(); text("Moving light").assertDoesNotExist(); text("None yet").assertExists(); text("Not yet").assertExists() }
    @Test fun large() { state = state.copy(needs = both); page(scale = 1.8f); shot("q2_large"); toEnd(); shot("q3_large_end") }
    @Test @org.robolectric.annotation.Config(qualifiers = "w360dp-h640dp-320dpi") fun small() { state = state.copy(needs = both, name = "A very long name that goes on and on for ever"); page(scale = 1.3f); shot("q4_small"); toEnd(); rule.onNodeWithText("What's new").assertIsDisplayed(); shot("q5_small_end") }
}
