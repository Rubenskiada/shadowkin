package app.shadowkin.theatre

import app.shadowkin.core.Screen
import app.shadowkin.core.Vec3
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Vector3

/**
 * The fixed set: a paper screen in a wooden frame standing on the floor in front of the audience,
 * and a warm lamp just behind their right shoulder. Stage space: meters, floor at y = 0, the
 * audience at the origin looking down -Z.
 */
class Theatre(root: Entity) {
    /** The paper faces the audience (+Z). Its plane is where shadows land. */
    val screen = Screen(Vec3(0f, 1.35f, -1.6f), Vec3(1f, 0f, 0f), Vec3(0f, 1f, 0f), 1.2f, 0.8f)

    /** Lamp just behind and right of the audience's head: hands at arm's length cast about 2.4x onto the paper. */
    val lamp = Vec3(0.3f, 1.45f, 0.35f)

    /** Left of the screen, low and a little nearer, turned toward the audience: fully in view from where the app starts. */
    val panelPosition = Vec3(-0.62f, 1.1f, -1.3f)
    val panelYawDeg = 32f

    /** Where a demo or ghost hand should hover so its shadow lands mid-screen. */
    val handSpot: Vec3 = lamp + (screen.center - lamp) * (1f / 2.4f)

    private val wood = paperMaterial(color(0.33f, 0.20f, 0.11f))

    init {
        val c = screen.center
        // Paper: lit warmly by the lamp; shadows are drawn just in front of it.
        root.addChild(ModelEntity(MeshResource.createBox(Vector3(screen.width, screen.height, 0.004f)), paperMaterial(color(0.97f, 0.92f, 0.80f)))
            .place(c - screen.normal * 0.003f))

        val t = 0.04f
        val d = 0.03f
        val w = screen.width
        val h = screen.height
        bar(Vec3(c.x, c.y + h / 2 + t / 2, c.z), Vector3(w + 2 * t, t, d), root)
        bar(Vec3(c.x, c.y - h / 2 - t / 2, c.z), Vector3(w + 2 * t, t, d), root)
        bar(Vec3(c.x - w / 2 - t / 2, c.y, c.z), Vector3(t, h, d), root)
        bar(Vec3(c.x + w / 2 + t / 2, c.y, c.z), Vector3(t, h, d), root)
        // Two legs down to the floor and two feet, so the screen stands in the room rather than floating.
        val legTop = c.y - h / 2 - t
        for (x in floatArrayOf(-w / 2 + 0.12f, w / 2 - 0.12f)) {
            bar(Vec3(c.x + x, legTop / 2, c.z), Vector3(0.035f, legTop, 0.035f), root)
            bar(Vec3(c.x + x, 0.0125f, c.z), Vector3(0.06f, 0.025f, 0.34f), root)
        }

        // The lamp: a small glowing paper lantern. Its light is implied: everything is unlit paper.
        val lantern = Entity().place(lamp)
        lantern.addChild(ModelEntity(MeshResource.createSphere(0.035f), UnlitMaterial.create().apply { setBaseColor(color(1f, 0.82f, 0.5f)) }))
        lantern.addChild(ModelEntity(MeshResource.createCylinder(0.11f, 0.06f), inkMaterial(color(1f, 0.9f, 0.7f), 0.35f)))
        root.addChild(lantern)
    }

    private fun bar(center: Vec3, size: Vector3, root: Entity) {
        root.addChild(ModelEntity(MeshResource.createBox(size, 0.004f), wood).place(center))
    }
}
