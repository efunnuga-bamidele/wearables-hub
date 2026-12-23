package dev.wearhub

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is always dark, so ask for light status icons whatever the phone's theme is
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        val app = application as WearApp
        setContent { WearTheme { Surface(Modifier.fillMaxSize()) { HubScreen(app.hub) } } }
    }
}

private val PAGES = listOf(
    "Today" to R.drawable.ic_layout_dashboard, "History" to R.drawable.ic_chart_column, "Devices" to R.drawable.ic_watch,
)

@Composable
private fun HubScreen(vm: Hub) {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var denied by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        denied = !ok
        if (ok) pending?.invoke()
        pending = null
    }
    fun withBluetooth(action: () -> Unit) {
        val granted = Build.VERSION.SDK_INT < 31 ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            action()
        } else {
            pending = action
            ask.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }
    }

    val pager = rememberPagerState { PAGES.size }
    val scope = rememberCoroutineScope()
    fun open(page: Int) { scope.launch { pager.animateScrollToPage(page) } }
    Backdrop()
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        HorizontalPager(pager, Modifier.weight(1f)) { page ->
            when (page) {
                0 -> TodayScreen(vm) { open(2) }
                1 -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) { HistoryCard(vm) }
                else -> DevicesScreen(vm, denied, ::withBluetooth)
            }
        }
        PageBar(pager.currentPage + pager.currentPageOffsetFraction, ::open)
    }
}

/** The marker slides with your finger as you swipe between pages. */
@Composable
private fun PageBar(position: Float, onPick: (Int) -> Unit) {
    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).panel(CircleShape).padding(4.dp),
    ) {
        val each = maxWidth / PAGES.size
        Box(
            Modifier.offset { IntOffset((each.toPx() * position).roundToInt(), 0) }
                .width(each).height(48.dp).clip(CircleShape).background(Ink.Signal),
        )
        Row(Modifier.selectableGroup()) {
            PAGES.forEachIndexed { i, (label, icon) ->
                val near = (1f - abs(position - i)).coerceIn(0f, 1f)
                Box(
                    Modifier.width(each).height(48.dp).clip(CircleShape)
                        .selectable(near > 0.5f, role = Role.Tab) { onPick(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    val ink = lerp(Ink.Mist, Ink.OnSignal, near)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Glyph(icon, ink, size = 18.dp)
                        Text(label, style = MaterialTheme.typography.labelLarge, color = ink)
                    }
                }
            }
        }
    }
}
