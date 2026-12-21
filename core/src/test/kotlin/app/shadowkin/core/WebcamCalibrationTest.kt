package app.shadowkin.core

import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Stress-tests all six shapes under realistic PICO Emulator webcam-tracker distortions
 * (looser curls, wider adjacent finger spread, looser thumb contacts, wrist tilt, and 6 mm jitter)
 * derived from the recorded real-webcam rabbit fixture, plus negative/confusion checks.
 */
class WebcamCalibrationTest {
    private val classifier = ShapeClassifier()
    private val light = Vec3(0f, 0f, -1f)

    @Test
    fun `all six shapes survive webcam-like looser curls, wrist tilt, and 6mm jitter with zero cross-fire`() {
        val rng = Random(2027)
        for (shape in Shape.entries) {
            val (basePose, basePointing) = SyntheticHand.recipes.getValue(shape)
            // Emulate webcam tracker biases: curled fingers read looser (~0.70 curl), spreads slightly looser.
            val webcamPose = SyntheticHand.Pose(
                curl = basePose.curl.map { c -> if (c > 0.7f) 0.72f else (c + 0.08f).coerceAtMost(0.45f) },
                splayDeg = basePose.splayDeg.map { s -> s * 1.05f },
                thumb = when (val th = basePose.thumb) {
                    is SyntheticHand.Thumb.Touch -> th.copy(under = th.under + 0.015f)
                    is SyntheticHand.Thumb.Out -> th
                },
            )
            // Tilt pointing direction slightly (~12 deg) as a natural human wrist does.
            val tiltedPointing = (basePointing + Vec3(0.12f, if (basePointing.y == 0f) 0.14f else 0f, 0.12f)).normalized()
            val tracker = ShapeTracker()
            val released = mutableListOf<Shape>()
            repeat(55) { i ->
                val raw = SyntheticHand.build(webcamPose, if (i % 2 == 0) Side.RIGHT else Side.RIGHT, SyntheticHand.inFront, tiltedPointing, light)
                val noisy = SyntheticHand.jitter(raw, 0.0055f, rng)
                tracker.update(classifier.scores(noisy, light), 1f / 30f)?.let { released += it }
            }
            assertEquals(listOf(shape), released, "$shape under webcam distortion released $released")
        }
    }

    @Test
    fun `negative hand poses (open hand, fist, pointing finger, thumbs-up) trigger no shape`() {
        val negatives = listOf(
            "open" to (SyntheticHand.openHand to Vec3.UP),
            "fist" to (SyntheticHand.Pose(listOf(0.95f, 0.95f, 0.95f, 0.95f), listOf(0f, 0f, 0f, 0f), SyntheticHand.Thumb.Touch(Finger.MIDDLE)) to Vec3.UP),
            "point" to (SyntheticHand.Pose(listOf(0.05f, 0.95f, 0.95f, 0.95f), listOf(0f, 0f, 0f, 0f), SyntheticHand.Thumb.Touch(Finger.MIDDLE)) to Vec3.UP),
            "thumbsUp" to (SyntheticHand.Pose(listOf(0.95f, 0.95f, 0.95f, 0.95f), listOf(0f, 0f, 0f, 0f), SyntheticHand.Thumb.Out(70f, 0f)) to Vec3(1f, 0f, 0f)),
        )
        for ((name, pair) in negatives) {
            val hand = SyntheticHand.build(pair.first, Side.RIGHT, SyntheticHand.inFront, pair.second, light)
            val scores = classifier.scores(hand, light)
            assertTrue(scores.all { it < 0.6f }, "negative pose '$name' scored ${scores.toList()}")
        }
    }

    @Test
    fun `real webcam rabbit maintains strong hold score margin over every other shape`() {
        val frames = javaClass.getResourceAsStream("/real/rabbit-emulator-webcam.txt")!!.reader().use(FrameLog::read)
        val lamp = Vec3(0.3f, 1.45f, 0.35f)
        var maxRabbit = 0f
        var maxOther = 0f
        for (f in frames) {
            val scores = classifier.scores(f, (f[Joint.WRIST] - lamp).normalized())
            maxRabbit = maxOf(maxRabbit, scores[Shape.RABBIT.ordinal])
            for (s in Shape.entries) {
                if (s != Shape.RABBIT) maxOther = maxOf(maxOther, scores[s.ordinal])
            }
        }
        assertTrue(maxRabbit >= 0.70f, "real rabbit peak score too low: $maxRabbit")
        assertTrue(maxOther < 0.35f, "another shape spiked during real rabbit: $maxOther")
    }
}
