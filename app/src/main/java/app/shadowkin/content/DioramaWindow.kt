package app.shadowkin.content

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.shadowkin.DIORAMA_WINDOW_ID
import app.shadowkin.THEATRE_STAGE_ID
import app.shadowkin.core.PaperCutout
import app.shadowkin.core.Vec3
import app.shadowkin.theatre.TheatreTextures
import app.shadowkin.theatre.color
import app.shadowkin.theatre.glowMaterial
import app.shadowkin.theatre.paperMaterial
import app.shadowkin.theatre.place
import app.shadowkin.theatre.toMeshModel
import app.shadowkin.theatre.transform
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.platform.ability.UpperLimbRenderMode
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.StageStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.launch

/**
 * Shared Space companion diorama: lets the paper Shadowkin you created today live beside
 * your other PICO OS 6 apps on a miniature lantern-lit walnut tabletop stage.
 */
@Composable
fun DioramaWindow() {
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
    val friends = ShadowkinGallery.friends

    DisposableEffect(Unit) {
        onDispose { DioramaSystem.active = null }
    }

    Box(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(32.dp))
            .background(Color(0xCC16111F))
            .padding(20.dp),
    ) {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("Shadowkin · Shared Space", color = Color(0xFFFFE2B0), style = PicoTheme.typography.titleLarge)
                    Text(
                        if (friends.isEmpty()) "Make a shadow in the Theatre and bring it here."
                        else "${friends.size} paper friend${if (friends.size == 1) "" else "s"} strolling beside your apps.",
                        color = Color(0xFFD9CCE6),
                        style = PicoTheme.typography.bodyMedium,
                    )
                }
                Button(
                    onClick = {
                        scope.launch {
                            navigator.openStage(
                                THEATRE_STAGE_ID,
                                style = StageStyle.Mixed,
                                upperLimbRenderMode = UpperLimbRenderMode.Visible,
                            )
                            navigator.closeWindowContainer(DIORAMA_WINDOW_ID)
                        }
                    },
                ) {
                    Text("Open Theatre")
                }
            }

            SpatialView(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                initial = { content, _ ->
                    val root = Entity()
                    content.addEntity(root)
                    val scene = DioramaScene(root, friends.toList())
                    DioramaSystem.active = scene
                    DioramaSystem.ensureRegistered()
                },
            )
        }
    }
}

internal class DioramaScene(root: Entity, friends: List<ShadowkinGallery.CapturedKin>) {
    private val textures = TheatreTextures()
    private val figures = ArrayList<OrbitFigure>()
    private val lanternCore: Entity
    private var clock = 0f

    init {
        val stageY = -0.14f
        // Miniature walnut tabletop disc + warm golden lamplight pool.
        root.addChild(
            ModelEntity(MeshResource.createCylinder(0.018f, 0.24f), paperMaterial(color(1f, 1f, 1f), textures.wood))
                .place(Vec3(0f, stageY, 0f)),
        )
        root.addChild(
            ModelEntity(MeshResource.createPlane(0.42f, 0.42f), glowMaterial(color(1f, 0.80f, 0.44f), 0.34f, textures.softGlow))
                .place(Vec3(0f, stageY + 0.011f, 0f), pitchDeg = -90f),
        )
        // Center miniature glowing lantern.
        lanternCore = ModelEntity(MeshResource.createSphere(0.022f), paperMaterial(color(1f, 0.90f, 0.62f)))
            .place(Vec3(0f, stageY + 0.055f, 0f))
        root.addChild(lanternCore)
        root.addChild(
            ModelEntity(MeshResource.createPlane(0.18f, 0.18f), glowMaterial(color(1f, 0.84f, 0.48f), 0.42f, textures.softGlow))
                .place(Vec3(0f, stageY + 0.055f, 0f)),
        )

        // Miniature extruded paper cutouts of every friend the user created.
        val count = friends.size.coerceAtLeast(1)
        for (i in friends.indices) {
            val f = friends[i]
            val solid = PaperCutout.extrude(f.mesh, height = 0.11f, thickness = 0.0025f)
            val holder = Entity()
            val model = Entity()
            model.components.set(
                ModelComponent(
                    MeshResource.createWithMeshModel(solid.toMeshModel(), null, "mini_${f.label}"),
                    paperMaterial(f.color, textures.cutoutPaper),
                ),
            )
            holder.addChild(model)
            root.addChild(holder)
            val radius = 0.09f + (i % 2) * 0.055f
            val phase = (i.toFloat() / count) * 2f * PI.toFloat()
            val speed = 0.45f + (i % 3) * 0.18f
            figures += OrbitFigure(holder, radius, stageY + 0.011f, phase, speed, f.gait.lift * 0.25f)
        }
    }

    fun tick(dt: Float) {
        clock += dt
        val pulse = 1f + 0.06f * sin(clock * 7.2f)
        lanternCore.transform().setScaleVector(Vector3(pulse))
        for (fig in figures) {
            val a = fig.phase + clock * fig.speed
            val hop = abs(sin(clock * 4.5f + fig.phase)) * fig.hop
            val x = cos(a) * fig.radius
            val z = sin(a) * fig.radius
            val yaw = Math.toDegrees(-a.toDouble()).toFloat()
            fig.entity.transform()
                .setPosition(Vector3(x, fig.floorY + hop, z))
                .setEulerAngles(EulerAngles(0f, yaw, 4f * sin(clock * 5f + fig.phase)))
        }
    }

    private class OrbitFigure(
        val entity: Entity,
        val radius: Float,
        val floorY: Float,
        val phase: Float,
        val speed: Float,
        val hop: Float,
    )
}

class DioramaSystem : System() {
    override fun update(context: SceneUpdateContext) {
        active?.tick(context.deltaTime.coerceIn(0f, 0.1f))
    }

    companion object {
        private var registered = false

        @Volatile
        internal var active: DioramaScene? = null

        fun ensureRegistered() {
            if (!registered) { register(DioramaSystem::class.java); registered = true }
        }
    }
}
