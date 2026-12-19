package app.shadowkin.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShapeTrackerTest {
    private val dt = 1f / 60f

    private fun only(shape: Shape, score: Float = 0.9f) = FloatArray(Shape.entries.size).also { it[shape.ordinal] = score }

    private fun feed(tracker: ShapeTracker, scores: FloatArray?, seconds: Float): List<Shape> =
        (0 until (seconds / dt).toInt()).mapNotNull { tracker.update(scores, dt) }

    @Test
    fun `a hand whose joints stop changing is dropped as stale`() {
        val stale = StaleHands(maxStillMs = 300)
        val hand = SyntheticHand.shape(Shape.RABBIT)
        fun at(ms: Long, h: HandFrame = hand) = listOf(HandFrame(h.side, h.joints, ms))
        assertEquals(1, stale.filter(at(0)).size)
        assertEquals(1, stale.filter(at(200)).size)
        assertEquals(0, stale.filter(at(400)).size, "the same pose for 400 ms is a frozen, lost hand")
        assertEquals(1, stale.filter(at(500, SyntheticHand.jitter(hand, 0.002f, java.util.Random(1)))).size)
    }

    @Test
    fun `holding a shape confirms it once`() {
        val tracker = ShapeTracker()
        assertEquals(listOf(Shape.RABBIT), feed(tracker, only(Shape.RABBIT), 3f))
    }

    @Test
    fun `the same shape fires again only after the hand lets go`() {
        val tracker = ShapeTracker()
        feed(tracker, only(Shape.FOX), 1.5f)
        feed(tracker, null, 1f)
        assertEquals(listOf(Shape.FOX), feed(tracker, only(Shape.FOX), 1.5f))
    }

    @Test
    fun `a short hold is not enough`() {
        val tracker = ShapeTracker()
        assertTrue(feed(tracker, only(Shape.DOG), 0.4f).isEmpty())
        assertTrue(tracker.progress in 0.01f..0.99f, "progress ${tracker.progress}")
    }

    @Test
    fun `a tracking dropout of a few frames does not restart the hold`() {
        val tracker = ShapeTracker()
        feed(tracker, only(Shape.DUCK), 0.5f)
        feed(tracker, null, 3 * dt)
        assertEquals(listOf(Shape.DUCK), feed(tracker, only(Shape.DUCK), 0.4f))
    }

    @Test
    fun `flickering between two shapes never confirms`() {
        val tracker = ShapeTracker()
        var fired: Shape? = null
        repeat(300) { k ->
            val s = if ((k / 3) % 2 == 0) only(Shape.SWAN, 0.75f) else only(Shape.SPIDER, 0.75f)
            fired = fired ?: tracker.update(s, dt)
        }
        assertNull(fired)
    }
}
