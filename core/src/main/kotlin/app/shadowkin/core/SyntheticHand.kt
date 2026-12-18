package app.shadowkin.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import java.util.Random

/**
 * Builds plausible 26-joint hands from a puppeteer's description. Used by the tests, and by the
 * app's demo hand, which shows judges without a webcam (or a headset) every shape.
 */
object SyntheticHand {

    sealed class Thumb {
        /** Thumb sticks out: [abductDeg] away from the fingers in the palm plane, [palmarDeg] toward the palm side. */
        data class Out(val abductDeg: Float = 50f, val palmarDeg: Float = 10f) : Thumb()

        /** Thumb tip pressed to the tip of [finger] (and [also], if given, between the two). [under] puts it on the palm side. */
        data class Touch(val finger: Finger, val also: Finger? = null, val under: Float = 0f) : Thumb()
    }

    /**
     * [curl] per finger: 0 straight, 1 fist. [splayDeg] per finger: extra fan angle, positive toward the thumb.
     */
    data class Pose(val curl: List<Float>, val splayDeg: List<Float>, val thumb: Thumb)

    /** The six offline shapes, each with the world direction the fingers point. Palms face the light (-Z). */
    val recipes: Map<Shape, Pair<Pose, Vec3>> = mapOf(
        Shape.RABBIT to (Pose(listOf(0.05f, 0.05f, 0.95f, 0.95f), listOf(8f, -10f, 0f, 0f), Thumb.Touch(Finger.RING)) to Vec3.UP),
        Shape.FOX to (Pose(listOf(0.05f, 0.95f, 0.95f, 0.05f), listOf(4f, 0f, 0f, -8f), Thumb.Touch(Finger.MIDDLE, Finger.RING)) to Vec3.UP),
        Shape.DOG to (Pose(listOf(0.05f, 0.05f, 0.05f, 0.05f), listOf(-4f, 0f, 4f, -24f), Thumb.Out(75f, 0f)) to Vec3(1f, 0f, 0f)),
        Shape.DUCK to (Pose(listOf(0.08f, 0.08f, 0.08f, 0.08f), listOf(-4f, 0f, 4f, 8f), Thumb.Touch(Finger.INDEX, under = 0.012f)) to Vec3(1f, 0f, 0f)),
        Shape.SWAN to (Pose(listOf(0.08f, 0.08f, 0.08f, 0.08f), listOf(-4f, 0f, 4f, 8f), Thumb.Touch(Finger.INDEX, under = 0.012f)) to Vec3.DOWN),
        Shape.SPIDER to (Pose(listOf(0.35f, 0.35f, 0.35f, 0.35f), listOf(18f, 6f, -6f, -18f), Thumb.Out(70f, 10f)) to Vec3.DOWN),
    )

    /** Relaxed open hand, fingers up, palm to the light: casts a plain hand shadow and matches no shape. */
    val openHand = Pose(listOf(0.1f, 0.1f, 0.1f, 0.1f), listOf(6f, 2f, -2f, -6f), Thumb.Out(45f, 10f))

    /** Where a hand is held for shadow play: arm's length ahead of the eyes, a little low. */
    val inFront = Vec3(0f, 1.35f, -0.45f)

    /** [shape]'s recipe with the middle of the hand at [center]. */
    fun shape(shape: Shape, side: Side = Side.RIGHT, center: Vec3 = inFront, palmFacing: Vec3 = Vec3(0f, 0f, -1f)): HandFrame {
        val (pose, pointing) = recipes.getValue(shape)
        return build(pose, side, center - pointing.normalized() * 0.09f, pointing, palmFacing)
    }

    /**
     * Places [pose] in the world: wrist at [wrist], fingers toward [pointing], palm toward [palmFacing].
     * [size] scales the whole hand (1 = adult, about 0.8 for a child).
     */
    fun build(pose: Pose, side: Side, wrist: Vec3, pointing: Vec3, palmFacing: Vec3, size: Float = 1f): HandFrame {
        val f = pointing.normalized()
        val n = (palmFacing - f * (palmFacing dot f)).normalized()
        val a = if (side == Side.RIGHT) f cross n else n cross f
        val local = localJoints(pose)
        return HandFrame(side, local.map { p -> wrist + f * (p.x * size) + a * (p.y * size) + n * (p.z * size) })
    }

    /** Same frame with Gaussian noise on every joint, like a webcam tracker's jitter. */
    fun jitter(frame: HandFrame, sigma: Float, random: Random): HandFrame {
        fun g() = (random.nextGaussian() * sigma).toFloat()
        return HandFrame(frame.side, frame.joints.map { it + Vec3(g(), g(), g()) }, frame.timeMs)
    }

    fun lerp(a: HandFrame, b: HandFrame, t: Float): HandFrame =
        HandFrame(b.side, a.joints.indices.map { Vec3.lerp(a.joints[it], b.joints[it], t) }, b.timeMs)

    // Local hand frame: x toward the fingers, y toward the index side, z toward the palm side. Meters.
    private val knuckle = listOf(Vec3(0.086f, 0.026f, 0f), Vec3(0.090f, 0.004f, 0f), Vec3(0.084f, -0.016f, 0f), Vec3(0.074f, -0.034f, 0f))
    private val metacarpal = listOf(Vec3(0.018f, 0.016f, 0f), Vec3(0.018f, 0.004f, 0f), Vec3(0.016f, -0.008f, 0f), Vec3(0.014f, -0.019f, 0f))
    private val phalanx = listOf(floatArrayOf(0.040f, 0.024f, 0.020f), floatArrayOf(0.045f, 0.028f, 0.021f), floatArrayOf(0.042f, 0.027f, 0.020f), floatArrayOf(0.032f, 0.020f, 0.018f))
    private val neutralFanDeg = floatArrayOf(6f, 0f, -6f, -12f)
    private val thumbBase = Vec3(0.020f, 0.022f, 0.012f)
    private val thumbLengths = floatArrayOf(0.042f, 0.032f, 0.027f)
    private val palmSide = Vec3(0f, 0f, 1f)

    private fun rad(deg: Float) = (deg * PI / 180.0).toFloat()

    private fun localJoints(pose: Pose): List<Vec3> {
        val out = MutableList(Joint.entries.size) { Vec3.ZERO }
        out[Joint.WRIST.ordinal] = Vec3.ZERO
        out[Joint.PALM.ordinal] = Vec3(0.045f, 0.004f, 0f)
        val tips = ArrayList<Vec3>(4)
        for (finger in Finger.entries) {
            val i = finger.ordinal
            val fan = rad(neutralFanDeg[i] + pose.splayDeg[i])
            val d0 = Vec3(cos(fan), sin(fan), 0f)
            val c = pose.curl[i].coerceIn(0f, 1f)
            // Rest flex of a few degrees plus the curl; joint limits roughly 80/100/65 degrees.
            val phi1 = rad(4f + 76f * c)
            val phi2 = phi1 + rad(5f + 95f * c)
            val phi3 = phi2 + rad(3f + 62f * c)
            fun seg(phi: Float) = d0 * cos(phi) + palmSide * sin(phi)
            val len = phalanx[i]
            val p = knuckle[i]
            val pip = p + seg(phi1) * len[0]
            val dip = pip + seg(phi2) * len[1]
            val tip = dip + seg(phi3) * len[2]
            val base = Joint.INDEX_METACARPAL.ordinal + i * 5
            out[base] = metacarpal[i]
            out[base + 1] = p
            out[base + 2] = pip
            out[base + 3] = dip
            out[base + 4] = tip
            tips += tip
        }
        val cmc = thumbBase
        out[Joint.THUMB_METACARPAL.ordinal] = cmc
        when (val t = pose.thumb) {
            is Thumb.Out -> {
                val ab = rad(t.abductDeg)
                val pa = rad(t.palmarDeg)
                val dir = Vec3(cos(ab) * cos(pa), sin(ab) * cos(pa), sin(pa))
                val mcp = cmc + dir * thumbLengths[0]
                val ip = mcp + dir * thumbLengths[1]
                out[Joint.THUMB_PROXIMAL.ordinal] = mcp
                out[Joint.THUMB_DISTAL.ordinal] = ip
                out[Joint.THUMB_TIP.ordinal] = ip + dir * thumbLengths[2]
            }
            is Thumb.Touch -> {
                val first = tips[t.finger.ordinal]
                val target = (t.also?.let { Vec3.lerp(first, tips[it.ordinal], 0.5f) } ?: first) + palmSide * t.under
                val natural = Vec3(cos(rad(45f)), sin(rad(45f)), 0f)
                val mcp = cmc + (natural + (target - cmc).normalized()).normalized() * thumbLengths[0]
                // Bow the last two bones outward a little, the way a real thumb bends to meet a fingertip.
                val ip = Vec3.lerp(mcp, target, 0.5f) + Vec3(0f, 0.006f, -0.004f)
                out[Joint.THUMB_PROXIMAL.ordinal] = mcp
                out[Joint.THUMB_DISTAL.ordinal] = ip
                out[Joint.THUMB_TIP.ordinal] = target
            }
        }
        return out
    }
}
