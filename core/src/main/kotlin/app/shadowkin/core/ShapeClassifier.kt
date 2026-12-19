package app.shadowkin.core

import kotlin.math.abs
import kotlin.math.min

/** The six one-hand shadow shapes Shadowkin knows offline. */
enum class Shape(val label: String, val recipe: String) {
    RABBIT("Rabbit", "Point two fingers up in a V and touch your thumb to your ring finger."),
    FOX("Fox", "Raise your index and little fingers; touch the other two to your thumb."),
    DOG("Dog", "Fingers forward, thumb up for an ear, drop your little finger for the jaw."),
    DUCK("Duck", "Fingers together and forward, thumb under them like a beak."),
    SWAN("Swan", "Raise your arm, bend your hand down, fingers together, thumb tucked under."),
    SPIDER("Spider", "Let your hand hang down and spread all your fingers like legs."),
}

/**
 * Scores every [Shape] from one hand frame, 0..1 each. Each shape is a fuzzy AND (the minimum)
 * of a few readable conditions, so a low score can always be traced to the weakest condition.
 *
 * Shapes split first by where the fingers point (up: rabbit, fox; level: dog, duck;
 * down: swan, spider), then by which fingers are out and where the thumb is.
 * Every shape needs the palm turned toward the light: an edge-on hand casts no readable shadow.
 */
class ShapeClassifier(private val t: Thresholds = Thresholds()) {

    /** Tunable limits. Each condition is a fuzzy ramp between two of these values. */
    data class Thresholds(
        val straightLo: Float = 0.70f, val straightHi: Float = 0.85f,
        // Curl and touch bounds fit the emulator's webcam tracker, which reads both looser (test fixture real/rabbit-emulator-webcam.txt).
        val curledHi: Float = 0.82f, val curledLo: Float = 0.74f,
        val togetherDeg: Float = 8f, val looseDeg: Float = 18f,
        val apartLoDeg: Float = 8f, val apartHiDeg: Float = 16f,
        val touchNear: Float = 0.45f, val touchFar: Float = 0.75f,
        val awayNear: Float = 0.60f, val awayFar: Float = 0.90f,
        val pointLo: Float = 0.30f, val pointHi: Float = 0.60f,
        val facingLo: Float = 0.30f, val facingHi: Float = 0.55f,
    )

    /** [lightDir] is the unit direction the light travels, lamp toward hand. */
    fun scores(frame: HandFrame, lightDir: Vec3): FloatArray = scores(HandFeatures.of(frame), lightDir)

    fun scores(h: HandFeatures, lightDir: Vec3): FloatArray {
        val facing = ramp(abs(h.palmNormal dot lightDir), t.facingLo, t.facingHi)
        val up = ramp(h.forward.y, t.pointLo, t.pointHi)
        val down = ramp(-h.forward.y, t.pointLo, t.pointHi)
        val level = ramp(abs(h.forward.y), 1f - t.pointLo, 1f - t.pointHi)

        fun ext(f: Finger) = ramp(h.straight(f), t.straightLo, t.straightHi)
        fun curled(f: Finger) = ramp(h.straight(f), t.curledHi, t.curledLo)
        fun together(i: Int) = ramp(h.spreads[i], t.looseDeg, t.togetherDeg)
        fun apart(i: Int) = ramp(h.spreads[i], t.apartLoDeg, t.apartHiDeg)
        fun touching(d: Float) = ramp(d, t.touchFar, t.touchNear)
        fun away(d: Float) = ramp(d, t.awayNear, t.awayFar)

        val allOut = minOf(ext(Finger.INDEX), ext(Finger.MIDDLE), ext(Finger.RING), ext(Finger.LITTLE))
        val closed = minOf(together(0), together(1), together(2))
        val beak = touching(min(h.thumbTo(Finger.INDEX), h.thumbTo(Finger.MIDDLE)))

        val s = FloatArray(Shape.entries.size)
        s[Shape.RABBIT.ordinal] = minOf(
            facing, up, ext(Finger.INDEX), ext(Finger.MIDDLE), curled(Finger.RING), curled(Finger.LITTLE),
            touching(min(h.thumbTo(Finger.RING), h.thumbTo(Finger.LITTLE))),
        )
        s[Shape.FOX.ordinal] = minOf(
            facing, up, ext(Finger.INDEX), curled(Finger.MIDDLE), curled(Finger.RING), ext(Finger.LITTLE),
            touching(min(h.thumbTo(Finger.MIDDLE), h.thumbTo(Finger.RING))),
        )
        s[Shape.DOG.ordinal] = minOf(
            facing, level, allOut, together(0), together(1), apart(2),
            away(h.thumbTo(Finger.INDEX)), ramp(h.thumbStraightness, 0.75f, 0.90f),
        )
        s[Shape.DUCK.ordinal] = minOf(facing, level, allOut, closed, beak)
        s[Shape.SWAN.ordinal] = minOf(facing, down, allOut, closed, beak)
        // Spider legs may bend, so "out" is looser here, and the fingers must fan wide.
        val legs = Finger.entries.minOf { ramp(h.straight(it), 0.55f, 0.70f) }
        val fanned = ramp((h.spreads[0] + h.spreads[1] + h.spreads[2]) / 3f, 10f, 16f)
        s[Shape.SPIDER.ordinal] = minOf(facing, down, legs, fanned, ramp(h.thumbTo(Finger.INDEX), 0.45f, 0.70f))
        return s
    }

    companion object {
        /** Index of the best score, or -1 when every score is 0. */
        fun best(scores: FloatArray): Int {
            var bi = -1
            var bs = 0f
            for (i in scores.indices) if (scores[i] > bs) { bs = scores[i]; bi = i }
            return bi
        }
    }
}
