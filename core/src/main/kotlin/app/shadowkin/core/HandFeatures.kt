package app.shadowkin.core

import kotlin.math.PI
import kotlin.math.acos

/**
 * Pose features that do not depend on where the hand is, only on its shape and orientation.
 * Distances are divided by [scale] (wrist to middle knuckle, about 9 cm on an adult) so a child's
 * hand and an adult's hand give the same numbers.
 */
class HandFeatures(
    val scale: Float,
    /** World direction from the wrist toward the middle knuckle (where the fingers point). */
    val forward: Vec3,
    /** World direction across the knuckles toward the index finger. */
    val radial: Vec3,
    /** World direction out of the palm. */
    val palmNormal: Vec3,
    /** Per [Finger]: tip-to-knuckle distance over the finger's length. About 1 when straight, about 0.4 in a fist. */
    val straightness: FloatArray,
    val thumbStraightness: Float,
    /** Degrees between neighbouring fingers (knuckle to tip, in the palm plane): index-middle, middle-ring, ring-little. */
    val spreads: FloatArray,
    /** Per [Finger]: thumb tip to that finger's tip, in hand scales. */
    val thumbToTip: FloatArray,
) {
    fun straight(f: Finger) = straightness[f.ordinal]
    fun thumbTo(f: Finger) = thumbToTip[f.ordinal]

    companion object {
        fun of(h: HandFrame): HandFeatures {
            val wrist = h[Joint.WRIST]
            val scale = wrist.distanceTo(h[Joint.MIDDLE_PROXIMAL]).coerceAtLeast(0.02f)
            val forward = (h[Joint.MIDDLE_PROXIMAL] - wrist).normalized()
            val across = h[Joint.INDEX_PROXIMAL] - h[Joint.LITTLE_PROXIMAL]
            val radial = (across - forward * (across dot forward)).normalized()
            // Right hand: radial x forward points out of the palm; the left hand is mirrored.
            val palmNormal = if (h.side == Side.RIGHT) radial cross forward else forward cross radial

            val straightness = FloatArray(4) { i ->
                val f = Finger.entries[i]
                val chain = h[f.proximal].distanceTo(h[f.intermediate]) +
                    h[f.intermediate].distanceTo(h[f.distal]) + h[f.distal].distanceTo(h[f.tip])
                h[f.proximal].distanceTo(h[f.tip]) / chain.coerceAtLeast(1e-4f)
            }
            val thumbChain = h[Joint.THUMB_PROXIMAL].distanceTo(h[Joint.THUMB_DISTAL]) +
                h[Joint.THUMB_DISTAL].distanceTo(h[Joint.THUMB_TIP])
            val thumbStraightness = h[Joint.THUMB_PROXIMAL].distanceTo(h[Joint.THUMB_TIP]) / thumbChain.coerceAtLeast(1e-4f)

            // Knuckle to tip: a long baseline that tracker jitter barely moves. Only straight fingers' spreads are used.
            val dirs = Finger.entries.map { f ->
                val d = h[f.tip] - h[f.proximal]
                (d - palmNormal * (d dot palmNormal)).normalized()
            }
            val spreads = FloatArray(3) { i -> angleDeg(dirs[i], dirs[i + 1]) }
            val thumbTip = h[Joint.THUMB_TIP]
            val thumbToTip = FloatArray(4) { i -> thumbTip.distanceTo(h[Finger.entries[i].tip]) / scale }
            return HandFeatures(scale, forward, radial, palmNormal, straightness, thumbStraightness, spreads, thumbToTip)
        }

        private fun angleDeg(a: Vec3, b: Vec3): Float =
            (acos((a dot b).coerceIn(-1f, 1f)) * 180.0 / PI).toFloat()
    }
}
