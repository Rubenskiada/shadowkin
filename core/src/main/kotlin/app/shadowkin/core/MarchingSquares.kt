package app.shadowkin.core

/**
 * A flat mesh in screen coordinates (meters): triangles filling the shadow, wound counter-clockwise
 * seen from the audience, plus the outline as directed segments with the shadow on their left.
 */
class Mesh2D(
    /** x, y pairs. */
    val positions: FloatArray,
    val indices: IntArray,
    /** x0, y0, x1, y1 per outline segment. */
    val outline: FloatArray,
) {
    val vertexCount get() = positions.size / 2
    val triangleCount get() = indices.size / 3
    val segmentCount get() = outline.size / 4

    /** minX, minY, maxX, maxY; all zero for an empty mesh. */
    fun bounds(): FloatArray {
        if (vertexCount == 0) return FloatArray(4)
        val b = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        for (k in 0 until vertexCount) {
            val x = positions[2 * k]; val y = positions[2 * k + 1]
            if (x < b[0]) b[0] = x; if (y < b[1]) b[1] = y
            if (x > b[2]) b[2] = x; if (y > b[3]) b[3] = y
        }
        return b
    }

    /** Total filled area in square meters. */
    fun area(): Float {
        var sum = 0f
        for (t in 0 until triangleCount) {
            val a = indices[3 * t]; val b = indices[3 * t + 1]; val c = indices[3 * t + 2]
            val ax = positions[2 * a]; val ay = positions[2 * a + 1]
            sum += ((positions[2 * b] - ax) * (positions[2 * c + 1] - ay) - (positions[2 * c] - ax) * (positions[2 * b + 1] - ay)) / 2f
        }
        return sum
    }
}

/**
 * Marching squares that fills, not just outlines: every cell contributes the part of itself that is
 * inside the iso level as a convex polygon (its corners and crossings lie on the cell's border),
 * so a triangle fan is always valid. Saddle cells join their two inside corners.
 * Vertices are shared between neighbouring cells, so the mesh has no cracks.
 */
object MarchingSquares {

    fun fill(grid: ShadowGrid, iso: Float = 0f): Mesh2D {
        val nx = grid.nx
        val ny = grid.ny
        val stride = nx + 1
        val values = grid.values
        val cornerIdx = IntArray(stride * (ny + 1)) { -1 }
        val hIdx = IntArray(nx * (ny + 1)) { -1 } // edge (i,j)-(i+1,j)
        val vIdx = IntArray(stride * ny) { -1 } // edge (i,j)-(i,j+1)
        val pos = FloatBuf()
        val tri = IntBuf()
        val seg = FloatBuf()

        fun corner(i: Int, j: Int): Int {
            val k = j * stride + i
            if (cornerIdx[k] < 0) { cornerIdx[k] = pos.size / 2; pos.add(grid.u(i)); pos.add(grid.v(j)) }
            return cornerIdx[k]
        }

        fun crossing(fa: Float, fb: Float) = ((iso - fa) / (fb - fa)).coerceIn(0f, 1f)

        fun hPoint(i: Int, j: Int): Int {
            val k = j * nx + i
            if (hIdx[k] < 0) {
                val t = crossing(values[j * stride + i], values[j * stride + i + 1])
                hIdx[k] = pos.size / 2; pos.add(grid.u(i) + t * grid.cell); pos.add(grid.v(j))
            }
            return hIdx[k]
        }

        fun vPoint(i: Int, j: Int): Int {
            val k = j * stride + i
            if (vIdx[k] < 0) {
                val t = crossing(values[j * stride + i], values[(j + 1) * stride + i])
                vIdx[k] = pos.size / 2; pos.add(grid.u(i)); pos.add(grid.v(j) + t * grid.cell)
            }
            return vIdx[k]
        }

        val poly = IntArray(8)
        val isExit = BooleanArray(8)
        val inside = BooleanArray(4)
        for (j in 0 until ny) for (i in 0 until nx) {
            // Corners counter-clockwise: bottom-left, bottom-right, top-right, top-left.
            inside[0] = values[j * stride + i] >= iso
            inside[1] = values[j * stride + i + 1] >= iso
            inside[2] = values[(j + 1) * stride + i + 1] >= iso
            inside[3] = values[(j + 1) * stride + i] >= iso
            if (!inside[0] && !inside[1] && !inside[2] && !inside[3]) continue
            var n = 0
            for (c in 0 until 4) {
                val next = (c + 1) % 4
                if (inside[c]) {
                    poly[n] = when (c) { 0 -> corner(i, j); 1 -> corner(i + 1, j); 2 -> corner(i + 1, j + 1); else -> corner(i, j + 1) }
                    isExit[n++] = false
                }
                if (inside[c] != inside[next]) {
                    poly[n] = when (c) { 0 -> hPoint(i, j); 1 -> vPoint(i + 1, j); 2 -> hPoint(i, j + 1); else -> vPoint(i, j) }
                    isExit[n++] = inside[c]
                }
            }
            for (m in 1 until n - 1) { tri.add(poly[0]); tri.add(poly[m]); tri.add(poly[m + 1]) }
            // Leaving the shadow at one crossing and re-entering at the next one cuts the cell: that is outline.
            for (m in 0 until n) if (isExit[m]) {
                val a = poly[m]
                val b = poly[(m + 1) % n]
                seg.add(pos[2 * a]); seg.add(pos[2 * a + 1]); seg.add(pos[2 * b]); seg.add(pos[2 * b + 1])
            }
        }
        return Mesh2D(pos.toArray(), tri.toArray(), seg.toArray())
    }

    private class FloatBuf {
        private var a = FloatArray(1024)
        var size = 0; private set
        fun add(x: Float) { if (size == a.size) a = a.copyOf(size * 2); a[size++] = x }
        operator fun get(i: Int) = a[i]
        fun toArray() = a.copyOf(size)
    }

    private class IntBuf {
        private var a = IntArray(1024)
        var size = 0; private set
        fun add(x: Int) { if (size == a.size) a = a.copyOf(size * 2); a[size++] = x }
        fun toArray() = a.copyOf(size)
    }
}
