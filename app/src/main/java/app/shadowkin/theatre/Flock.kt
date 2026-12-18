package app.shadowkin.theatre

import app.shadowkin.core.Gait
import app.shadowkin.core.Mesh2D
import app.shadowkin.core.PaperCutout
import app.shadowkin.core.Shape
import app.shadowkin.core.Vec3
import app.shadowkin.core.Wander
import app.shadowkin.core.smoothstep
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlin.math.atan2

/** Paper colours, one per species, so a crowd stays readable. */
fun Shape.paper(): Color4 = when (this) {
    Shape.RABBIT -> color(0.96f, 0.94f, 0.89f)
    Shape.FOX -> color(0.93f, 0.50f, 0.18f)
    Shape.DOG -> color(0.80f, 0.62f, 0.40f)
    Shape.DUCK -> color(0.98f, 0.83f, 0.25f)
    Shape.SWAN -> color(0.88f, 0.93f, 0.99f)
    Shape.SPIDER -> color(0.36f, 0.26f, 0.46f)
}

/** The paper creatures that have stepped out of the screen and now roam the floor. */
class Flock(private val parent: Entity) {
    private val creatures = ArrayList<Creature>()
    private var seed = 1L

    val size get() = creatures.size

    /**
     * Cuts [shadow] out as a paper figure at its exact place on the screen, then lets it peel off,
     * flip through the air and land on the floor in front of the audience.
     */
    fun spawn(shape: Shape, shadow: Mesh2D, screenPoint: (Float, Float) -> Vec3, noseRight: Boolean) {
        if (shadow.triangleCount == 0) return
        val (minX, minY, maxX, maxY) = shadow.bounds()
        val shadowHeight = maxY - minY
        val solid = PaperCutout.extrude(shadow, height = shadowHeight, thickness = 0.004f)

        val root = Entity()
        val body = Entity()
        val model = Entity()
        model.components.set(ModelComponent(MeshResource.createWithMeshModel(solid.toMeshModel(), null, shape.name), paperMaterial(shape.paper())))
        body.addChild(model)
        root.addChild(body)
        parent.addChild(root)

        val start = screenPoint((minX + maxX) / 2f, minY) + Vec3(0f, 0f, 0.01f)
        val landing = Vec3((start.x * 0.6f).coerceIn(-0.7f, 0.7f), 0f, -1.0f + (seed % 3) * 0.12f)
        val wander = Wander(Gait.of(shape), home = Vec3.ZERO, front = Vec3(0f, 0f, -1f), nearest = 0.7f, farthest = 1.5f, seed = seed++, start = landing)
        val c = Creature(shape, root, body, wander, noseRight, start, landing, finalScale = CREATURE_HEIGHT[shape.ordinal] / shadowHeight.coerceAtLeast(0.05f))
        root.place(start)
        creatures += c
        if (creatures.size > MAX) creatures.removeAt(0).root.destroy()
    }

    fun update(dt: Float) {
        for (c in creatures) c.update(dt)
    }

    fun clear() {
        for (c in creatures) c.root.destroy()
        creatures.clear()
    }

    private companion object {
        const val MAX = 8
        /** Final standing height per species (Shape order), meters: small enough to share a living room. */
        val CREATURE_HEIGHT = floatArrayOf(0.30f, 0.30f, 0.28f, 0.24f, 0.42f, 0.22f)
    }
}

private class Creature(
    val shape: Shape,
    val root: Entity,
    val body: Entity,
    val wander: Wander,
    /** True when the silhouette's head points to the audience's right. */
    val noseRight: Boolean,
    val start: Vec3,
    val landing: Vec3,
    val finalScale: Float,
) {
    private val gait = Gait.of(shape)
    private var age = 0f
    private var facingRight = noseRight
    private var turn = 0f // 0..1 spin progress when turning around

    fun update(dt: Float) {
        age += dt
        if (age < FLIGHT) fly(age / FLIGHT) else roam(dt)
    }

    /** Peel off the paper, arc up and over, spin once, and land standing up at full creature size. */
    private fun fly(t: Float) {
        val e = smoothstep(t)
        val top = Vec3.lerp(start, landing, 0.5f) + Vec3(0f, 0.45f, 0f)
        val a = Vec3.lerp(start, top, e)
        val b = Vec3.lerp(top, landing, e)
        val p = Vec3.lerp(a, b, e)
        val s = 1f + (finalScale - 1f) * e
        // Positive pitch tips the top toward the audience: the figure comes off the paper top first.
        val peel = if (t < 0.25f) 35f * smoothstep(t / 0.25f) else 35f * (1f - smoothstep((t - 0.25f) / 0.75f))
        root.transform().setPosition(p.toVector3()).setEulerAngles(EulerAngles(peel, 360f * e + facingYaw(p) * e, 0f)).setScaleVector(Vector3(s))
    }

    private fun roam(dt: Float) {
        val before = wander.position
        wander.update(dt)
        val moved = wander.position - before
        // Puppets turn to face the way they walk; a half spin shows the paper's other side, which is the mirror image.
        val right = moved.x > 1e-4f
        val left = moved.x < -1e-4f
        // After the flip the target yaw jumps 180 degrees; `turn` eases the body round from the old side.
        if ((right && !facingRight) || (left && facingRight)) { facingRight = !facingRight; turn = 1f }
        turn = (turn - dt * 4f).coerceAtLeast(0f)

        val pose = gait.pose(wander.phase, wander.moving)
        val landingSquash = if (age < FLIGHT + 0.25f) 1f - 0.25f * (1f - (age - FLIGHT) / 0.25f) else 1f
        val p = wander.position
        val flip = if (facingRight == noseRight) 0f else 180f
        root.transform()
            .setPosition(p.toVector3())
            .setEulerAngles(EulerAngles(0f, facingYaw(p) + flip - 180f * smoothstep(turn), 0f))
            .setScaleVector(Vector3(finalScale))
        body.transform()
            .setPosition(Vector3(0f, pose.lift / finalScale, 0f))
            .setEulerAngles(EulerAngles(0f, 0f, pose.rollDeg))
            .setScaleVector(Vector3(1f, pose.stretch * landingSquash, 1f))
    }

    /** Yaw that turns the paper's front (+Z) toward the audience at the origin. */
    private fun facingYaw(p: Vec3) = Math.toDegrees(atan2(-p.x, -p.z).toDouble()).toFloat()

    private companion object {
        const val FLIGHT = 1.5f
    }
}
