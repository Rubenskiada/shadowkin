package app.shadowkin.theatre

import app.shadowkin.core.Gait
import app.shadowkin.core.HandInteract
import app.shadowkin.core.Mesh2D
import app.shadowkin.core.PaperCutout
import app.shadowkin.core.ShadowEye
import app.shadowkin.core.Shape
import app.shadowkin.core.Vec3
import app.shadowkin.core.Wander
import app.shadowkin.core.smoothstep
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Paper colours, one per species, so a crowd stays readable. */
fun Shape.paper(): Color4 = when (this) {
    Shape.RABBIT -> color(0.96f, 0.94f, 0.89f)
    Shape.FOX -> color(0.93f, 0.50f, 0.18f)
    Shape.DOG -> color(0.80f, 0.62f, 0.40f)
    Shape.DUCK -> color(0.98f, 0.83f, 0.25f)
    Shape.SWAN -> color(0.88f, 0.93f, 0.99f)
    Shape.SPIDER -> color(0.36f, 0.26f, 0.46f)
}

/** The paper creatures that have stepped out of the screen and now roam the illuminated stage deck. */
class Flock(
    private val parent: Entity,
    private val textures: TheatreTextures,
    private val sound: SoundStage,
    private val stageY: Float,
) {
    private val creatures = ArrayList<Creature>()
    private val shadowMesh = MeshResource.createPlane(1f, 1f)
    private val eyeMesh = MeshResource.createSphere(1f)
    private val scatterRng = Random(91)
    private var seed = 1L

    val size get() = creatures.size

    /**
     * Cuts [shadow] out as a textured paper figure at its exact place on the screen, awakens it
     * with a blinking eye, wiggle, and spatial audio, then peels it off to land on the floor.
     */
    fun spawn(
        shape: Shape,
        shadow: Mesh2D,
        eye: ShadowEye.Placement,
        screenPoint: (Float, Float) -> Vec3,
        noseRight: Boolean,
    ): Vec3 = spawnCustom(
        label = shape.label,
        shape = shape,
        shadow = shadow,
        eye = eye,
        paperColor = shape.paper(),
        gait = Gait.of(shape),
        standingHeight = CREATURE_HEIGHT[shape.ordinal],
        twoEyes = shape == Shape.SPIDER,
        darkBody = shape == Shape.SPIDER,
        screenPoint = screenPoint,
        noseRight = noseRight,
    )

    /** Spawns either a named species or a freeform imagined silhouette with its own color and gait. */
    fun spawnCustom(
        label: String,
        shape: Shape?,
        shadow: Mesh2D,
        eye: ShadowEye.Placement,
        paperColor: Color4,
        gait: Gait,
        standingHeight: Float = 0.30f,
        twoEyes: Boolean = false,
        darkBody: Boolean = false,
        screenPoint: (Float, Float) -> Vec3,
        noseRight: Boolean,
    ): Vec3 {
        if (shadow.triangleCount == 0) return Vec3.ZERO
        val (minX, minY, maxX, maxY) = shadow.bounds()
        val shadowHeight = maxY - minY
        val shadowWidth = maxX - minX
        val solid = PaperCutout.extrude(shadow, height = shadowHeight, thickness = THICKNESS)

        val root = Entity()
        val body = Entity()
        val model = Entity()
        model.components.set(
            ModelComponent(
                MeshResource.createWithMeshModel(solid.toMeshModel(), null, label),
                paperMaterial(paperColor, textures.cutoutPaper),
            ),
        )
        body.addChild(model)

        // Two-sided blinking eye(s), matching the Shadowkin emblem.
        val eyeRadius = (shadowHeight * 0.028f).coerceIn(0.006f, 0.012f)
        val eyeHolder = buildEyes(eye, eyeRadius, twoEyes, darkBody)
        body.addChild(eyeHolder)

        root.addChild(body)
        parent.addChild(root)
        sound.attachSpatial(root, volume = 0.85f)

        // Soft floor contact shadow disc beneath the creature (fades in as it lands, shrinks on hops).
        val contactMat = inkMaterial(color(0.04f, 0.03f, 0.06f), 0f, textures.softGlow, depthWrite = false)
        val contact = ModelEntity(shadowMesh, contactMat)
        contact.enabled = false
        parent.addChild(contact)

        val start = screenPoint((minX + maxX) / 2f, minY) + Vec3(0f, 0f, 0.01f)
        val landing = Vec3((start.x * 0.65f).coerceIn(-0.55f, 0.55f), stageY, -1.24f + ((seed % 3) - 1) * 0.11f)
        val wander = Wander(
            gait = gait,
            home = Vec3(0f, stageY, -0.78f),
            front = Vec3(0f, 0f, -1f),
            nearest = 0.24f,
            farthest = 0.64f,
            seed = seed++,
            start = landing,
        )
        val finalScale = standingHeight / shadowHeight.coerceAtLeast(0.05f)
        val footWidth = (shadowWidth * finalScale * 1.12f).coerceIn(0.14f, 0.26f)
        val c = Creature(
            label = label,
            voiceShape = shape ?: Shape.SWAN,
            gait = gait,
            stageY = stageY,
            root = root,
            body = body,
            eyeHolder = eyeHolder,
            contact = contact,
            contactMat = contactMat,
            standingHeight = standingHeight,
            footWidth = footWidth,
            wander = wander,
            sound = sound,
            noseRight = noseRight,
            start = start,
            landing = landing,
            finalScale = finalScale,
            blinkOffset = (seed % 7) * 0.45f,
        )
        root.place(start)
        sound.playAwaken(root)
        creatures += c
        if (creatures.size > MAX) creatures.removeAt(0).destroy()
        return start + Vec3(0f, shadowHeight * 0.55f, 0f)
    }

    /** Snapshots of landed creatures eligible for hand petting, beckoning, or waving. */
    fun roamers(): List<HandInteract.Roamer> = buildList {
        for (i in creatures.indices) {
            val c = creatures[i]
            if (c.isRoaming) add(HandInteract.Roamer(i, c.wander.position, c.standingHeight, c.canPet))
        }
    }

    /** Delighted double-hop + chirp when a user pets creature [index]. */
    fun pet(index: Int): String? {
        val c = creatures.getOrNull(index) ?: return null
        if (!c.isRoaming || !c.canPet) return null
        c.onPet()
        return c.label
    }

    /** Calls creature [index] to walk/hop over to [spot] on the floor. */
    fun beckon(index: Int, spot: Vec3): String? {
        val c = creatures.getOrNull(index) ?: return null
        if (!c.isRoaming) return null
        c.onBeckon(spot)
        return c.label
    }

    /** Playfully scatters all roaming creatures to fresh spots on the floor. */
    fun scatter(): Boolean {
        var moved = false
        for (c in creatures) {
            if (!c.isRoaming) continue
            val angle = (scatterRng.nextFloat() - 0.5f) * 1.6f
            val r = 0.26f + scatterRng.nextFloat() * 0.36f
            c.onBeckon(Vec3(sin(angle) * r, stageY, -0.78f - cos(angle) * r), excited = true)
            moved = true
        }
        return moved
    }

    private fun buildEyes(eye: ShadowEye.Placement, r: Float, twoEyes: Boolean, darkBody: Boolean): Entity {
        val holder = Entity().place(Vec3(eye.x, eye.y, 0f), scale = Vector3(0.001f))
        val irisMat = paperMaterial(if (darkBody) color(1f, 0.91f, 0.64f) else color(0.09f, 0.07f, 0.12f))
        val glintMat = paperMaterial(color(1f, 0.98f, 0.92f))
        val zFront = THICKNESS * 0.5f + 0.0012f
        val offsets = if (twoEyes) floatArrayOf(-r * 1.25f, r * 1.25f) else floatArrayOf(0f)

        for (ox in offsets) {
            for (side in floatArrayOf(1f, -1f)) {
                holder.addChild(
                    ModelEntity(eyeMesh, irisMat)
                        .place(Vec3(ox, 0f, side * zFront), scale = Vector3(r, r, r * 0.35f)),
                )
                if (!darkBody) {
                    val gr = r * 0.36f
                    holder.addChild(
                        ModelEntity(eyeMesh, glintMat)
                            .place(Vec3(ox + r * 0.25f, r * 0.25f, side * (zFront + r * 0.28f)), scale = Vector3(gr, gr, gr * 0.35f)),
                    )
                }
            }
        }
        return holder
    }

    fun update(dt: Float) {
        for (c in creatures) c.update(dt)
    }

    fun clear() {
        for (c in creatures) c.destroy()
        creatures.clear()
    }

    private companion object {
        const val MAX = 8
        const val THICKNESS = 0.004f

        /** Final standing height per species (Shape order), meters: charming tabletop theatre scale. */
        val CREATURE_HEIGHT = floatArrayOf(0.24f, 0.23f, 0.22f, 0.19f, 0.30f, 0.17f)
    }
}

private class Creature(
    val label: String,
    val voiceShape: Shape,
    private val gait: Gait,
    private val stageY: Float,
    val root: Entity,
    val body: Entity,
    val eyeHolder: Entity,
    val contact: Entity,
    val contactMat: UnlitMaterial,
    val standingHeight: Float,
    val footWidth: Float,
    val wander: Wander,
    val sound: SoundStage,
    /** True when the silhouette's head points to the audience's right. */
    val noseRight: Boolean,
    val start: Vec3,
    val landing: Vec3,
    val finalScale: Float,
    val blinkOffset: Float,
) {
    private var age = 0f
    private var landed = false
    private var facingRight = noseRight
    private var turn = 0f // 0..1 spin progress when turning around
    private var excited = 0f
    private var petCooldown = 0f
    private var voiceTimer = 6.5f + blinkOffset

    val isRoaming get() = age >= AWAKEN + FLIGHT
    val canPet get() = petCooldown <= 0f

    fun destroy() {
        root.destroy()
        contact.destroy()
    }

    fun onPet() {
        excited = 0.72f
        petCooldown = 1.4f
        sound.playPet(root)
    }

    fun onBeckon(spot: Vec3, excited: Boolean = false) {
        wander.goTo(spot)
        if (excited) this.excited = 0.45f
        sound.playSpeciesVoice(root, voiceShape, volume = 0.52f)
        voiceTimer = 7.5f + blinkOffset
    }

    fun update(dt: Float) {
        age += dt
        petCooldown = (petCooldown - dt).coerceAtLeast(0f)
        excited = (excited - dt).coerceAtLeast(0f)
        when {
            age < AWAKEN -> awaken(age / AWAKEN)
            age < AWAKEN + FLIGHT -> fly((age - AWAKEN) / FLIGHT)
            else -> roam(dt)
        }
    }

    /** The "alive!" beat on the paper: eye pops open and blinks, figure wiggles before peeling off. */
    private fun awaken(t: Float) {
        val pop = smoothstep((t / 0.35f).coerceIn(0f, 1f))
        val eyePop = pop * (1f + 0.28f * sin(pop * PI.toFloat()))
        val wakeBlink = if (t in 0.56f..0.76f) {
            val bt = (t - 0.56f) / 0.20f
            1f - 0.86f * sin(bt * PI.toFloat())
        } else {
            1f
        }
        eyeHolder.transform().setScaleVector(Vector3(eyePop, (eyePop * wakeBlink).coerceAtLeast(0.05f), 1f))

        val wiggle = sin(t * 2f * PI.toFloat() * 1.5f) * (1f - 0.35f * t)
        val stretch = 1f + 0.09f * sin(t * 2f * PI.toFloat() * 2f)
        val anticipation = if (t > 0.72f) -0.10f * smoothstep((t - 0.72f) / 0.28f) else 0f
        root.transform()
            .setPosition((start + Vec3(0f, 0f, 0.006f * t)).toVector3())
            .setEulerAngles(EulerAngles(0f, 0f, 0f))
            .setScaleVector(Vector3(1f))
        body.transform()
            .setPosition(Vector3(0f, 0f, 0f))
            .setEulerAngles(EulerAngles(0f, 0f, 7.5f * wiggle))
            .setScaleVector(Vector3(1f - anticipation * 0.4f, stretch + anticipation, 1f))
    }

    /** Peel off the paper, arc up and over, spin once, and land standing up at full creature size. */
    private fun fly(t: Float) {
        eyeHolder.transform().setScaleVector(Vector3(1f))
        body.transform().setPosition(Vector3(0f)).setEulerAngles(EulerAngles(0f, 0f, 0f)).setScaleVector(Vector3(1f))

        val e = smoothstep(t)
        val top = Vec3.lerp(start, landing, 0.5f) + Vec3(0f, 0.45f, 0f)
        val a = Vec3.lerp(start, top, e)
        val b = Vec3.lerp(top, landing, e)
        val p = Vec3.lerp(a, b, e)
        val s = 1f + (finalScale - 1f) * e
        // Positive pitch tips the top toward the audience: the figure comes off the paper top first.
        val peel = if (t < 0.25f) 35f * smoothstep(t / 0.25f) else 35f * (1f - smoothstep((t - 0.25f) / 0.75f))
        root.transform().setPosition(p.toVector3()).setEulerAngles(EulerAngles(peel, 360f * e + facingYaw(p) * e, 0f)).setScaleVector(Vector3(s))

        // Bring in the stage contact shadow smoothly as the creature descends toward the deck.
        if (t > 0.35f) {
            val fade = smoothstep((t - 0.35f) / 0.65f)
            updateContactShadow(Vec3(p.x, stageY, p.z), lift = (p.y - stageY).coerceAtLeast(0f), opacityScale = fade)
        }
    }

    private fun roam(dt: Float) {
        if (!landed) {
            landed = true
            sound.playLand(root, voiceShape)
        }
        val before = wander.position
        wander.update(dt)
        val moved = wander.position - before
        // Puppets turn to face the way they walk; a half spin shows the paper's other side, which is the mirror image.
        val right = moved.x > 1e-4f
        val left = moved.x < -1e-4f
        // After the flip the target yaw jumps 180 degrees; `turn` eases the body round from the old side.
        if ((right && !facingRight) || (left && facingRight)) { facingRight = !facingRight; turn = 1f }
        turn = (turn - dt * 4f).coerceAtLeast(0f)

        // Quiet occasional 3D species voice so roaming creatures feel alive around the room.
        voiceTimer -= dt
        if (voiceTimer <= 0f) {
            if (wander.moving) sound.playSpeciesVoice(root, voiceShape, volume = 0.34f)
            voiceTimer = 8.0f + blinkOffset * 1.4f
        }

        val pose = gait.pose(wander.phase, wander.moving)
        val landAge = age - (AWAKEN + FLIGHT)
        val landingSquash = if (landAge < 0.25f) 1f - 0.25f * (1f - landAge / 0.25f) else 1f
        // Happy double-hop & wiggle when petted or called over.
        val joyLift = if (excited > 0f) 0.11f * abs(sin(excited * PI.toFloat() * 3.0f)) else 0f
        val joyRoll = if (excited > 0f) 12f * sin(excited * PI.toFloat() * 5.0f) else 0f
        val joyStretch = if (excited > 0f) 1f + 0.12f * sin(excited * PI.toFloat() * 6.0f) else 1f
        val totalLift = pose.lift + joyLift

        val p = wander.position
        val flip = if (facingRight == noseRight) 0f else 180f
        root.transform()
            .setPosition(p.toVector3())
            .setEulerAngles(EulerAngles(0f, facingYaw(p) + flip - 180f * smoothstep(turn), 0f))
            .setScaleVector(Vector3(finalScale))
        body.transform()
            .setPosition(Vector3(0f, totalLift / finalScale, 0f))
            .setEulerAngles(EulerAngles(0f, 0f, pose.rollDeg + joyRoll))
            .setScaleVector(Vector3(1f, pose.stretch * landingSquash * joyStretch, 1f))

        // Natural occasional blink while wandering.
        val cycle = (age + blinkOffset) % 4.1f
        val blinkScaleY = if (cycle < 0.14f) 1f - 0.88f * sin((cycle / 0.14f) * PI.toFloat()) else 1f
        eyeHolder.transform().setScaleVector(Vector3(1f, blinkScaleY.coerceAtLeast(0.08f), 1f))

        updateContactShadow(p, lift = totalLift, opacityScale = 1f)
    }

    private fun updateContactShadow(floorPos: Vec3, lift: Float, opacityScale: Float) {
        val heightFactor = (1f / (1f + lift * 3.5f)).coerceIn(0.35f, 1f)
        val w = footWidth * (0.75f + 0.25f * heightFactor)
        contact.enabled = true
        contactMat.setOpacity(0.38f * heightFactor * opacityScale)
        contact.transform()
            .setPosition(Vector3(floorPos.x, stageY + 0.0025f, floorPos.z))
            .setEulerAngles(EulerAngles(-90f, facingYaw(floorPos), 0f))
            .setScaleVector(Vector3(w, w * 0.55f, 1f))
    }

    /** Yaw that turns the paper's front (+Z) toward the audience at the origin. */
    private fun facingYaw(p: Vec3) = Math.toDegrees(atan2(-p.x, -p.z).toDouble()).toFloat()

    private companion object {
        const val AWAKEN = 0.42f
        const val FLIGHT = 1.45f
    }
}
