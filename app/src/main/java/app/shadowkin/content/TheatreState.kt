package app.shadowkin.content

import androidx.compose.runtime.getValue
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
    var progress by mutableStateOf(0f)
    var lastReleased by mutableStateOf<Shape?>(null)
    var creatures by mutableIntStateOf(0)
    var demoRunning by mutableStateOf(false)
    val discovered = mutableStateListOf<Shape>()

    enum class Tracking { WAITING, ON, NO_PERMISSION, UNAVAILABLE }
}
