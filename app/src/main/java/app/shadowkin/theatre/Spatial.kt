package app.shadowkin.theatre

import app.shadowkin.core.HandFrame
import app.shadowkin.core.Joint
import app.shadowkin.core.Mesh2D
import app.shadowkin.core.Mesh3D
import app.shadowkin.core.Side
import app.shadowkin.core.Vec3
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MaterialTextureParameter
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.tracking.hand.HandPose
import kotlin.math.sqrt

// The one place where Shadowkin's plain-Kotlin core meets the PICO Spatial SDK types.

fun Vec3.toVector3() = Vector3(x, y, z)

private val picoJoints = Joint.entries.map { HandJoint.Index.valueOf(it.name) }

fun HandPose.toFrame(side: Side, timeMs: Long): HandFrame =
    HandFrame(side, picoJoints.map { idx -> this[idx].position.let { Vec3(it.x, it.y, it.z) } }, timeMs)

/** The flat shadow as a mesh in its screen's plane, lifted [z] toward the audience to sit on the paper. */
fun Mesh2D.toMeshModel(z: Float): MeshModel {
    val pos = ArrayList<Vector3>(vertexCount)
    for (k in 0 until vertexCount) pos += Vector3(positions[2 * k], positions[2 * k + 1], z)
    val normal = Vector3(0f, 0f, 1f)
    return MeshModel(pos, indices.asList(), List(vertexCount) { normal })
}

fun Mesh3D.toMeshModel(): MeshModel {
    val uv0 = ArrayList<Vector2>(vertexCount)
    for (k in 0 until vertexCount) uv0 += Vector2(uvs[2 * k], uvs[2 * k + 1])
    return MeshModel(
        positions = Vector3.fromFloatArray(positions),
        triangleIndices = indices.asList(),
        normals = Vector3.fromFloatArray(normals),
        uv0 = uv0,
    )
}

fun Entity.transform(): TransformComponent =
    components[TransformComponent::class.java] ?: TransformComponent().also { components.set(it) }

fun Entity.place(position: Vec3, yawDeg: Float = 0f, pitchDeg: Float = 0f, rollDeg: Float = 0f, scale: Vector3 = Vector3(1f)): Entity {
    transform().setPosition(position.toVector3()).setEulerAngles(EulerAngles(pitchDeg, yawDeg, rollDeg)).setScaleVector(scale)
    return this
}

/** Rotation turning +Y onto [dir]; used to lay capsules along bones. */
fun rotationFromUp(dir: Vec3): Quat {
    val d = dir.normalized()
    val dot = d.y
    if (dot < -0.9999f) return Quat(1f, 0f, 0f, 0f) // straight down: half turn about X
    val axis = Vec3.UP cross d
    val w = 1f + dot
    val len = sqrt(axis.x * axis.x + axis.y * axis.y + axis.z * axis.z + w * w)
    return Quat(axis.x / len, axis.y / len, axis.z / len, w / len)
}

fun color(r: Float, g: Float, b: Float, a: Float = 1f) = Color4(r, g, b, a)

/** Flat paper colour. Unlit on purpose: physically based materials crash the PICO emulator's Intel GPU path. */
fun paperMaterial(c: Color4, texture: TextureResource? = null): UnlitMaterial =
    UnlitMaterial.create(BlendingMode.OPAQUE).apply {
        setBaseColor(c)
        if (texture != null) setBaseColorTextureParameter(MaterialTextureParameter(texture))
    }

fun inkMaterial(c: Color4, opacity: Float, texture: TextureResource? = null, depthWrite: Boolean = true): UnlitMaterial =
    UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
        setBaseColor(c)
        setOpacity(opacity)
        setCullingMode(MaterialCullingMode.NONE)
        setDepthWrite(depthWrite)
        if (texture != null) setBaseColorTextureParameter(MaterialTextureParameter(texture))
    }

/** Additive luminous glow for lamplight dust motes, lantern aura, and awakening sparks. */
fun glowMaterial(c: Color4, opacity: Float, texture: TextureResource): UnlitMaterial =
    UnlitMaterial.create(BlendingMode.ADD).apply {
        setBaseColor(c)
        setOpacity(opacity)
        setCullingMode(MaterialCullingMode.NONE)
        setDepthWrite(false)
        setBaseColorTextureParameter(MaterialTextureParameter(texture))
    }
