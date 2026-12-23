package dev.wearhub

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.sin

/** Opens the real app with made-up readings, uses every page, and saves pictures to build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h1300dp-xhdpi")
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun everyPage() {
        val hub = (rule.activity.application as WearApp).hub
        shot("today-empty")
        rule.onNodeWithText("Devices").performClick(); shot("devices")
        rule.onNodeWithText("Today").performClick()

        val today = LocalDate.now()
        val now = LocalDateTime.now()
        fun wave(m: Measure, day: LocalDate, every: Long, base: Int, swing: Int, shift: Double) =
            (0 until 24 * 60 / every).map { day.atStartOfDay().plusMinutes(it * every) }.filter { it <= now }
                .map { Sample(m, it, (base + swing * sin(it.hour / 3.8 + it.minute / 228.0 + shift)).toInt(), false) }
        for (back in 0L..24L) {
            val day = today.minusDays(back)
            hub.history.addSamples(Source.BAND, wave(Measure.HEART, day, 10, 72, 14, back.toDouble()).filterNot { it.time.hour == 9 })
            hub.history.addSamples(Source.RING, wave(Measure.HEART, day, 5, 70, 12, back + 0.4))
            hub.history.addSamples(Source.BAND, wave(Measure.OXYGEN, day, 60, 96, 2, 1.0) + wave(Measure.STRESS, day, 30, 38, 14, 2.0) +
                wave(Measure.BREATHING, day, 60, 14, 3, 0.5) + wave(Measure.MOOD, day, 10, 70, 14, 4.0) + wave(Measure.FATIGUE, day, 30, 40, 22, 5.0) +
                listOf(Sample(Measure.VITALITY, day.atStartOfDay(), 80 + (back % 3).toInt() * 5, false)))
            hub.history.addSamples(Source.RING, wave(Measure.HRV, day, 30, 58, 18, 3.0))
            hub.history.addSteps(Source.BAND, day, (4000 + 2500 * sin(back.toDouble())).toInt(), 3000)
            hub.history.addSteps(Source.RING, day, (3800 + 2400 * sin(back.toDouble())).toInt(), 2900)
            hub.history.addSleep(Source.BAND, BandReading.Sleep(day.minusDays(1).atTime(23, 20), day.atTime(6, 40), Duration.ofMinutes(400 - 5 * back)))
            hub.history.addSleep(Source.RING, BandReading.Sleep(day.minusDays(1).atTime(23, 30), day.atTime(6, 35), Duration.ofMinutes(390 - 5 * back)))
        }
        rule.runOnUiThread { hub.refreshHistory() }
        shot("today")

        rule.onNodeWithText("History").performClick(); shot("history-day-heart")
        rule.onNodeWithText("Week").performClick(); shot("history-week-heart")
        rule.onNodeWithText("Steps").performClick(); shot("history-week-steps")
        rule.onNodeWithText("Month").performClick(); shot("history-month-steps")
        rule.onNodeWithText("Sleep").performClick(); shot("history-month-sleep")
        rule.onNodeWithText("HRV").performClick(); shot("history-month-hrv")
        rule.onNodeWithText("Vitality index").performScrollTo().performClick(); shot("history-month-vitality")
    }

    private fun shot(name: String) {
        repeat(10) { Thread.sleep(60); rule.waitForIdle() } // readings load in the background
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
}
