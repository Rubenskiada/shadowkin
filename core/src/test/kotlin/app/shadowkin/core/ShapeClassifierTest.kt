package app.shadowkin.core

import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ShapeClassifierTest {
    private val classifier = ShapeClassifier()
    private val light = Vec3(0f, 0f, -1f)

    @Test
    fun `every recipe is recognised as itself with either hand`() {
        for (side in Side.entries) for (shape in Shape.entries) {
            val scores = classifier.scores(SyntheticHand.shape(shape, side), light)
            val best = ShapeClassifier.best(scores)
            assertEquals(shape.ordinal, best, "$side $shape scored ${scores.toList()}")
            assertTrue(scores[best] >= 0.8f, "$side $shape is too weak: ${scores[best]}")
        }
    }

    @Test
    fun `every recorded real webcam fixture releases its expected shape once`() {
        val lamp = Vec3(0.3f, 1.45f, 0.35f) // Theatre.lamp
        var tested = 0
        for (shape in Shape.entries) {
            val stream = javaClass.getResourceAsStream("/real/${shape.name.lowercase()}-emulator-webcam.txt") ?: continue
            val frames = stream.reader().use(FrameLog::read)
            val tracker = ShapeTracker()
            val released = frames.zipWithNext().mapNotNull { (a, b) ->
                tracker.update(classifier.scores(b, (b[Joint.WRIST] - lamp).normalized()), (b.timeMs - a.timeMs) / 1000f)
            }
            assertEquals(listOf(shape), released, "real fixture for $shape released $released")
            tested++
        }
        assertTrue(tested >= 1, "expected at least one real webcam fixture")
    }

    @Test
    fun `recipes survive webcam-like jitter`() {
        val random = Random(42)
        for (shape in Shape.entries) {
            val clean = SyntheticHand.shape(shape)
            val hits = (1..60).count {
                val scores = classifier.scores(SyntheticHand.jitter(clean, 0.003f, random), light)
                ShapeClassifier.best(scores) == shape.ordinal && scores[shape.ordinal] >= 0.6f
            }
            assertTrue(hits >= 54, "$shape held up in only $hits of 60 jittered frames")
        }
    }

    @Test
    fun `a relaxed open hand matches nothing`() {
        val open = SyntheticHand.build(SyntheticHand.openHand, Side.RIGHT, Vec3(0f, 1.26f, -0.45f), Vec3.UP, Vec3(0f, 0f, -1f))
        val scores = classifier.scores(open, light)
        assertTrue(scores.all { it < 0.5f }, "open hand scored ${scores.toList()}")
    }

    @Test
    fun `a hand edge-on to the lamp casts no readable shape`() {
        for (shape in Shape.entries) {
            val (pose, pointing) = SyntheticHand.recipes.getValue(shape)
            // Palm turned sideways: its normal is perpendicular to the light.
            val sideways = if (pointing.y == 0f) Vec3(0f, 1f, 0f) else Vec3(1f, 0f, 0f)
            val hand = SyntheticHand.build(pose, Side.RIGHT, Vec3(0f, 1.3f, -0.45f), pointing, sideways)
            val scores = classifier.scores(hand, light)
            assertTrue(scores.all { it < 0.2f }, "$shape edge-on scored ${scores.toList()}")
        }
    }

    @Test
    fun `a child's hand is recognised too`() {
        for (shape in Shape.entries) {
            val (pose, pointing) = SyntheticHand.recipes.getValue(shape)
            val hand = SyntheticHand.build(pose, Side.LEFT, Vec3(0.1f, 1.1f, -0.4f), pointing, Vec3(0f, 0f, 1f), size = 0.75f)
            assertEquals(shape.ordinal, ShapeClassifier.best(classifier.scores(hand, light)), "child $shape")
        }
    }

    @Test
    fun `features read straight and curled fingers`() {
        val rabbit = HandFeatures.of(SyntheticHand.shape(Shape.RABBIT))
        assertTrue(rabbit.straight(Finger.INDEX) > 0.95f)
        assertTrue(rabbit.straight(Finger.RING) < 0.55f)
        assertTrue(rabbit.spreads[0] > 15f, "rabbit ears spread ${rabbit.spreads[0]}")
        assertTrue(rabbit.thumbTo(Finger.RING) < 0.1f)
        assertTrue(rabbit.forward.y > 0.99f)
    }
}
