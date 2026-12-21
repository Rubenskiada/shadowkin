package app.shadowkin.core

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** The paper screen: a flat rectangle in the world. [right] and [up] are unit vectors along its edges. */
class Screen(val center: Vec3, val right: Vec3, val up: Vec3, val width: Float, val height: Float) {
    /** Points out of the screen, toward the audience and the lamp. */
    val normal: Vec3 = (right cross up).normalized()
}

/** A shadow-casting capsule between two joints, radius tapering from [ra] to [rb] (meters). */
class Bone(val a: Joint, val b: Joint, val ra: Float, val rb: Float)

/**
 * Casts a hand's shadow from a point lamp onto the [screen], the way a real lamp would:
 * each bone's ends travel along the light ray to the screen and grow by the same factor.
 */
class ShadowCaster(val screen: Screen) {

    /** A lamp-to-screen projection of one point: screen coordinates in meters and the magnification. */
    data class Projected(val u: Float, val v: Float, val magnification: Float)

    /** Null when the point is not between the lamp and the screen. */
    fun project(lamp: Vec3, p: Vec3): Projected? {
        val n = screen.normal
        val d = p - lamp
        val denom = d dot n
        if (denom >= -1e-6f) return null
        val t = ((screen.center - lamp) dot n) / denom
        if (t < 1f) return null
        val hit = lamp + d * t - screen.center
        return Projected(hit dot screen.right, hit dot screen.up, t)
    }

    /**
     * Fills [grid] with the shadow of [hand] lit from [lamp]. With [forearm] the arm below the wrist
     * casts too, which is what turns a bent hand into a swan's neck.
     */
    fun cast(hand: HandFrame, lamp: Vec3, grid: ShadowGrid, forearm: Boolean = true) = cast(listOf(hand), lamp, grid, forearm)

    /** Both hands share one screen, so their shadows merge where they overlap. */
    fun cast(hands: List<HandFrame>, lamp: Vec3, grid: ShadowGrid, forearm: Boolean = true) {
        grid.clear()
        for (hand in hands) {
            for (bone in bones) addBone(lamp, hand[bone.a], hand[bone.b], bone.ra, bone.rb, grid)
            addBone(lamp, hand[Joint.PALM], hand[Joint.PALM], 0.032f, 0.032f, grid)
            if (forearm) {
                val wrist = hand[Joint.WRIST]
                addBone(lamp, wrist, wrist + forearmDirection(hand) * FOREARM_LENGTH, 0.027f, 0.036f, grid)
            }
        }
    }

    /**
     * Hand tracking gives no elbow, so guess one: below the wrist, toward the audience, and opposite
     * to where a level hand points. A hand pointing up or down keeps its arm straight below it.
     */
    fun forearmDirection(hand: HandFrame): Vec3 {
        val back = hand[Joint.WRIST] - hand[Joint.MIDDLE_PROXIMAL]
        val flatBack = Vec3(back.x, 0f, back.z).normalized()
        return (Vec3.DOWN * 0.8f + screen.normal * 0.4f + flatBack * 0.5f).normalized()
    }

    private fun addBone(lamp: Vec3, a: Vec3, b: Vec3, ra: Float, rb: Float, grid: ShadowGrid) {
        val pa = project(lamp, a) ?: return
        val pb = project(lamp, b) ?: return
        grid.addCapsule(pa.u, pa.v, ra * pa.magnification, pb.u, pb.v, rb * pb.magnification)
    }

    companion object {
        const val FOREARM_LENGTH = 0.26f

        /** Finger, thumb and palm capsules. Radii are a slim adult hand's, in meters. */
        val bones: List<Bone> = buildList {
            for (f in Finger.entries) {
                val w = if (f == Finger.LITTLE) 0.85f else 1f
                add(Bone(f.proximal, f.intermediate, 0.0105f * w, 0.0095f * w))
                add(Bone(f.intermediate, f.distal, 0.0095f * w, 0.0085f * w))
                add(Bone(f.distal, f.tip, 0.0085f * w, 0.0075f * w))
                add(Bone(Joint.WRIST, f.proximal, 0.024f, 0.013f))
            }
            add(Bone(Joint.INDEX_PROXIMAL, Joint.LITTLE_PROXIMAL, 0.013f, 0.012f))
            add(Bone(Joint.THUMB_METACARPAL, Joint.THUMB_PROXIMAL, 0.016f, 0.012f))
            add(Bone(Joint.THUMB_PROXIMAL, Joint.THUMB_DISTAL, 0.0115f, 0.0105f))
            add(Bone(Joint.THUMB_DISTAL, Joint.THUMB_TIP, 0.0105f, 0.009f))
            add(Bone(Joint.WRIST, Joint.THUMB_METACARPAL, 0.024f, 0.016f))
        }
    }
}

/**
 * A grid of samples over the screen holding "how far inside the shadow" each point is, in meters
 * (positive inside, negative outside). Marching squares turns it into a mesh.
 * Sample (i, j) sits at u = -width/2 + i*cell, v = -height/2 + j*cell.
 */
class ShadowGrid(val width: Float, val height: Float, val cell: Float, private val margin: Float = 0.02f) {
    val nx = ceil(width / cell).toInt()
    val ny = ceil(height / cell).toInt()
    val values = FloatArray((nx + 1) * (ny + 1))

    init { clear() }

    fun u(i: Int) = -width / 2f + i * cell
    fun v(j: Int) = -height / 2f + j * cell
    operator fun get(i: Int, j: Int) = values[j * (nx + 1) + i]

    fun clear() = values.fill(OUTSIDE)

    /**
     * Union of a tapered capsule from (u0, v0, r0) to (u1, v1, r1). Only samples near it are touched.
     * The outermost ring of samples stays outside, so a shadow clipped by the screen edge is still a closed shape.
     */
    fun addCapsule(u0: Float, v0: Float, r0: Float, u1: Float, v1: Float, r1: Float) {
        val reach = max(r0, r1) + margin
        val iMin = max(1, floor((min(u0, u1) - reach + width / 2f) / cell).toInt())
        val iMax = min(nx - 1, ceil((max(u0, u1) + reach + width / 2f) / cell).toInt())
        val jMin = max(1, floor((min(v0, v1) - reach + height / 2f) / cell).toInt())
        val jMax = min(ny - 1, ceil((max(v0, v1) + reach + height / 2f) / cell).toInt())
        val du = u1 - u0
        val dv = v1 - v0
        val len2 = du * du + dv * dv
        for (j in jMin..jMax) {
            val pv = v(j)
            for (i in iMin..iMax) {
                val pu = u(i)
                val s = if (len2 < 1e-12f) 0f else (((pu - u0) * du + (pv - v0) * dv) / len2).coerceIn(0f, 1f)
                val cu = u0 + du * s - pu
                val cv = v0 + dv * s - pv
                val inside = (r0 + (r1 - r0) * s) - sqrt(cu * cu + cv * cv)
                val k = j * (nx + 1) + i
                if (inside > values[k]) values[k] = inside
            }
        }
    }

    /** Fraction of the screen in shadow; a quick way to tell "no hand" from "hand". */
    fun coverage(): Float = values.count { it >= 0f }.toFloat() / values.size

    /** Bilinear sample of signed inside-distance (meters; positive inside the shadow). */
    fun sample(u: Float, v: Float): Float {
        val fi = (u + width / 2f) / cell
        val fj = (v + height / 2f) / cell
        if (fi < 0f || fi > nx || fj < 0f || fj > ny) return OUTSIDE
        val i0 = floor(fi).toInt().coerceIn(0, nx - 1)
        val j0 = floor(fj).toInt().coerceIn(0, ny - 1)
        val tx = (fi - i0).coerceIn(0f, 1f)
        val ty = (fj - j0).coerceIn(0f, 1f)
        val a = this[i0, j0] * (1f - tx) + this[i0 + 1, j0] * tx
        val b = this[i0, j0 + 1] * (1f - tx) + this[i0 + 1, j0 + 1] * tx
        return a * (1f - ty) + b * ty
    }

    companion object {
        const val OUTSIDE = -1f
    }
}
