package app.shadowkin.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** How a species moves. Speeds in m/s, sizes in meters. */
data class Gait(
    val speed: Float,
    val stepsPerSecond: Float,
    val lift: Float,
    val rockDeg: Float,
    val kind: Kind,
    val restSeconds: ClosedFloatingPointRange<Float>,
) {
    enum class Kind { HOP, TROT, WADDLE, GLIDE, SCUTTLE }

    /** Body offset at [phase] (cycles since the walk started). Standing still gives a slow breath. */
    fun pose(phase: Float, moving: Boolean): BodyPose {
        val p = 2f * PI.toFloat() * phase
        if (!moving) return BodyPose(0f, 0f, 1f + 0.03f * sin(p * 0.25f))
        return when (kind) {
            Kind.HOP -> {
                val air = abs(sin(p / 2f))
                // Squash on landing, stretch in the air.
                BodyPose(lift * air, 0f, 0.88f + 0.2f * air)
            }
            Kind.TROT -> BodyPose(lift * abs(sin(p)), rockDeg * sin(p), 1f)
            Kind.WADDLE -> BodyPose(lift * abs(sin(p)), rockDeg * sin(p), 1f)
            Kind.GLIDE -> BodyPose(lift * (0.5f + 0.5f * sin(p * 0.5f)), rockDeg * sin(p * 0.5f), 1f)
            Kind.SCUTTLE -> BodyPose(lift * abs(sin(2f * p)), rockDeg * sin(3f * p), 1f)
        }
    }

    companion object {
        fun of(shape: Shape): Gait = when (shape) {
            Shape.RABBIT -> Gait(0.45f, 1.6f, 0.10f, 0f, Kind.HOP, 0.8f..2.5f)
            Shape.FOX -> Gait(0.55f, 2.6f, 0.025f, 4f, Kind.TROT, 0.6f..2.0f)
            Shape.DOG -> Gait(0.40f, 2.2f, 0.03f, 5f, Kind.TROT, 1.0f..3.0f)
            Shape.DUCK -> Gait(0.22f, 2.0f, 0.012f, 12f, Kind.WADDLE, 1.0f..3.0f)
            Shape.SWAN -> Gait(0.18f, 0.6f, 0.04f, 3f, Kind.GLIDE, 1.5f..4.0f)
            Shape.SPIDER -> Gait(0.35f, 3.5f, 0.008f, 6f, Kind.SCUTTLE, 0.3f..1.5f)
        }
    }
}

/** [lift] above the floor (m), [rollDeg] side-to-side rock, [stretch] vertical scale. */
data class BodyPose(val lift: Float, val rollDeg: Float, val stretch: Float)

/**
 * Lets a creature roam the floor in front of the audience: walk to a random spot, rest, repeat.
 * Spots lie in a half-ring around [home] (the audience's feet), on the side [front] points to.
 */
class Wander(
    private val gait: Gait,
    private val home: Vec3,
    private val front: Vec3,
    private val nearest: Float = 0.7f,
    private val farthest: Float = 1.8f,
    seed: Long = 0L,
    start: Vec3 = home + front * nearest,
) {
    private val random = Random(seed)
    var position: Vec3 = Vec3(start.x, home.y, start.z); private set
    var heading: Vec3 = front; private set
    var moving = false; private set
    var phase = 0f; private set
    private var target = position
    private var rest = 0.5f

    /** Advances [dt] seconds. */
    fun update(dt: Float) {
        if (!moving) {
            rest -= dt
            phase += dt
            if (rest <= 0f) { target = pickSpot(); moving = true; phase = 0f }
            return
        }
        val to = target - position
        val dist = to.length()
        val step = gait.speed * dt
        if (dist <= step) {
            position = target
            moving = false
            phase = 0f
            rest = gait.restSeconds.start + random.nextFloat() * (gait.restSeconds.endInclusive - gait.restSeconds.start)
        } else {
            heading = to * (1f / dist)
            position += heading * step
            phase += gait.stepsPerSecond * dt
        }
    }

    /** Sends the creature to [spot] now (e.g. it was called over). */
    fun goTo(spot: Vec3) {
        target = Vec3(spot.x, home.y, spot.z)
        moving = true
    }

    /** Next spot: up to 45 degrees around the ring from here, never more than 70 degrees off [front]. */
    private fun pickSpot(): Vec3 {
        val deg = PI.toFloat() / 180f
        val baseAngle = atan2(front.x, -front.z)
        val here = atan2(position.x - home.x, -(position.z - home.z))
        val angle = (here + (random.nextFloat() - 0.5f) * 90f * deg).coerceIn(baseAngle - 70f * deg, baseAngle + 70f * deg)
        val r = nearest + random.nextFloat() * (farthest - nearest)
        return Vec3(home.x + sin(angle) * r, home.y, home.z - cos(angle) * r)
    }
}
