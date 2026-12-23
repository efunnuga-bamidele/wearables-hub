package dev.wearhub

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The app's colours. Blue always means the band and amber always means the ring; the pair was checked
 * for colour-blind separation and contrast on [Deck]. Neither is used for buttons or text.
 */
object Ink {
    val Night = Color(0xFF0F1830) // the page
    val Deck = Color(0xFF1D2947) // panels
    val Rail = Color(0xFF2B3960) // tracks, grid lines and unselected controls
    val Paper = Color(0xFFEEF1F8) // text
    val Mist = Color(0xFFA3AFCB) // quieter text
    val Signal = Color(0xFFC3CEFF) // buttons, the selected choice and sleep
    val OnSignal = Color(0xFF10214F)
    val Alert = Color(0xFFFF9B8A)
    val Band = Color(0xFF4C8DF0)
    val Ring = Color(0xFFD08A1E)

    fun of(source: Source) = if (source == Source.BAND) Band else Ring
}

/** A colour and an icon for each kind of reading. They mark the kind; device colours stay blue and amber. */
object Tone {
    val Heart = Color(0xFFFF6B81)
    val Steps = Color(0xFF4FD6A1)
    val Sleep = Color(0xFFA99CFF)
    val Oxygen = Color(0xFF4CC3F0)
    val Stress = Color(0xFFF2A65A)
    val Hrv = Color(0xFFE283E0)
    val Breathing = Color(0xFF6FD6D0)
    val Mood = Color(0xFFFFD166)
    val Fatigue = Color(0xFF9DB0DA)
    val Vitality = Color(0xFFB6E36A)
}

val Measure.tone: Color
    get() = when (this) {
        Measure.HEART -> Tone.Heart
        Measure.OXYGEN -> Tone.Oxygen
        Measure.STRESS -> Tone.Stress
        Measure.HRV -> Tone.Hrv
        Measure.BREATHING -> Tone.Breathing
        Measure.MOOD -> Tone.Mood
        Measure.FATIGUE -> Tone.Fatigue
        Measure.VITALITY -> Tone.Vitality
    }

val Measure.icon: Int
    get() = when (this) {
        Measure.HEART -> R.drawable.ic_heart_pulse
        Measure.OXYGEN -> R.drawable.ic_droplets
        Measure.STRESS -> R.drawable.ic_gauge
        Measure.HRV -> R.drawable.ic_activity
        Measure.BREATHING -> R.drawable.ic_wind
        Measure.MOOD -> R.drawable.ic_smile
        Measure.FATIGUE -> R.drawable.ic_battery_medium
        Measure.VITALITY -> R.drawable.ic_zap
    }

val Source.icon: Int get() = if (this == Source.BAND) R.drawable.ic_watch else R.drawable.ic_circle_dot

private val Barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
)

/** Narrower figures for readings, so a large number fits beside its unit. */
private val Figures = FontFamily(Font(R.font.barlow_semicondensed_medium, FontWeight.Medium))

private fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Barlow, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

/** Figures of equal width, so a changing number doesn't shake. */
private fun figures(size: Int) = TextStyle(
    fontFamily = Figures, fontSize = size.sp, lineHeight = (size * 1.1f).sp, fontWeight = FontWeight.Medium,
    fontFeatureSettings = "tnum",
)

private val Type = Typography(
    displayLarge = figures(64),
    headlineSmall = figures(30),
    titleLarge = text(24, 30, FontWeight.SemiBold),
    titleMedium = text(18, 24, FontWeight.SemiBold),
    titleSmall = text(15, 20, FontWeight.Medium),
    bodyLarge = text(16, 24),
    bodyMedium = text(15, 22),
    bodySmall = text(13, 18),
    labelLarge = text(15, 20, FontWeight.Medium),
    labelMedium = text(13, 16, FontWeight.Medium),
    labelSmall = text(12, 16, FontWeight.Medium),
)

@Composable
fun WearTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = Ink.Signal, onPrimary = Ink.OnSignal,
        background = Ink.Night, onBackground = Ink.Paper,
        surface = Ink.Night, onSurface = Ink.Paper, onSurfaceVariant = Ink.Mist,
        surfaceContainer = Ink.Deck, surfaceContainerHigh = Ink.Deck, surfaceContainerHighest = Ink.Deck,
        surfaceVariant = Ink.Rail, outline = Ink.Mist, outlineVariant = Ink.Rail,
        secondaryContainer = Ink.Rail, onSecondaryContainer = Ink.Paper,
        error = Ink.Alert,
    ),
    typography = Type,
    shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp)),
    content = content,
)
