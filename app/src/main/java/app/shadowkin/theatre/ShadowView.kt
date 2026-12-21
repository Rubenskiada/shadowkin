package app.shadowkin.theatre

import app.shadowkin.core.FreeformShadow
import app.shadowkin.core.HandFrame
import app.shadowkin.core.MarchingSquares
import app.shadowkin.core.Mesh2D
import app.shadowkin.core.ShadowCaster
import app.shadowkin.core.ShadowEye
import app.shadowkin.core.ShadowGrid
import app.shadowkin.core.Shape
import app.shadowkin.core.Vec3
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4

/**
 * The live shadow on the paper: a dark core and a soft rim, rebuilt from the hands every frame.
 * The screen faces +Z, so its local frame is the stage's frame moved to the screen center.
 */
class ShadowView(parent: Entity, private val theatre: Theatre) {
    private val caster = ShadowCaster(theatre.screen)
    private val grid = ShadowGrid(theatre.screen.width, theatre.screen.height, 0.012f)
    private val fine = ShadowGrid(theatre.screen.width, theatre.screen.height, 0.006f)
    private val holder = Entity().place(theatre.screen.center)
    private val umbraInk = inkMaterial(INK, 0.86f)
    private val rimInk = inkMaterial(INK, 0.28f)
    private val umbra = LiveMesh(holder, umbraInk, z = 0.0016f)
    private val rim = LiveMesh(holder, rimInk, z = 0.0008f)

    init { parent.addChild(holder) }

    /** Draws [hands]' shadow. [warmth] 0..1 blends the ink toward [tint] while a shape is being held. */
    fun update(hands: List<HandFrame>, warmth: Float, tint: Color4) {
        if (hands.isEmpty()) { umbra.hide(); rim.hide(); return }
        caster.cast(hands, theatre.lamp, grid)
        umbra.show(MarchingSquares.fill(grid, 0f))
        rim.show(MarchingSquares.fill(grid, -PENUMBRA))
        val k = warmth.coerceIn(0f, 1f) * 0.85f
        umbraInk.setBaseColor(Color4(INK.red + (tint.red - INK.red) * k, INK.green + (tint.green - INK.green) * k, INK.blue + (tint.blue - INK.blue) * k, 1f))
        val rk = warmth.coerceIn(0f, 1f)
        rimInk.setBaseColor(Color4(INK.red + (1f - INK.red) * rk, INK.green + (0.82f - INK.green) * rk, INK.blue + (0.42f - INK.blue) * rk, 1f))
        rimInk.setOpacity(0.28f + 0.34f * rk)
    }

    /** A crisp copy of one hand's shadow and where its eye belongs on the cutout. */
    fun capture(hand: HandFrame, shape: Shape, forearm: Boolean): CapturedShadow {
        caster.cast(hand, theatre.lamp, fine, forearm)
        val mesh = MarchingSquares.fill(fine, 0f)
        val eye = if (mesh.triangleCount > 0) {
            val (_, minY, _, maxY) = mesh.bounds()
            ShadowEye.locate(hand, shape, caster, theatre.lamp, fine, mesh, height = maxY - minY)
        } else {
            ShadowEye.Placement(0f, 0f)
        }
        return CapturedShadow(mesh, eye)
    }

    /** A crisp copy of any freeform hand silhouette, with a geometrically matched persona and eye. */
    fun captureFreeform(hand: HandFrame): CapturedFreeform {
        caster.cast(hand, theatre.lamp, fine, forearm = false)
        val mesh = MarchingSquares.fill(fine, 0f)
        if (mesh.triangleCount == 0) {
            return CapturedFreeform(mesh, ShadowEye.Placement(0f, 0f), FreeformShadow.describe(mesh, fine))
        }
        val (_, minY, _, maxY) = mesh.bounds()
        val persona = FreeformShadow.describe(mesh, fine)
        val eye = ShadowEye.locate(hand, Shape.RABBIT, caster, theatre.lamp, fine, mesh, height = maxY - minY)
        return CapturedFreeform(mesh, eye, persona)
    }

    /** Screen point (u, v) in stage space. */
    fun onScreen(u: Float, v: Float): Vec3 = theatre.screen.center + theatre.screen.right * u + theatre.screen.up * v

    companion object {
        private val INK = Color4(0.05f, 0.04f, 0.09f, 1f)
        private const val PENUMBRA = 0.016f
    }
}

data class CapturedShadow(val mesh: Mesh2D, val eye: ShadowEye.Placement)
data class CapturedFreeform(val mesh: Mesh2D, val eye: ShadowEye.Placement, val persona: FreeformShadow.Persona)

/** A model whose mesh is replaced every frame. */
private class LiveMesh(parent: Entity, private val material: UnlitMaterial, private val z: Float) {
    private val entity = Entity()
    private var mesh: MeshResource? = null

    init { parent.addChild(entity) }

    fun show(m: Mesh2D) {
        if (m.triangleCount == 0) { hide(); return }
        val model = m.toMeshModel(z)
        val current = mesh
        if (current == null) {
            val created = MeshResource.createWithMeshModel(model, null, "shadow")
            mesh = created
            entity.components.set(ModelComponent(created, material))
        } else {
            current.replaceWithMeshModel(model)
        }
        entity.enabled = true
    }

    fun hide() { entity.enabled = false }
}
