package app.shadowkin.core

import kotlin.math.hypot

/** An indexed 3D triangle mesh: xyz positions, unit normals, uv0 coordinates, counter-clockwise triangles. */
class Mesh3D(
    val positions: FloatArray,
    val normals: FloatArray,
    val indices: IntArray,
    val uvs: FloatArray = FloatArray((positions.size / 3) * 2),
) {
    val vertexCount get() = positions.size / 3
}

/** Turns a flat shadow into a thin paper figure that can stand up and walk away. */
object PaperCutout {

    /**
     * Front face, back face and the cut edge of [shadow], scaled to [height] meters tall,
     * centered on x, standing on y = 0, and [thickness] deep around z = 0. The front faces +z.
     *
     * UVs map the front/back faces into u=[0.02, 0.82] (paper grain) and the extruded side rim
     * into u=[0.91, 0.98] (shaded cut edge), matching the two-zone cutout paper texture.
     */
    fun extrude(shadow: Mesh2D, height: Float, thickness: Float): Mesh3D {
        require(shadow.vertexCount > 0) { "empty shadow" }
        val (minX, minY, maxX, maxY) = shadow.bounds()
        val s = height / (maxY - minY).coerceAtLeast(1e-4f)
        val cx = (minX + maxX) / 2f
        val spanX = ((maxX - minX) * s).coerceAtLeast(1e-4f)
        val spanY = height.coerceAtLeast(1e-4f)
        val half = thickness / 2f
        val v = shadow.vertexCount
        val sides = shadow.segmentCount
        val totalVerts = 2 * v + 4 * sides
        val pos = FloatArray(totalVerts * 3)
        val nrm = FloatArray(pos.size)
        val uv = FloatArray(totalVerts * 2)
        val idx = IntArray(shadow.indices.size * 2 + sides * 6)

        fun put(vertex: Int, x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, tu: Float, tv: Float) {
            pos[3 * vertex] = x; pos[3 * vertex + 1] = y; pos[3 * vertex + 2] = z
            nrm[3 * vertex] = nx; nrm[3 * vertex + 1] = ny; nrm[3 * vertex + 2] = nz
            uv[2 * vertex] = tu; uv[2 * vertex + 1] = tv
        }

        for (k in 0 until v) {
            val x = (shadow.positions[2 * k] - cx) * s
            val y = (shadow.positions[2 * k + 1] - minY) * s
            val tu = 0.02f + ((x / spanX) + 0.5f).coerceIn(0f, 1f) * 0.80f
            val tv = (y / spanY).coerceIn(0f, 1f)
            put(k, x, y, half, 0f, 0f, 1f, tu, tv)
            put(v + k, x, y, -half, 0f, 0f, -1f, tu, tv)
        }
        var w = 0
        for (t in 0 until shadow.triangleCount) {
            val a = shadow.indices[3 * t]; val b = shadow.indices[3 * t + 1]; val c = shadow.indices[3 * t + 2]
            idx[w++] = a; idx[w++] = b; idx[w++] = c
            idx[w++] = v + a; idx[w++] = v + c; idx[w++] = v + b
        }
        // Each outline segment has the shadow on its left, so the outward normal is its right-hand side.
        for (g in 0 until sides) {
            val x0 = (shadow.outline[4 * g] - cx) * s; val y0 = (shadow.outline[4 * g + 1] - minY) * s
            val x1 = (shadow.outline[4 * g + 2] - cx) * s; val y1 = (shadow.outline[4 * g + 3] - minY) * s
            val out = Vec3(y1 - y0, x0 - x1, 0f).normalized()
            val base = 2 * v + 4 * g
            val v0 = (y0 / spanY).coerceIn(0f, 1f)
            val v1 = (y1 / spanY).coerceIn(0f, 1f)
            put(base, x0, y0, half, out.x, out.y, 0f, 0.91f, v0)
            put(base + 1, x0, y0, -half, out.x, out.y, 0f, 0.98f, v0)
            put(base + 2, x1, y1, -half, out.x, out.y, 0f, 0.98f, v1)
            put(base + 3, x1, y1, half, out.x, out.y, 0f, 0.91f, v1)
            idx[w++] = base; idx[w++] = base + 1; idx[w++] = base + 2
            idx[w++] = base; idx[w++] = base + 2; idx[w++] = base + 3
        }
        return Mesh3D(pos, nrm, idx, uv)
    }
}

/**
 * Finds where a creature's eye should sit on its extruded paper silhouette so it always lands
 * cleanly inside the head region on both synthetic and real webcam hands.
 */
object ShadowEye {
    /** Local (x, y) eye position on a creature cutout (in shadow-scaled meters, centered on x, y=0 at feet). */
    data class Placement(val x: Float, val y: Float)

    /** Anatomical head point on the 3D hand that projects onto the creature's cheek/head. */
    fun handAnchor(hand: HandFrame, shape: Shape): Vec3 = when (shape) {
        Shape.RABBIT, Shape.FOX ->
            Vec3.lerp(hand[Joint.PALM], hand[Joint.MIDDLE_PROXIMAL], 0.45f) +
                (hand[Joint.THUMB_PROXIMAL] - hand[Joint.PALM]) * 0.28f
        Shape.DOG, Shape.DUCK ->
            Vec3.lerp(hand[Joint.PALM], hand[Joint.INDEX_PROXIMAL], 0.42f)
        Shape.SWAN ->
            Vec3.lerp(hand[Joint.PALM], hand[Joint.INDEX_PROXIMAL], 0.35f)
        Shape.SPIDER ->
            hand[Joint.PALM]
    }

    /**
     * Projects [handAnchor] onto [grid], snaps to a deeply interior shadow point if needed, and
     * returns its local position on the cutout produced by [PaperCutout.extrude] at [height].
     */
    fun locate(
        hand: HandFrame,
        shape: Shape,
        caster: ShadowCaster,
        lamp: Vec3,
        grid: ShadowGrid,
        shadow: Mesh2D,
        height: Float,
    ): Placement {
        val (minX, minY, maxX, maxY) = shadow.bounds()
        val s = height / (maxY - minY).coerceAtLeast(1e-4f)
        val cx = (minX + maxX) / 2f
        val projected = caster.project(lamp, handAnchor(hand, shape))
        val targetU = projected?.u ?: cx
        val targetV = projected?.v ?: (minY + (maxY - minY) * 0.62f)

        var bestU = targetU
        var bestV = targetV
        if (grid.sample(targetU, targetV) < MIN_CLEARANCE) {
            var bestScore = Float.NEGATIVE_INFINITY
            for (j in 1 until grid.ny) {
                val gv = grid.v(j)
                for (i in 1 until grid.nx) {
                    val depth = grid[i, j]
                    if (depth <= 0f) continue
                    val gu = grid.u(i)
                    val dist = hypot(gu - targetU, gv - targetV)
                    val score = depth.coerceAtMost(0.035f) - dist * 0.45f
                    if (score > bestScore) {
                        bestScore = score
                        bestU = gu
                        bestV = gv
                    }
                }
            }
        }
        return Placement((bestU - cx) * s, (bestV - minY) * s)
    }

    private const val MIN_CLEARANCE = 0.014f
}
