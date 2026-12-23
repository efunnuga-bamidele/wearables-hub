package dev.wearhub

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration
import java.time.LocalDate
import kotlin.math.sin

/** Opens the real app with made-up history, uses the charts, and saves pictures to build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h1500dp-xhdpi")
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun historyCharts() {
        val hub = (rule.activity.application as WearApp).hub
        val today = LocalDate.now()
        for (back in 0L..24L) {
            val day = today.minusDays(back)
            hub.history.addSamples(Source.BAND, (0 until 144).filter { it !in 50..58 }.map {
                Sample(Measure.HEART, day.atStartOfDay().plusMinutes(it * 10L), (72 + 14 * sin(it / 20.0 + back) + it % 5).toInt(), false)
            })
            hub.history.addSteps(Source.BAND, day, (4000 + 2500 * sin(back.toDouble())).toInt(), 3000)
            hub.history.addSteps(Source.RING, day, (3800 + 2400 * sin(back.toDouble())).toInt(), 2900)
            hub.history.addSleep(BandReading.Sleep(day.atTime(0, 5), day.atTime(7, 0), Duration.ofMinutes(400 - 5 * back)))
        }
        hub.history.addSamples(Source.RING, listOf(Sample(Measure.HEART, today.atTime(9, 24), 95, false)))

        rule.onNodeWithText("Week").performClick(); shot("week-heart")
        rule.onNodeWithText("Steps").performClick(); shot("week-steps")
        rule.onNodeWithText("Month").performClick(); shot("month-steps")
        rule.onAllNodesWithText("Sleep").onLast().performClick(); shot("month-sleep")
        rule.onNodeWithText("Day").performClick()
        rule.onAllNodesWithText("Heart rate").onLast().performClick(); shot("day-heart")
    }

    private fun shot(name: String) {
        repeat(10) { Thread.sleep(60); rule.waitForIdle() } // the charts load in the background
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
}
