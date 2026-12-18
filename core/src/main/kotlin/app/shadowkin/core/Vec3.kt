package app.shadowkin.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Minimal immutable 3D vector in meters. The app converts to and from the SDK's Vector3 at the edge. */
data class Vec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    operator fun unaryMinus() = Vec3(-x, -y, -z)
    infix fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun length() = sqrt(this dot this)
    fun distanceTo(o: Vec3) = (this - o).length()
    fun normalized(): Vec3 {
        val l = length()
        return if (l > 1e-9f) this * (1f / l) else ZERO
    }

    /** Rodrigues rotation of this vector around a unit [axis] by [radians]. */
    fun rotated(axis: Vec3, radians: Float): Vec3 {
        val c = cos(radians)
        val s = sin(radians)
        return this * c + (axis cross this) * s + axis * ((axis dot this) * (1f - c))
    }

    companion object {
        val ZERO = Vec3(0f, 0f, 0f)
        val UP = Vec3(0f, 1f, 0f)
        val DOWN = Vec3(0f, -1f, 0f)
        fun lerp(a: Vec3, b: Vec3, t: Float) = a + (b - a) * t
    }
}

/** Linear ramp: 0 at [from], 1 at [to], clamped. Works in both directions, so `ramp(x, hi, lo)` means "x is low". */
fun ramp(x: Float, from: Float, to: Float): Float {
    if (abs(to - from) < 1e-9f) return if (x >= to) 1f else 0f
    return ((x - from) / (to - from)).coerceIn(0f, 1f)
}

fun smoothstep(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
