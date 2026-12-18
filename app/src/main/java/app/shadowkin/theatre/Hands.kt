package app.shadowkin.theatre

import app.shadowkin.core.HandFrame
import app.shadowkin.core.Shape
import app.shadowkin.core.ShadowCaster
import app.shadowkin.core.Side
import app.shadowkin.core.SyntheticHand
import app.shadowkin.core.Vec3
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Vector3
import kotlin.math.sin

/**
 * A see-through hand made of the same capsules that cast the shadow. It shows the demo hand,
 * and in the emulator (which draws no hands) it shows what the tracker sees.
 */
class GhostHand(parent: Entity) {
    private val holder = Entity()
    private val ink = inkMaterial(color(0.75f, 0.88f, 1f), 0.38f)
    private val bones = ShadowCaster.bones.map { bone ->
        // One unit-tall capsule of radius 0.1, stretched along the bone each frame.
        val e = ModelEntity(MeshResource.createCapsule(1f, 0.1f), ink)
        holder.addChild(e)
        Triple(bone, e, (bone.ra + bone.rb))
    }

    init { parent.addChild(holder); holder.enabled = false }

    fun show(hand: HandFrame?) {
        if (hand == null) { holder.enabled = false; return }
        holder.enabled = true
        for ((bone, e, width) in bones) {
            val a = hand[bone.a]
            val b = hand[bone.b]
            val len = a.distanceTo(b)
            e.transform()
                .setPosition(Vec3.lerp(a, b, 0.5f).toVector3())
                .setQuaternion(rotationFromUp(b - a))
                .setScaleVector(Vector3(width * 5f, len + width, width * 5f))
        }
    }
}

/**
 * A scripted puppeteer that performs each shape in turn: open hand, form the shape, hold it until
 * it comes alive, relax. Lets anyone without hand tracking (or a webcam) see the whole experience.
 */
class DemoHand(private val center: Vec3, private val shapes: List<Shape> = Shape.entries) {
    private val open = SyntheticHand.build(SyntheticHand.openHand, Side.RIGHT, center - Vec3.UP * 0.09f, Vec3.UP, Vec3(0f, 0f, -1f))
    private var clock = 0f

    /** Whole performance length in seconds. */
    val duration get() = shapes.size * BEAT

    val finished get() = clock >= duration

    /** The shape being performed now. */
    val current: Shape get() = shapes[(clock / BEAT).toInt().coerceAtMost(shapes.size - 1)]

    fun update(dt: Float): HandFrame {
        clock += dt
        val t = clock % BEAT
        val target = SyntheticHand.shape(current, Side.RIGHT, center)
        // Form the shape, hold it long enough to be recognised, then relax back to an open hand.
        val k = when {
            t < FORM -> t / FORM
            t < FORM + HOLD -> 1f
            t < FORM + HOLD + RELAX -> 1f - (t - FORM - HOLD) / RELAX
            else -> 0f
        }
        val frame = SyntheticHand.lerp(open, target, k)
        // A slow sway keeps the hand alive, like a real one.
        val sway = Vec3(sin(clock * 1.3f) * 0.008f, sin(clock * 0.9f) * 0.006f, 0f)
        return HandFrame(frame.side, frame.joints.map { it + sway }, (clock * 1000).toLong())
    }

    private companion object {
        const val FORM = 0.8f
        const val HOLD = 1.9f
        const val RELAX = 0.6f
        const val BEAT = FORM + HOLD + RELAX + 0.9f
    }
}
