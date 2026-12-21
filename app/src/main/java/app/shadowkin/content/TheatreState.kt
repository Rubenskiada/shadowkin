package app.shadowkin.content

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.shadowkin.core.Shape

/** What the panel shows. Written by the Director on the scene thread only when something changes. */
class TheatreState {
    var tracking by mutableStateOf(Tracking.WAITING)
    var handSeen by mutableStateOf(false)
    var idle by mutableStateOf(false)
    var holding by mutableStateOf<Shape?>(null)
    var imagining by mutableStateOf(false)
    var imagineEnabled by mutableStateOf(true)
    var progress by mutableFloatStateOf(0f)
    var lastReleased by mutableStateOf<Shape?>(null)
    var lastReleasedLabel by mutableStateOf<String?>(null)
    var creatures by mutableIntStateOf(0)
    var demoRunning by mutableStateOf(false)
    var previewShape by mutableStateOf<Shape?>(null)
    var nightMode by mutableStateOf(false)
    var muted by mutableStateOf(false)
    var interactionNote by mutableStateOf<String?>(null)
    val discovered = mutableStateListOf<Shape>()

    enum class Tracking { WAITING, ON, NO_PERMISSION, UNAVAILABLE }
}
