package app.shadowkin.content

import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.shadowkin.core.Shape
import app.shadowkin.theatre.Director
import app.shadowkin.theatre.TheatreSystem
import app.shadowkin.theatre.transform
import app.shadowkin.theatre.toVector3
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.tracking.DataProvider
import com.pico.spatial.tracking.hand.HandTrackingProvider
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView

private const val HAND_TRACKING = "com.picovr.permission.HAND_TRACKING"
private const val PANEL = "theatre_panel"

/** The whole experience: the theatre scene plus a small panel beside the screen. */
@Composable
fun TheatreStage() {
    val context = LocalContext.current
    val state = remember { TheatreState() }
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, HAND_TRACKING) == PackageManager.PERMISSION_GRANTED)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        if (!ok) state.tracking = TheatreState.Tracking.NO_PERMISSION
    }
    LaunchedEffect(Unit) { if (!granted) ask.launch(HAND_TRACKING) }

    val provider = remember { HandTrackingProvider() }
    DisposableEffect(granted) {
        if (granted) {
            val result = provider.start()
            Log.i("Shadowkin", "hand tracking start: $result, support: ${provider.supportState}")
            state.tracking = if (result == DataProvider.StartResult.SUCCESS) TheatreState.Tracking.ON else TheatreState.Tracking.UNAVAILABLE
        }
        onDispose { provider.stop() }
    }
    DisposableEffect(Unit) { onDispose { Director.active = null } }

    SpatialView(
        initial = { content, attachments ->
            val root = Entity()
            content.addEntity(root)
            val director = Director(root, state, provider)
            Director.active = director
            TheatreSystem.ensureRegistered()
            attachments.entity(id = PANEL)?.apply {
                transform().setPosition(director.panelPosition.toVector3()).setEulerAngles(EulerAngles(0f, director.panelYawDeg, 0f))
                content.addEntity(this)
            }
        },
        attachments = {
            AttachmentPanel(id = PANEL) {
                TheatrePanel(state, onShowMe = { Director.active?.startDemo() }, onRelease = { Director.active?.releaseAll() })
            }
        },
    )
}

@Composable
private fun TheatrePanel(state: TheatreState, onShowMe: () -> Unit, onRelease: () -> Unit) {
    Box(
        Modifier
            .width(560.dp)
            .clip(RoundedCornerShape(36.dp))
            .background(Color(0xE61B1622)) // dark on purpose: the platform glass renders light here and the text needs contrast
            .padding(32.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Shadowkin", color = Color(0xFFFFE2B0), style = PicoTheme.typography.headlineLarge)
            Text("Make a shadow. Meet a friend.", color = Color(0xFFD9CCE6), style = PicoTheme.typography.bodyLarge)
            Text(statusLine(state), color = Color.White, style = PicoTheme.typography.titleMedium)

            Text("Shadows found: ${state.discovered.size} of ${Shape.entries.size}", color = Color(0xFFD9CCE6), style = PicoTheme.typography.bodyMedium)
            for (row in Shape.entries.chunked(3)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (shape in row) ShapeChip(shape, found = shape in state.discovered, holding = state.holding == shape)
                }
            }
            nextHint(state)?.let { Text(it, color = Color(0xFFBFB3CC), style = PicoTheme.typography.bodyMedium) }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onShowMe) { Text(if (state.demoRunning) "Watching…" else "Show me") }
                if (state.creatures > 0) Button(onClick = onRelease) { Text("Let them rest") }
            }
        }
    }
}

@Composable
private fun ShapeChip(shape: Shape, found: Boolean, holding: Boolean) {
    val bg = when {
        holding -> Color(0xFFFFC46B)
        found -> Color(0xFF6E5A86)
        else -> Color(0x33FFFFFF)
    }
    Box(
        Modifier
            .width(152.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(if (found || holding) shape.label else "?  ${shape.label}", color = if (holding) Color(0xFF241A10) else Color.White, style = PicoTheme.typography.bodyMedium)
    }
}

private fun statusLine(s: TheatreState): String = when {
    s.demoRunning -> "Watch the hand, then try it yourself."
    s.tracking == TheatreState.Tracking.NO_PERMISSION -> "Hand tracking is off. Allow it in Settings, or press Show me."
    s.tracking == TheatreState.Tracking.UNAVAILABLE -> "No hand tracking here. Press Show me to watch."
    s.holding != null -> "${s.holding!!.label}… hold still"
    s.lastReleased != null && s.handSeen -> "A ${s.lastReleased!!.label.lowercase()} stepped out! Try another."
    s.handSeen -> "Shape your hand in the lamplight."
    s.idle -> "Raise a hand between the lamp and the screen, or press Show me."
    else -> "Raise a hand between the lamp and the screen."
}

/** The recipe for the first shape not found yet, so there is always a next thing to try. */
private fun nextHint(s: TheatreState): String? =
    Shape.entries.firstOrNull { it !in s.discovered }?.let { "Try the ${it.label.lowercase()}: ${it.recipe}" }
