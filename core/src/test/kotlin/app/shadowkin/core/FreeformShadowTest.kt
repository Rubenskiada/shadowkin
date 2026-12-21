package app.shadowkin.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FreeformShadowTest {
    private val light = Vec3(0f, 0f, -1f)

    @Test
    fun `a relaxed open hand never triggers freeform imagine mode`() {
        val tracker = FreeformTracker()
        val open = SyntheticHand.build(SyntheticHand.openHand, Side.RIGHT, Vec3(0f, 1.3f, -0.45f), Vec3.UP, Vec3(0f, 0f, -1f))
        var fired: HandFrame? = null
        repeat(100) {
            fired = fired ?: tracker.update(listOf(open), namedHolding = false, lightDirFor = { light }, dt = 0.02f)
        }
        assertNull(fired, "open hand should not trigger freeform release")
    }

    @Test
    fun `holding an expressive custom pose steadily triggers freeform once`() {
        val tracker = FreeformTracker(holdSeconds = 1.0f)
        // A custom pose (curved claw / horned pose) that isn't a relaxed flat open hand.
        val customPose = SyntheticHand.Pose(
            curl = listOf(0.5f, 0.4f, 0.9f, 0.9f),
            splayDeg = listOf(12f, 4f, -4f, -12f),
            thumb = SyntheticHand.Thumb.Touch(Finger.MIDDLE),
        )
        val hand = SyntheticHand.build(customPose, Side.RIGHT, Vec3(0f, 1.3f, -0.45f), Vec3.UP, Vec3(0f, 0f, -1f))
        var count = 0
        repeat(120) {
            if (tracker.update(listOf(hand), namedHolding = false, lightDirFor = { light }, dt = 0.02f) != null) count++
        }
        assertEquals(1, count, "steady custom pose should release exactly once")
    }

    @Test
    fun `silhouette geometry yields distinct personas with valid colors and gaits`() {
        val wideGrid = ShadowGrid(0.8f, 0.8f, 0.01f)
        wideGrid.addCapsule(-0.24f, 0f, 0.05f, 0.24f, 0f, 0.05f)
        val widePersona = FreeformShadow.describe(MarchingSquares.fill(wideGrid), wideGrid)

        val tallGrid = ShadowGrid(0.8f, 0.8f, 0.01f)
        tallGrid.addCapsule(0f, -0.24f, 0.045f, 0f, 0.24f, 0.045f)
        val tallPersona = FreeformShadow.describe(MarchingSquares.fill(tallGrid), tallGrid)

        assertNotNull(widePersona.name)
        assertNotNull(tallPersona.name)
        assertTrue(widePersona.name != tallPersona.name, "wide (${widePersona.name}) and tall (${tallPersona.name}) should pick distinct personas")
        for (p in listOf(widePersona, tallPersona)) {
            assertTrue(p.red in 0f..1f && p.green in 0f..1f && p.blue in 0f..1f)
            assertTrue(p.gait.speed > 0f)
        }
    }
}
