package app.shadowkin.theatre

import android.os.Build
import android.os.SystemClock
import android.util.Log
import app.shadowkin.content.TheatreState
import app.shadowkin.core.FrameLog
import app.shadowkin.core.HandFrame
import app.shadowkin.core.Joint
import app.shadowkin.core.Shape
import app.shadowkin.core.ShapeClassifier
import app.shadowkin.core.ShapeTracker
import app.shadowkin.core.Side
import app.shadowkin.core.StaleHands
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.tracking.hand.HandTrackingData
import com.pico.spatial.tracking.hand.HandTrackingProvider

/**
 * Runs the show every frame: hands in, shadow out, shape recognised, creature released.
 * All scene work happens here on the ECS thread; the Compose panel only reads [state].
 */
class Director(root: Entity, private val state: TheatreState, private val provider: HandTrackingProvider) {
    private val theatre = Theatre(root)
    private val shadow = ShadowView(root, theatre)
    private val flock = Flock(root)
    private val ghost = GhostHand(root)
    private val classifier = ShapeClassifier()
    private val tracker = ShapeTracker()
    private val stale = StaleHands()
    private var demo: DemoHand? = null
    private var handless = 0f
    private var handCount = -1
    private var sinceFrameLog = 0f

    /** The emulator draws no hands of its own, so there the ghost shows what the tracker sees. */
    var showBones = Build.FINGERPRINT.contains("emulator")

    val panelPosition get() = theatre.panelPosition
    val panelYawDeg get() = theatre.panelYawDeg

    fun startDemo() {
        demo = DemoHand(theatre.handSpot)
        tracker.reset()
        state.demoRunning = true
    }

    fun releaseAll() {
        flock.clear()
        state.creatures = 0
    }

    fun tick(dt: Float) {
        val demoHand = demo
        val hands: List<HandFrame> = if (demoHand != null) {
            val frame = demoHand.update(dt)
            if (demoHand.finished) { demo = null; state.demoRunning = false }
            listOf(frame)
        } else {
            trackedHands()
        }
        handless = if (hands.isEmpty()) handless + dt else 0f
        if (hands.size != handCount) { handCount = hands.size; Log.i(TAG, "hands in view: $handCount") }
        record(hands, dt)

        // Either hand can make a shape; score each against the light reaching it and keep the best per shape.
        var best: FloatArray? = null
        val bestHand = arrayOfNulls<HandFrame>(Shape.entries.size)
        for (h in hands) {
            val s = classifier.scores(h, (h[Joint.WRIST] - theatre.lamp).normalized())
            val b = best ?: FloatArray(s.size).also { best = it }
            for (i in s.indices) if (s[i] >= b[i]) { b[i] = s[i]; bestHand[i] = h }
        }
        val confirmed = tracker.update(best, dt)
        val holding = tracker.candidate
        shadow.update(hands, tracker.progress, (holding ?: Shape.RABBIT).paper())
        ghost.show(if (demoHand != null || showBones) hands.firstOrNull() else null)

        if (confirmed != null) {
            val hand = bestHand[confirmed.ordinal]
            if (hand != null) release(confirmed, hand)
        }
        flock.update(dt)
        publish(hands.isNotEmpty(), holding)
    }

    private fun release(shape: Shape, hand: HandFrame) {
        // The swan's neck is the forearm; every other creature is cut from the hand alone.
        val cut = shadow.capture(hand, forearm = shape == Shape.SWAN)
        if (cut.triangleCount == 0) return // the shadow missed the paper: nothing to cut out
        val forward = hand[Joint.MIDDLE_PROXIMAL] - hand[Joint.WRIST]
        flock.spawn(shape, cut, shadow::onScreen, noseRight = (forward dot theatre.screen.right) >= 0f)
        Log.i(TAG, "released $shape (${cut.triangleCount} triangles)")
        if (shape !in state.discovered) state.discovered.add(shape)
        state.creatures = flock.size
        state.lastReleased = shape
    }

    /** Off by default. `adb shell setprop log.tag.ShadowkinFrames DEBUG` streams 10 frames/s for recording fixtures. */
    private fun record(hands: List<HandFrame>, dt: Float) {
        sinceFrameLog += dt
        if (sinceFrameLog < 0.1f || hands.isEmpty()) return
        sinceFrameLog = 0f
        if (Log.isLoggable(FRAMES, Log.DEBUG)) for (h in hands) Log.d(FRAMES, FrameLog.line(h))
    }

    private fun trackedHands(): List<HandFrame> {
        // The tracking service is outside our control: a hiccup there must not stop the show.
        val data: HandTrackingData = runCatching { provider.latestData }.getOrNull() ?: return emptyList()
        val now = SystemClock.uptimeMillis() // the SDK keeps its own timestamp internal
        return stale.filter(listOfNotNull(data.left?.toFrame(Side.LEFT, now), data.right?.toFrame(Side.RIGHT, now)))
    }

    private fun publish(handSeen: Boolean, holding: Shape?) {
        if (state.handSeen != handSeen) state.handSeen = handSeen
        if (state.holding != holding) state.holding = holding
        val p = (tracker.progress * 10).toInt() / 10f
        if (state.progress != p) state.progress = p
        val idle = handless > IDLE_HINT_SECONDS
        if (state.idle != idle) state.idle = idle
    }

    companion object {
        private const val TAG = "Shadowkin"
        private const val FRAMES = "ShadowkinFrames"
        private const val IDLE_HINT_SECONDS = 8f

        /** The director of the open stage, if any. Systems have no constructor arguments, so they find it here. */
        @Volatile
        var active: Director? = null
    }
}

/** The engine's per-frame tick, forwarded to the active [Director]. */
class TheatreSystem : System() {
    override fun update(context: SceneUpdateContext) {
        active()?.tick(context.deltaTime.coerceIn(0f, 0.1f))
    }

    private fun active() = Director.active

    companion object {
        private var registered = false

        fun ensureRegistered() {
            if (!registered) { register(TheatreSystem::class.java); registered = true }
        }
    }
}
