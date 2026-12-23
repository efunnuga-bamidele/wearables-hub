package dev.wearhub.bridge

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The same look as Wearables Hub: see its Theme.kt. */
object Ink {
    val Night = Color(0xFF0F1830)
    val Deck = Color(0xFF1D2947)
    val Rail = Color(0xFF2B3960)
    val Paper = Color(0xFFEEF1F8)
    val Mist = Color(0xFFA3AFCB)
    val Signal = Color(0xFFC3CEFF)
    val OnSignal = Color(0xFF10214F)
    val Alert = Color(0xFFFF9B8A)
    val Good = Color(0xFF4FD6A1)
}

private val Barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
)

private fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Barlow, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

@Composable
fun BridgeTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = Ink.Signal, onPrimary = Ink.OnSignal, background = Ink.Night, onBackground = Ink.Paper,
        surface = Ink.Night, onSurface = Ink.Paper, onSurfaceVariant = Ink.Mist,
        surfaceContainer = Ink.Deck, surfaceContainerHigh = Ink.Deck, surfaceContainerHighest = Ink.Deck,
        surfaceVariant = Ink.Rail, outline = Ink.Mist, outlineVariant = Ink.Rail, error = Ink.Alert,
    ),
    typography = Typography(
        headlineMedium = text(28, 34, FontWeight.SemiBold), titleLarge = text(22, 28, FontWeight.SemiBold),
        titleMedium = text(18, 24, FontWeight.SemiBold), bodyLarge = text(16, 24), bodyMedium = text(15, 22),
        bodySmall = text(13, 18), labelLarge = text(15, 20, FontWeight.Medium),
    ),
    shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp)),
    content = content,
)

private val PanelFill = Brush.verticalGradient(listOf(Color(0xFF243257), Color(0xFF1A2542)))
private val PanelEdge = Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color(0x0DFFFFFF)))

@Composable
fun Glyph(icon: Int, tint: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) =
    Icon(painterResource(icon), null, modifier.size(size), tint)

/** A panel with an icon, a title and one line saying how things stand. */
@Composable
fun Panel(icon: Int, tone: Color, title: String, state: String, content: @Composable ColumnScope.() -> Unit) {
    val shape = MaterialTheme.shapes.medium
    Column(
        Modifier.fillMaxWidth().clip(shape).background(PanelFill).border(1.dp, PanelEdge, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(tone.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Glyph(icon, tone, size = 24.dp)
            }
            Column {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(state, style = MaterialTheme.typography.bodySmall, color = tone)
            }
        }
        content()
    }
}
