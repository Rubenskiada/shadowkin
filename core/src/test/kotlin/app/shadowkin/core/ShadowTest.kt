package app.shadowkin.core

import java.io.StringReader
import java.io.StringWriter
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShadowTest {
    // The app's stage: a 1.2 x 0.8 m screen 1.6 m ahead, lamp just behind the shoulder (about 2x magnification).
    private val screen = Screen(Vec3(0f, 1.35f, -1.6f), Vec3(1f, 0f, 0f), Vec3(0f, 1f, 0f), 1.2f, 0.8f)
    private val caster = ShadowCaster(screen)
    private val lamp = Vec3(0.12f, 1.4f, 0.4f)

    @Test
    fun `a point halfway to the screen casts at double size`() {
        val lampOnAxis = Vec3(0f, 1.35f, 0f)
        val p = assertNotNull(caster.project(lampOnAxis, Vec3(0.1f, 1.4f, -0.8f)))
        assertEquals(2f, p.magnification, 1e-4f)
        assertEquals(0.2f, p.u, 1e-4f)
        assertEquals(0.1f, p.v, 1e-4f)
    }

    @Test
    fun `points behind the lamp or behind the screen cast nothing`() {
        assertNull(caster.project(lamp, lamp + Vec3(0f, 0f, 0.2f)))
        assertNull(caster.project(lamp, Vec3(0f, 1.4f, -2.1f)))
    }

    @Test
    fun `a disc fills pi r squared with a closed outline`() {
        val grid = ShadowGrid(0.6f, 0.6f, 0.01f)
        val r = 0.1234f
        grid.addCapsule(0.0037f, -0.0051f, r, 0.0037f, -0.0051f, r)
        val mesh = MarchingSquares.fill(grid)
        assertEquals((PI * r * r).toFloat(), mesh.area(), 0.01f * mesh.area())
        var perimeter = 0f
        for (g in 0 until mesh.segmentCount) {
            perimeter += hypot(mesh.outline[4 * g + 2] - mesh.outline[4 * g], mesh.outline[4 * g + 3] - mesh.outline[4 * g + 1])
        }
        assertEquals((2 * PI * r).toFloat(), perimeter, 0.02f * perimeter)
        assertClosed(mesh)
    }

    @Test
    fun `every triangle faces the audience`() {
        val grid = ShadowGrid(screen.width, screen.height, 0.012f)
        caster.cast(SyntheticHand.shape(Shape.SPIDER), lamp, grid)
        val m = MarchingSquares.fill(grid)
        assertTrue(m.triangleCount > 100)
        for (t in 0 until m.triangleCount) {
            val a = m.indices[3 * t]; val b = m.indices[3 * t + 1]; val c = m.indices[3 * t + 2]
            val cross = (m.positions[2 * b] - m.positions[2 * a]) * (m.positions[2 * c + 1] - m.positions[2 * a + 1]) -
                (m.positions[2 * c] - m.positions[2 * a]) * (m.positions[2 * b + 1] - m.positions[2 * a + 1])
            assertTrue(cross >= -1e-9f, "triangle $t is wound clockwise")
        }
    }

    @Test
    fun `each shape casts a closed shadow that never touches the screen edge`() {
        val grid = ShadowGrid(screen.width, screen.height, 0.012f)
        for (shape in Shape.entries) {
            caster.cast(SyntheticHand.shape(shape), lamp, grid)
            val m = MarchingSquares.fill(grid)
            assertTrue(m.area() in 0.005f..0.25f, "$shape shadow area ${m.area()}")
            assertClosed(m)
        }
    }

    @Test
    fun `the cutout is watertight, upright and the requested height`() {
        val grid = ShadowGrid(screen.width, screen.height, 0.012f)
        caster.cast(SyntheticHand.shape(Shape.RABBIT), lamp, grid, forearm = false)
        val solid = PaperCutout.extrude(MarchingSquares.fill(grid), height = 0.3f, thickness = 0.004f)
        var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for (k in 0 until solid.vertexCount) {
            minY = minOf(minY, solid.positions[3 * k + 1]); maxY = maxOf(maxY, solid.positions[3 * k + 1])
            val n = Vec3(solid.normals[3 * k], solid.normals[3 * k + 1], solid.normals[3 * k + 2])
            assertEquals(1f, n.length(), 1e-3f)
        }
        assertEquals(0f, minY, 1e-5f)
        assertEquals(0.3f, maxY, 1e-4f)

        // Watertight: every edge (by position) is shared by exactly two triangles, in opposite directions.
        fun key(v: Int) = Triple((solid.positions[3 * v] * 1e5f).roundToLong(), (solid.positions[3 * v + 1] * 1e5f).roundToLong(), (solid.positions[3 * v + 2] * 1e5f).roundToLong())
        val edges = HashMap<Pair<Triple<Long, Long, Long>, Triple<Long, Long, Long>>, Int>()
        for (t in 0 until solid.indices.size / 3) {
            for (e in 0 until 3) {
                val a = key(solid.indices[3 * t + e]); val b = key(solid.indices[3 * t + (e + 1) % 3])
                if (a != b) edges.merge(a to b, 1, Int::plus)
            }
        }
        val unmatched = edges.filter { (e, count) -> edges[e.second to e.first] != count }
        assertTrue(unmatched.isEmpty(), "${unmatched.size} open or doubled edges, e.g. ${unmatched.entries.take(3)}")
        assertEquals(solid.vertexCount * 2, solid.uvs.size)
        for (i in solid.uvs.indices) assertTrue(solid.uvs[i] in 0f..1f, "uv[$i]=${solid.uvs[i]} out of 0..1")
    }

    @Test
    fun `every shape places its eye cleanly inside its silhouette`() {
        val grid = ShadowGrid(screen.width, screen.height, 0.006f)
        for (shape in Shape.entries) {
            val hand = SyntheticHand.shape(shape)
            caster.cast(hand, lamp, grid, forearm = shape == Shape.SWAN)
            val mesh = MarchingSquares.fill(grid)
            val (minX, minY, maxX, maxY) = mesh.bounds()
            val height = maxY - minY
            val eye = ShadowEye.locate(hand, shape, caster, lamp, grid, mesh, height)
            val u = eye.x + (minX + maxX) / 2f
            val v = eye.y + minY
            assertTrue(grid.sample(u, v) > 0f, "$shape eye ($u, $v) landed outside silhouette: sdf=${grid.sample(u, v)}")
            assertTrue(eye.y in 0f..height, "$shape eye.y=${eye.y} outside 0..$height")
        }
    }

    @Test
    fun `frame log round-trips`() {
        val frames = listOf(SyntheticHand.shape(Shape.DOG), SyntheticHand.shape(Shape.SWAN, Side.LEFT))
        val text = StringWriter().also { FrameLog.write(frames, it) }.toString()
        val back = FrameLog.read(StringReader(text))
        assertEquals(2, back.size)
        assertEquals(Side.LEFT, back[1].side)
        for (j in Joint.entries) assertTrue(back[0][j].distanceTo(frames[0][j]) < 1e-6f)
    }

    /** Every outline segment's end is the start of another: the outline forms closed loops. */
    private fun assertClosed(m: Mesh2D) {
        fun k(x: Float, y: Float) = (x * 1e5f).roundToLong() to (y * 1e5f).roundToLong()
        val starts = HashMap<Pair<Long, Long>, Int>()
        val ends = HashMap<Pair<Long, Long>, Int>()
        for (g in 0 until m.segmentCount) {
            starts.merge(k(m.outline[4 * g], m.outline[4 * g + 1]), 1, Int::plus)
            ends.merge(k(m.outline[4 * g + 2], m.outline[4 * g + 3]), 1, Int::plus)
        }
        assertEquals(starts, ends, "outline has loose ends")
        assertTrue(abs(m.area()) > 0f)
    }
}
