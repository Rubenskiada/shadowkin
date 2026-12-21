package app.shadowkin.content

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.shadowkin.DIORAMA_WINDOW_ID
import app.shadowkin.core.Shape
import app.shadowkin.theatre.Director
import app.shadowkin.theatre.TheatreSystem
import app.shadowkin.theatre.toVector3
import app.shadowkin.theatre.transform
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.tracking.DataProvider
import com.pico.spatial.tracking.hand.HandTrackingProvider
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import kotlinx.coroutines.launch

private const val HAND_TRACKING = "com.picovr.permission.HAND_TRACKING"
private const val PANEL = "theatre_panel"
private const val ACTION_DEMO_CMD = "app.shadowkin.DEMO_CMD"

/** The whole experience: the theatre scene plus a small panel beside the screen. */
@Composable
fun TheatreStage() {
    val context = LocalContext.current
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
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
    DisposableEffect(Unit) {
        val receiver = if (Build.FINGERPRINT.contains("emulator")) {
            object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    val action = intent?.getStringExtra("action") ?: return
                    val d = Director.active ?: return
                    when (action) {
                        "demo" -> d.startDemo()
                        "night" -> d.setNightMode(intent.getBooleanExtra("on", true))
                        "preview" -> {
                            val name = intent.getStringExtra("shape") ?: "RABBIT"
                            runCatching { Shape.valueOf(name.uppercase()) }.getOrNull()?.let { d.previewShape(it) }
                        }
                        "clear" -> d.releaseAll()
                    }
                }
            }.also {
                ContextCompat.registerReceiver(context, it, IntentFilter(ACTION_DEMO_CMD), ContextCompat.RECEIVER_EXPORTED)
            }
        } else {
            null
        }
        onDispose {
            if (receiver != null) runCatching { context.unregisterReceiver(receiver) }
            Director.active?.close()
            Director.active = null
        }
    }

    SpatialView(
        initial = { content, attachments ->
            val root = Entity()
            content.addEntity(root)
            val director = Director(context, root, state, provider)
            Director.active = director
            TheatreSystem.ensureRegistered()
            attachments.entity(id = PANEL)?.apply {
                transform().setPosition(director.panelPosition.toVector3()).setEulerAngles(EulerAngles(0f, director.panelYawDeg, 0f))
                content.addEntity(this)
            }
        },
        attachments = {
            AttachmentPanel(id = PANEL) {
                TheatrePanel(
                    state = state,
                    onShowMe = { Director.active?.startDemo() },
                    onPreviewShape = { Director.active?.previewShape(it) },
                    onRelease = { Director.active?.releaseAll() },
                    onToggleNight = { Director.active?.toggleNightMode() },
                    onToggleImagine = { Director.active?.toggleImagine() },
                    onToggleMute = { Director.active?.toggleMute() },
                    onOpenSharedSpace = {
                        navigator.openWindowContainer(DIORAMA_WINDOW_ID)
                        scope.launch { navigator.closeStage() }
                    },
                )
            }
        },
    )
}

@Composable
private fun TheatrePanel(
    state: TheatreState,
    onShowMe: () -> Unit,
    onPreviewShape: (Shape) -> Unit,
    onRelease: () -> Unit,
    onToggleNight: () -> Unit,
    onToggleImagine: () -> Unit,
    onToggleMute: () -> Unit,
    onOpenSharedSpace: () -> Unit,
) {
    Box(
        Modifier
            .width(590.dp)
            .clip(RoundedCornerShape(36.dp))
            .background(Color(0xE81B1622)) // dark on purpose: the platform glass renders light here and the text needs contrast
            .padding(30.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Shadowkin", color = Color(0xFFFFE2B0), style = PicoTheme.typography.headlineLarge)
            Text("Make a shadow. Meet a friend.", color = Color(0xFFD9CCE6), style = PicoTheme.typography.bodyLarge)
            Text(statusLine(state), color = Color.White, style = PicoTheme.typography.titleMedium)

            Text(
                "Shadows found: ${state.discovered.size} of ${Shape.entries.size} · tap any to preview",
                color = Color(0xFFD9CCE6),
                style = PicoTheme.typography.bodyMedium,
            )
            for (row in Shape.entries.chunked(3)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (shape in row) {
                        val isHolding = state.holding == shape
                        ShapeChip(
                            shape = shape,
                            found = shape in state.discovered,
                            holding = isHolding,
                            previewing = state.previewShape == shape && state.demoRunning,
                            progress = if (isHolding) state.progress else 0f,
                            onClick = { onPreviewShape(shape) },
                        )
                    }
                }
            }
            nextHint(state)?.let { Text(it, color = Color(0xFFBFB3CC), style = PicoTheme.typography.bodyMedium) }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onShowMe) { Text(if (state.demoRunning) "Watching…" else "Show me") }
                Button(onClick = onToggleNight) { Text(if (state.nightMode) "Daylight" else "Night theatre") }
                Button(onClick = onOpenSharedSpace) { Text("Shared Space") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onToggleImagine) { Text(if (state.imagineEnabled) "Imagine: on" else "Imagine: off") }
                Button(onClick = onToggleMute) { Text(if (state.muted) "Sound off" else "Sound on") }
                if (state.creatures > 0) Button(onClick = onRelease) { Text("Let them rest") }
            }
        }
    }
}

@Composable
private fun ShapeChip(
    shape: Shape,
    found: Boolean,
    holding: Boolean,
    previewing: Boolean,
    progress: Float,
    onClick: () -> Unit,
) {
    val bg = when {
        holding -> Color(0xFFFFC46B)
        previewing -> Color(0xFF9373B8)
        found -> Color(0xFF6E5A86)
        else -> Color(0x33FFFFFF)
    }
    val fg = if (holding) Color(0xFF241A10) else Color.White
    Column(
        Modifier
            .width(168.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ShapeGlyph(shape, fg)
            Text(
                text = shape.label,
                color = if (found || holding || previewing) fg else Color(0xCCFFFFFF),
                style = PicoTheme.typography.bodyMedium,
            )
        }
        if (holding && progress > 0f) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0x33241A10)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .height(4.dp)
                        .background(Color(0xFF241A10)),
                )
            }
        }
    }
}

/** Crisp silhouette emblem drawn in Compose Canvas for instant visual recognition. */
@Composable
private fun ShapeGlyph(shape: Shape, tint: Color) {
    Canvas(Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val p = Path()
        when (shape) {
            Shape.RABBIT -> {
                p.moveTo(w * 0.34f, h * 0.92f)
                p.lineTo(w * 0.34f, h * 0.52f)
                p.lineTo(w * 0.24f, h * 0.12f)
                p.lineTo(w * 0.42f, h * 0.12f)
                p.lineTo(w * 0.48f, h * 0.46f)
                p.lineTo(w * 0.56f, h * 0.10f)
                p.lineTo(w * 0.72f, h * 0.14f)
                p.lineTo(w * 0.64f, h * 0.52f)
                p.lineTo(w * 0.78f, h * 0.64f)
                p.lineTo(w * 0.66f, h * 0.92f)
                p.close()
                drawPath(p, tint)
            }
            Shape.FOX -> {
                p.moveTo(w * 0.22f, h * 0.14f)
                p.lineTo(w * 0.42f, h * 0.42f)
                p.lineTo(w * 0.58f, h * 0.42f)
                p.lineTo(w * 0.78f, h * 0.14f)
                p.lineTo(w * 0.76f, h * 0.56f)
                p.lineTo(w * 0.50f, h * 0.92f)
                p.lineTo(w * 0.24f, h * 0.56f)
                p.close()
                drawPath(p, tint)
            }
            Shape.DOG -> {
                p.moveTo(w * 0.14f, h * 0.84f)
                p.lineTo(w * 0.18f, h * 0.38f)
                p.lineTo(w * 0.34f, h * 0.14f)
                p.lineTo(w * 0.44f, h * 0.38f)
                p.lineTo(w * 0.88f, h * 0.38f)
                p.lineTo(w * 0.88f, h * 0.56f)
                p.lineTo(w * 0.54f, h * 0.58f)
                p.lineTo(w * 0.82f, h * 0.74f)
                p.lineTo(w * 0.74f, h * 0.86f)
                p.close()
                drawPath(p, tint)
            }
            Shape.DUCK -> {
                p.moveTo(w * 0.14f, h * 0.82f)
                p.lineTo(w * 0.16f, h * 0.36f)
                p.lineTo(w * 0.46f, h * 0.24f)
                p.lineTo(w * 0.90f, h * 0.46f)
                p.lineTo(w * 0.86f, h * 0.60f)
                p.lineTo(w * 0.48f, h * 0.64f)
                p.lineTo(w * 0.42f, h * 0.82f)
                p.close()
                drawPath(p, tint)
            }
            Shape.SWAN -> {
                val stroke = Stroke(width = w * 0.18f, cap = StrokeCap.Round)
                p.moveTo(w * 0.24f, h * 0.86f)
                p.cubicTo(w * 0.34f, h * 0.52f, w * 0.38f, h * 0.18f, w * 0.62f, h * 0.22f)
                p.lineTo(w * 0.78f, h * 0.44f)
                drawPath(p, tint, style = stroke)
            }
            Shape.SPIDER -> {
                drawCircle(tint, radius = w * 0.20f, center = Offset(w * 0.50f, h * 0.40f))
                val leg = Stroke(width = w * 0.09f, cap = StrokeCap.Round)
                for (dx in floatArrayOf(-0.34f, -0.14f, 0.14f, 0.34f)) {
                    drawLine(tint, Offset(w * 0.50f, h * 0.44f), Offset(w * (0.50f + dx), h * 0.86f), strokeWidth = leg.width, cap = StrokeCap.Round)
                }
            }
        }
    }
}

private fun statusLine(s: TheatreState): String = when {
    s.demoRunning && s.previewShape != null -> "Previewing ${s.previewShape!!.label} — try it yourself!"
    s.demoRunning -> "Watch the hand, then try it yourself."
    s.tracking == TheatreState.Tracking.NO_PERMISSION -> "Hand tracking is off. Allow it in Settings, or press Show me."
    s.tracking == TheatreState.Tracking.UNAVAILABLE -> "No hand tracking here. Press Show me to watch."
    s.holding != null -> "${s.holding!!.label}… hold still"
    s.imagining -> "Imagining your shadow… hold still"
    s.interactionNote != null -> s.interactionNote!!
    s.lastReleasedLabel != null && s.handSeen -> "A ${s.lastReleasedLabel!!.lowercase()} stepped out! Pet it or try another."
    s.handSeen -> "Shape your hand in the lamplight."
    s.idle -> "Raise a hand between the lamp and the screen, or tap a shape."
    else -> "Raise a hand between the lamp and the screen."
}

/** The recipe for the first shape not found yet, so there is always a next thing to try. */
private fun nextHint(s: TheatreState): String? =
    Shape.entries.firstOrNull { it !in s.discovered }?.let { "Try the ${it.label.lowercase()}: ${it.recipe}" }
        ?: if (s.creatures > 0) "Tip: hold any custom shape to imagine it, or hold an open hand low to beckon a friend." else null
