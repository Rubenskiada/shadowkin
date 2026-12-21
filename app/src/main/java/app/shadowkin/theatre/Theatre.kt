package app.shadowkin.theatre

import app.shadowkin.core.Screen
import app.shadowkin.core.Vec3
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * The handcrafted paper shadow theatre: a lamp-lit washi screen in a walnut frame standing on
 * the floor in front of the audience, a warm flickering lantern behind their right shoulder,
 * drifting lamplight dust motes, and a spark pool for creature awakenings.
 */
class Theatre(root: Entity, val textures: TheatreTextures) {
    /** The paper faces the audience (+Z). Its plane is where shadows land. */
    val screen = Screen(Vec3(0f, 1.44f, -1.6f), Vec3(1f, 0f, 0f), Vec3(0f, 1f, 0f), 1.2f, 0.78f)

    /** Raised wooden stage deck right in front of the paper screen so creatures stay in eye-level view and within arm's reach. */
    val stageY = 0.86f
    val stageCenter = Vec3(0f, stageY, -1.26f)

    /** Lamp just behind and right of the audience's head: hands at arm's length cast about 2.4x onto the paper. */
    val lamp = Vec3(0.3f, 1.50f, 0.35f)

    /** Left of the screen, low and a little nearer, turned toward the audience: fully in view from where the app starts. */
    val panelPosition = Vec3(-0.61f, 1.15f, -1.36f)
    val panelYawDeg = 32f

    /** Where a demo or ghost hand should hover so its shadow lands mid-screen. */
    val handSpot: Vec3 = lamp + (screen.center - lamp) * (1f / 2.4f)

    /** Spatial anchor entities for 3D lantern ambience and screen hold shimmer. */
    val lanternEntity: Entity
    val screenAudioEntity: Entity

    private val wood = paperMaterial(color(1f, 1f, 1f), textures.wood)
    private val darkWood = paperMaterial(color(0.72f, 0.68f, 0.64f), textures.wood)
    private val brass = paperMaterial(color(0.86f, 0.68f, 0.34f))
    private val lanternCore: Entity
    private val lanternHalo: Entity
    private val lanternHaloMat: UnlitMaterial
    private val nightDome: Entity
    private val nightDomeMat: UnlitMaterial
    private val nightFloor: Entity
    private val nightFloorMat: UnlitMaterial
    private val floorPoolMat: UnlitMaterial
    private val fireflyMat: UnlitMaterial
    private val fireflies: List<DustMote>
    private val dustMotes: List<DustMote>
    private val sparks: List<Spark>
    private val sparkRng = Random(77)
    private var sparkCursor = 0
    private var clock = 0f

    /** Smoothly dims the room into a starlit midnight shadow theatre with a warm golden floor pool. */
    var nightMode: Boolean = false
    private var nightBlend: Float = 0f

    init {
        val c = screen.center
        val w = screen.width
        val h = screen.height

        // Lamp-lit washi parchment front face (plane has exact 0..1 UVs facing +Z) + thin warm backing.
        root.addChild(
            ModelEntity(
                MeshResource.createPlane(w, h),
                paperMaterial(color(1f, 1f, 1f), textures.parchment),
            ).place(c - screen.normal * 0.001f),
        )
        root.addChild(
            ModelEntity(
                MeshResource.createBox(Vector3(w, h, 0.004f)),
                paperMaterial(color(0.84f, 0.76f, 0.62f)),
            ).place(c - screen.normal * 0.004f),
        )

        val t = 0.044f
        val d = 0.036f
        // Main wooden frame bars.
        bar(Vec3(c.x, c.y + h / 2 + t / 2, c.z), Vector3(w + 2 * t, t, d), root, wood)
        bar(Vec3(c.x, c.y - h / 2 - t / 2, c.z), Vector3(w + 2 * t, t, d), root, wood)
        bar(Vec3(c.x - w / 2 - t / 2, c.y, c.z), Vector3(t, h, d), root, wood)
        bar(Vec3(c.x + w / 2 + t / 2, c.y, c.z), Vector3(t, h, d), root, wood)

        // Subtle traditional stage cornice above and apron ledge below for silhouette richness.
        bar(Vec3(c.x, c.y + h / 2 + t + 0.014f, c.z + 0.006f), Vector3(w + 2 * t + 0.09f, 0.028f, d + 0.024f), root, darkWood)
        bar(Vec3(c.x, c.y - h / 2 - t - 0.012f, c.z + 0.010f), Vector3(w + 2 * t + 0.05f, 0.022f, d + 0.032f), root, darkWood)

        // Brass corner pins on the theatre frame.
        val pinMesh = MeshResource.createSphere(0.0085f)
        for (sx in floatArrayOf(-1f, 1f)) {
            for (sy in floatArrayOf(-1f, 1f)) {
                root.addChild(
                    ModelEntity(pinMesh, brass)
                        .place(Vec3(c.x + sx * (w / 2 + t / 2), c.y + sy * (h / 2 + t / 2), c.z + d / 2 + 0.002f)),
                )
            }
        }

        // Raised walnut theatre stage deck extending forward in front of the screen so creatures land right in view.
        val deckW = w + 0.36f
        val deckD = 0.72f
        val deckThick = 0.032f
        bar(Vec3(c.x, stageY - deckThick / 2f, stageCenter.z), Vector3(deckW, deckThick, deckD), root, wood)
        // Subtle beveled front trim along the stage apron.
        bar(Vec3(c.x, stageY - deckThick - 0.014f, stageCenter.z + deckD / 2f - 0.016f), Vector3(deckW + 0.02f, 0.026f, 0.028f), root, darkWood)
        // Vertical risers connecting the paper frame down onto the stage deck.
        val riserH = (c.y - h / 2 - t - stageY).coerceAtLeast(0.04f)
        val legOffsetX = w / 2 - 0.08f
        for (x in floatArrayOf(-legOffsetX, legOffsetX)) {
            bar(Vec3(c.x + x, stageY + riserH / 2f, c.z), Vector3(0.040f, riserH, 0.040f), root, darkWood)
        }
        // Four sturdy stage legs down to the room floor.
        val floorLegH = stageY - deckThick
        for (x in floatArrayOf(-deckW / 2f + 0.08f, deckW / 2f - 0.08f)) {
            for (z in floatArrayOf(stageCenter.z - deckD / 2f + 0.08f, stageCenter.z + deckD / 2f - 0.08f)) {
                bar(Vec3(c.x + x, floorLegH / 2f, z), Vector3(0.038f, floorLegH, 0.038f), root, wood)
            }
        }
        bar(Vec3(c.x, 0.24f, stageCenter.z), Vector3(deckW - 0.16f, 0.026f, 0.026f), root, darkWood)

        // Handcrafted glowing paper lantern: inner flame core, ribbed paper shade, wood caps, soft halo.
        val lantern = Entity().place(lamp)
        lanternEntity = lantern
        screenAudioEntity = Entity().place(c)
        root.addChild(screenAudioEntity)
        lanternCore = ModelEntity(
            MeshResource.createSphere(0.032f),
            paperMaterial(color(1f, 0.90f, 0.62f)),
        )
        lantern.addChild(lanternCore)
        lantern.addChild(
            ModelEntity(
                MeshResource.createCylinder(0.115f, 0.058f),
                inkMaterial(color(1f, 0.94f, 0.80f), 0.72f, textures.lanternPaper, depthWrite = false),
            ),
        )
        lantern.addChild(ModelEntity(MeshResource.createCylinder(0.012f, 0.064f), darkWood).place(Vec3(0f, 0.062f, 0f)))
        lantern.addChild(ModelEntity(MeshResource.createCylinder(0.012f, 0.064f), darkWood).place(Vec3(0f, -0.062f, 0f)))

        lanternHaloMat = glowMaterial(color(1f, 0.84f, 0.48f), 0.36f, textures.softGlow)
        lanternHalo = ModelEntity(MeshResource.createPlane(0.42f, 0.42f), lanternHaloMat)
        lantern.addChild(lanternHalo)
        root.addChild(lantern)

        // Midnight-velvet starlit dome + floor matte for Night Theatre mode (hidden in Mixed mode).
        nightDomeMat = inkMaterial(color(1f, 1f, 1f), 0f, textures.nightSky, depthWrite = false)
        nightDome = ModelEntity(MeshResource.createSphere(6.5f), nightDomeMat).place(Vec3(0f, 1.3f, 0f))
        nightDome.enabled = false
        root.addChild(nightDome)

        nightFloorMat = inkMaterial(color(0.05f, 0.04f, 0.09f), 0f, textures.softGlow, depthWrite = false)
        nightFloor = ModelEntity(MeshResource.createPlane(8.0f, 8.0f), nightFloorMat)
            .place(Vec3(0f, 0.0005f, -1.0f), pitchDeg = -90f)
        nightFloor.enabled = false
        root.addChild(nightFloor)

        // Warm golden pool of lamplight glowing across the walnut theatre stage deck.
        floorPoolMat = glowMaterial(color(1f, 0.80f, 0.44f), 0.16f, textures.softGlow)
        root.addChild(
            ModelEntity(MeshResource.createPlane(1.48f, 0.68f), floorPoolMat)
                .place(Vec3(0f, stageY + 0.0018f, stageCenter.z), pitchDeg = -90f),
        )

        // Crisp 3D twilight firefly stars that fade in above the theatre during Night Theatre mode.
        val moteMesh = MeshResource.createPlane(1f, 1f)
        fireflyMat = glowMaterial(color(1f, 0.93f, 0.72f), 0f, textures.softGlow)
        val starRng = Random(2027)
        fireflies = List(22) {
            val e = ModelEntity(moteMesh, fireflyMat)
            e.enabled = false
            root.addChild(e)
            val base = Vec3(
                (starRng.nextFloat() - 0.5f) * 3.4f,
                1.55f + starRng.nextFloat() * 1.45f,
                -2.6f - starRng.nextFloat() * 1.8f,
            )
            val size = 0.018f + starRng.nextFloat() * 0.020f
            DustMote(e, base, size, starRng.nextFloat() * 2f * PI.toFloat(), 0.45f + starRng.nextFloat() * 0.65f)
        }

        // Gentle golden dust motes floating in the warm beam between lantern and paper screen.
        val moteMat = glowMaterial(color(1f, 0.90f, 0.58f), 0.48f, textures.softGlow)
        val rng = Random(404)
        dustMotes = List(16) {
            val e = ModelEntity(moteMesh, moteMat)
            root.addChild(e)
            val along = 0.28f + rng.nextFloat() * 0.64f
            val base = Vec3.lerp(lamp, screen.center, along) + Vec3(
                (rng.nextFloat() - 0.5f) * 0.85f,
                (rng.nextFloat() - 0.5f) * 0.55f,
                (rng.nextFloat() - 0.5f) * 0.12f,
            )
            val size = 0.010f + rng.nextFloat() * 0.012f
            val phase = rng.nextFloat() * 2f * PI.toFloat()
            val speed = 0.35f + rng.nextFloat() * 0.55f
            e.place(base, scale = Vector3(size))
            DustMote(e, base, size, phase, speed)
        }

        // Reusable spark pool for creature awakening bursts on the paper screen.
        val sparkMesh = MeshResource.createPlane(1f, 1f)
        sparks = List(24) {
            val mat = glowMaterial(color(1f, 0.86f, 0.48f), 0.9f, textures.softGlow)
            val e = ModelEntity(sparkMesh, mat)
            e.enabled = false
            root.addChild(e)
            Spark(e, mat)
        }
    }

    /** Animates lantern candlelight, Night Theatre dimming, drifting dust motes, and awakening sparks. */
    fun update(dt: Float) {
        clock += dt
        val targetNight = if (nightMode) 1f else 0f
        if (nightBlend != targetNight) {
            val step = dt / 0.75f
            nightBlend = if (targetNight > nightBlend) (nightBlend + step).coerceAtMost(1f) else (nightBlend - step).coerceAtLeast(0f)
            val showNight = nightBlend > 0.01f
            nightDome.enabled = showNight
            nightFloor.enabled = showNight
            for (f in fireflies) f.entity.enabled = showNight
            if (showNight) {
                nightDomeMat.setOpacity(0.88f * nightBlend)
                nightFloorMat.setOpacity(0.88f * nightBlend)
                fireflyMat.setOpacity(0.75f * nightBlend)
            }
        }
        if (nightDome.enabled) {
            for (f in fireflies) {
                val t = clock * f.speed + f.phase
                val p = f.base + Vec3(sin(t * 0.6f) * 0.05f, cos(t * 0.5f) * 0.04f, 0f)
                val twinkle = f.size * (0.55f + 0.55f * (0.5f + 0.5f * sin(t * 2.4f)))
                f.entity.transform().setPosition(p.toVector3()).setScaleVector(Vector3(twinkle))
            }
        }

        val flicker = 1f + 0.045f * sin(clock * 7.3f) + 0.025f * sin(clock * 13.7f)
        lanternCore.transform().setScaleVector(Vector3(flicker))
        lanternHalo.transform().setScaleVector(Vector3(0.96f + 0.08f * flicker + 0.20f * nightBlend))
        lanternHaloMat.setOpacity((0.28f + 0.18f * nightBlend + 0.06f * sin(clock * 5.1f)).coerceIn(0.18f, 0.58f))
        floorPoolMat.setOpacity((0.12f + 0.28f * nightBlend + 0.025f * sin(clock * 4.3f)).coerceIn(0.08f, 0.46f))

        for (m in dustMotes) {
            val t = clock * m.speed + m.phase
            val p = m.base + Vec3(
                sin(t * 0.7f) * 0.035f,
                cos(t * 0.5f) * 0.028f + sin(t * 1.1f) * 0.010f,
                cos(t * 0.6f) * 0.020f,
            )
            val pulse = m.size * (0.75f + 0.35f * (0.5f + 0.5f * sin(t * 1.9f)))
            m.entity.transform().setPosition(p.toVector3()).setScaleVector(Vector3(pulse))
        }

        for (s in sparks) s.update(dt)
    }

    /** Fires a warm radial burst of golden paper sparks around [origin] when a shadow awakens. */
    fun burstSparks(origin: Vec3, tint: Color4) {
        val warm = color(
            (0.65f + 0.35f * tint.red).coerceAtMost(1f),
            (0.58f + 0.35f * tint.green).coerceAtMost(1f),
            (0.32f + 0.35f * tint.blue).coerceAtMost(1f),
        )
        repeat(14) { i ->
            val s = sparks[sparkCursor]
            sparkCursor = (sparkCursor + 1) % sparks.size
            val angle = (i / 14f) * 2f * PI.toFloat() + (sparkRng.nextFloat() - 0.5f) * 0.35f
            val speed = 0.20f + sparkRng.nextFloat() * 0.24f
            val vel = Vec3(cos(angle) * speed, sin(angle) * speed + 0.10f, 0.08f + sparkRng.nextFloat() * 0.14f)
            val start = origin + Vec3(cos(angle) * 0.04f, sin(angle) * 0.04f, 0.008f)
            s.launch(start, vel, size = 0.022f + sparkRng.nextFloat() * 0.018f, life = 0.55f + sparkRng.nextFloat() * 0.30f, warm)
        }
    }

    private fun bar(center: Vec3, size: Vector3, root: Entity, material: UnlitMaterial) {
        root.addChild(ModelEntity(MeshResource.createBox(size, 0.004f), material).place(center))
    }

    private class DustMote(
        val entity: Entity,
        val base: Vec3,
        val size: Float,
        val phase: Float,
        val speed: Float,
    )

    private class Spark(val entity: Entity, val material: UnlitMaterial) {
        private var pos = Vec3.ZERO
        private var vel = Vec3.ZERO
        private var size = 0.02f
        private var age = 0f
        private var life = 0f

        fun launch(start: Vec3, velocity: Vec3, size: Float, life: Float, color: Color4) {
            this.pos = start
            this.vel = velocity
            this.size = size
            this.age = 0f
            this.life = life
            material.setBaseColor(color)
            material.setOpacity(0.95f)
            entity.transform()
                .setPosition(start.toVector3())
                .setEulerAngles(EulerAngles(0f, 0f, 45f))
                .setScaleVector(Vector3(size))
            entity.enabled = true
        }

        fun update(dt: Float) {
            if (!entity.enabled) return
            age += dt
            if (age >= life) {
                entity.enabled = false
                return
            }
            val t = age / life
            vel = Vec3(vel.x * (1f - dt * 1.8f), vel.y * (1f - dt * 1.8f) - dt * 0.18f, vel.z * (1f - dt * 1.6f))
            pos += vel * dt
            val fade = (1f - t) * (1f - t)
            material.setOpacity(0.95f * fade)
            entity.transform().setPosition(pos.toVector3()).setScaleVector(Vector3(size * (0.4f + 0.8f * (1f - t))))
        }
    }
}
