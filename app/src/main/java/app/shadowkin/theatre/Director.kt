package app.shadowkin.theatre

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import app.shadowkin.content.ShadowkinGallery
import app.shadowkin.content.TheatreState
import app.shadowkin.core.FrameLog
import app.shadowkin.core.FreeformTracker
import app.shadowkin.core.Gait
import app.shadowkin.core.HandFrame
import app.shadowkin.core.HandInteract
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
 * Runs the show every frame: hands in, shadow out, shape (or freeform silhouette) recognised,
 * creature released, 3D spatial audio played, Night Theatre lit, and roaming creatures interactive.
 * All scene work happens here on the ECS thread; the Compose panel only reads [state].
 */
class Director(
    context: Context,
    root: Entity,
    private val state: TheatreState,
    private val provider: HandTrackingProvider,
) {
    private val textures = TheatreTextures()
    private val sound = SoundStage(context)
    private val theatre = Theatre(root, textures)
    private val shadow = ShadowView(root, theatre)
    private val flock = Flock(root, textures, sound, theatre.stageY)
    private val ghosts = listOf(GhostHand(root), GhostHand(root))
    private val classifier = ShapeClassifier()
    private val tracker = ShapeTracker()
    private val freeform = FreeformTracker()
    private val stale = StaleHands()
    private val interact = HandInteract()
    private var demo: DemoHand? = null
    private var handless = 0f
    private var handCount = -1
    private var sinceFrameLog = 0f
    private var lastHoldingAny = false
    private var noteTimer = 0f

    /** The emulator draws no hands of its own, so there the ghost shows what the tracker sees. */
    var showBones = Build.FINGERPRINT.contains("emulator")

    val panelPosition get() = theatre.panelPosition
    val panelYawDeg get() = theatre.panelYawDeg

    init {
        sound.startAmbience(theatre.lanternEntity)
        for (s in ShadowkinGallery.discovered) {
            if (s !in state.discovered) state.discovered.add(s)
        }
    }

    fun startDemo() {
        demo = DemoHand(theatre.handSpot)
        tracker.reset()
        freeform.reset()
        sound.stopHold()
        state.previewShape = null
        state.demoRunning = true
    }

    /** Demonstrates a single shape with the ghost hand so a user can learn it in 4 seconds. */
    fun previewShape(shape: Shape) {
        demo = DemoHand(theatre.handSpot, listOf(shape))
        tracker.reset()
        freeform.reset()
        sound.stopHold()
        state.previewShape = shape
        state.demoRunning = true
    }

    fun toggleNightMode() {
        val next = !theatre.nightMode
        theatre.nightMode = next
        state.nightMode = next
    }

    fun setNightMode(enabled: Boolean) {
        theatre.nightMode = enabled
        state.nightMode = enabled
    }

    fun toggleImagine() {
        val next = !state.imagineEnabled
        state.imagineEnabled = next
        if (!next) {
            freeform.reset()
            state.imagining = false
        }
    }

    fun toggleMute() {
        val next = !sound.muted
        sound.muted = next
        state.muted = next
    }

    fun releaseAll() {
        flock.clear()
        ShadowkinGallery.clearFriends()
        interact.reset()
        state.creatures = 0
        state.interactionNote = null
    }

    fun close() {
        sound.close()
    }

    fun tick(dt: Float) {
        val demoHand = demo
        val hands: List<HandFrame> = if (demoHand != null) {
            val frame = demoHand.update(dt)
            if (demoHand.finished) {
                demo = null
                state.demoRunning = false
                state.previewShape = null
            }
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

        // Freeform "Imagine" mode: if no named shape is held, holding any expressive silhouette steadily brings it to life.
        val freeformHand = if (demoHand == null && state.imagineEnabled) {
            freeform.update(
                hands = hands,
                namedHolding = holding != null || confirmed != null,
                lightDirFor = { (it[Joint.WRIST] - theatre.lamp).normalized() },
                dt = dt,
            )
        } else {
            freeform.reset()
            null
        }
        val imaginingNow = holding == null && freeform.imagining
        val holdingAny = holding != null || imaginingNow
        if (holdingAny != lastHoldingAny) {
            if (holdingAny) sound.startHold(theatre.screenAudioEntity) else sound.stopHold()
            lastHoldingAny = holdingAny
        }

        val warmth = if (holding != null) tracker.progress else if (imaginingNow) freeform.progress else 0f
        val tint = holding?.paper() ?: IMAGINE_TINT
        shadow.update(hands, warmth, tint)
        val showGhost = demoHand != null || showBones
        for (i in ghosts.indices) ghosts[i].show(if (showGhost) hands.getOrNull(i) else null)

        if (confirmed != null) {
            val hand = bestHand[confirmed.ordinal]
            if (hand != null) release(confirmed, hand)
        } else if (freeformHand != null) {
            releaseFreeform(freeformHand)
        }

        // Let real hands pet, beckon, or playfully scatter creatures already roaming on the floor.
        if (demoHand == null && flock.size > 0) {
            handleInteractions(hands, holdingAny, dt)
        }

        if (noteTimer > 0f) {
            noteTimer = (noteTimer - dt).coerceAtLeast(0f)
            if (noteTimer == 0f) state.interactionNote = null
        }

        theatre.update(dt)
        flock.update(dt)
        publish(hands.isNotEmpty(), holding, imaginingNow, warmth)
    }

    private fun handleInteractions(hands: List<HandFrame>, holdingShadow: Boolean, dt: Float) {
        val actions = interact.update(hands, flock.roamers(), holdingShadow, dt)
        for (a in actions) {
            when (a) {
                is HandInteract.Action.Pet -> {
                    val label = flock.pet(a.creatureIndex) ?: continue
                    theatre.burstSparks(a.point, IMAGINE_TINT)
                    showNote("You petted the ${label.lowercase()}!")
                }
                is HandInteract.Action.Beckon -> {
                    val stageSpot = app.shadowkin.core.Vec3(
                        a.floorSpot.x.coerceIn(-0.56f, 0.56f),
                        theatre.stageY,
                        a.floorSpot.z.coerceIn(-1.42f, -0.96f),
                    )
                    val label = flock.beckon(a.creatureIndex, stageSpot) ?: continue
                    showNote("Calling the ${label.lowercase()} over…")
                }
                HandInteract.Action.WaveScatter -> {
                    if (flock.scatter()) showNote("The flock scattered playfully!")
                }
            }
        }
    }

    private fun showNote(text: String) {
        state.interactionNote = text
        noteTimer = 3.2f
    }

    private fun release(shape: Shape, hand: HandFrame) {
        // The swan's neck is the forearm; every other creature is cut from the hand alone.
        val captured = shadow.capture(hand, shape, forearm = shape == Shape.SWAN)
        if (captured.mesh.triangleCount == 0) return // the shadow missed the paper: nothing to cut out
        val forward = hand[Joint.MIDDLE_PROXIMAL] - hand[Joint.WRIST]
        val burstAt = flock.spawn(
            shape = shape,
            shadow = captured.mesh,
            eye = captured.eye,
            screenPoint = shadow::onScreen,
            noseRight = (forward dot theatre.screen.right) >= 0f,
        )
        theatre.burstSparks(burstAt, shape.paper())
        ShadowkinGallery.record(
            ShadowkinGallery.CapturedKin(
                label = shape.label,
                mesh = captured.mesh,
                eye = captured.eye,
                color = shape.paper(),
                gait = Gait.of(shape),
                twoEyes = shape == Shape.SPIDER,
                shape = shape,
            ),
        )
        Log.i(TAG, "released $shape (${captured.mesh.triangleCount} triangles)")
        if (shape !in state.discovered) state.discovered.add(shape)
        state.creatures = flock.size
        state.lastReleased = shape
        state.lastReleasedLabel = shape.label
    }

    private fun releaseFreeform(hand: HandFrame) {
        val captured = shadow.captureFreeform(hand)
        if (captured.mesh.triangleCount == 0) return
        val p = captured.persona
        val paperColor = color(p.red, p.green, p.blue)
        val forward = hand[Joint.MIDDLE_PROXIMAL] - hand[Joint.WRIST]
        val burstAt = flock.spawnCustom(
            label = p.name,
            shape = null,
            shadow = captured.mesh,
            eye = captured.eye,
            paperColor = paperColor,
            gait = p.gait,
            standingHeight = 0.28f,
            twoEyes = p.twoEyes,
            darkBody = false,
            screenPoint = shadow::onScreen,
            noseRight = (forward dot theatre.screen.right) >= 0f,
        )
        theatre.burstSparks(burstAt, paperColor)
        ShadowkinGallery.record(
            ShadowkinGallery.CapturedKin(
                label = p.name,
                mesh = captured.mesh,
                eye = captured.eye,
                color = paperColor,
                gait = p.gait,
                twoEyes = p.twoEyes,
                shape = null,
            ),
        )
        Log.i(TAG, "imagined ${p.name} (${captured.mesh.triangleCount} triangles)")
        state.creatures = flock.size
        state.lastReleased = null
        state.lastReleasedLabel = p.name
        showNote("You imagined a ${p.name}!")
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

    private fun publish(handSeen: Boolean, holding: Shape?, imagining: Boolean, warmth: Float) {
        if (state.handSeen != handSeen) state.handSeen = handSeen
        if (state.holding != holding) state.holding = holding
        if (state.imagining != imagining) state.imagining = imagining
        val p = (warmth * 20).toInt() / 20f
        if (state.progress != p) state.progress = p
        val idle = handless > IDLE_HINT_SECONDS
        if (state.idle != idle) state.idle = idle
    }

    companion object {
        private const val TAG = "Shadowkin"
        private const val FRAMES = "ShadowkinFrames"
        private const val IDLE_HINT_SECONDS = 8f
        private val IMAGINE_TINT = color(0.84f, 0.70f, 0.98f)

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
