package app.shadowkin.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CreatureTest {
    private val home = Vec3(0f, 0f, 0f)
    private val front = Vec3(0f, 0f, -1f)

    @Test
    fun `creatures roam in front of the audience and stay in range`() {
        for (shape in Shape.entries) {
            val w = Wander(Gait.of(shape), home, front, nearest = 0.7f, farthest = 1.8f, seed = shape.ordinal.toLong())
            var walked = false
            repeat(60 * 60) {
                w.update(1f / 60f)
                walked = walked || w.moving
                val r = w.position.distanceTo(home)
                // Straight walks between spots on the ring may cut a little inside it.
                assertTrue(r in 0.6f..1.81f, "$shape wandered to r=$r")
                assertTrue(w.position.z < 0.01f, "$shape went behind the audience: ${w.position}")
                assertEquals(0f, w.position.y)
                assertEquals(1f, w.heading.length(), 1e-3f)
            }
            assertTrue(walked, "$shape never moved")
        }
    }

    @Test
    fun `gaits keep feet on or above the floor`() {
        for (shape in Shape.entries) {
            val gait = Gait.of(shape)
            for (k in 0..200) {
                val pose = gait.pose(k / 37f, moving = k % 2 == 0)
                assertTrue(pose.lift >= 0f && pose.lift <= 0.15f, "$shape lift ${pose.lift}")
                assertTrue(pose.stretch in 0.8f..1.2f, "$shape stretch ${pose.stretch}")
            }
        }
    }
}
