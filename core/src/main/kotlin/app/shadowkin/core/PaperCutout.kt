package app.shadowkin.core

/** An indexed 3D triangle mesh: xyz positions, unit normals, counter-clockwise triangles. */
class Mesh3D(val positions: FloatArray, val normals: FloatArray, val indices: IntArray) {
    val vertexCount get() = positions.size / 3
}

/** Turns a flat shadow into a thin paper figure that can stand up and walk away. */
object PaperCutout {

    /**
     * Front face, back face and the cut edge of [shadow], scaled to [height] meters tall,
     * centered on x, standing on y = 0, and [thickness] deep around z = 0. The front faces +z.
     */
    fun extrude(shadow: Mesh2D, height: Float, thickness: Float): Mesh3D {
        require(shadow.vertexCount > 0) { "empty shadow" }
        val (minX, minY, maxX, maxY) = shadow.bounds()
        val s = height / (maxY - minY).coerceAtLeast(1e-4f)
        val cx = (minX + maxX) / 2f
        val half = thickness / 2f
        val v = shadow.vertexCount
        val sides = shadow.segmentCount
        val pos = FloatArray((2 * v + 4 * sides) * 3)
        val nrm = FloatArray(pos.size)
        val idx = IntArray(shadow.indices.size * 2 + sides * 6)

        fun put(vertex: Int, x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float) {
            pos[3 * vertex] = x; pos[3 * vertex + 1] = y; pos[3 * vertex + 2] = z
            nrm[3 * vertex] = nx; nrm[3 * vertex + 1] = ny; nrm[3 * vertex + 2] = nz
        }

        for (k in 0 until v) {
            val x = (shadow.positions[2 * k] - cx) * s
            val y = (shadow.positions[2 * k + 1] - minY) * s
            put(k, x, y, half, 0f, 0f, 1f)
            put(v + k, x, y, -half, 0f, 0f, -1f)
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
            put(base, x0, y0, half, out.x, out.y, 0f)
            put(base + 1, x0, y0, -half, out.x, out.y, 0f)
            put(base + 2, x1, y1, -half, out.x, out.y, 0f)
            put(base + 3, x1, y1, half, out.x, out.y, 0f)
            idx[w++] = base; idx[w++] = base + 1; idx[w++] = base + 2
            idx[w++] = base; idx[w++] = base + 2; idx[w++] = base + 3
        }
        return Mesh3D(pos, nrm, idx)
    }
}
