package app.shadowkin.content

import androidx.compose.runtime.mutableStateListOf
import app.shadowkin.core.Gait
import app.shadowkin.core.Mesh2D
import app.shadowkin.core.ShadowEye
import app.shadowkin.core.Shape
import com.pico.spatial.core.math.Color4

/**
 * Keeps the user's created Shadowkin silhouettes alive across Full Space Theatre and
 * the Shared Space Volumetric Diorama window so their paper friends travel with them.
 */
object ShadowkinGallery {
    data class CapturedKin(
        val label: String,
        val mesh: Mesh2D,
        val eye: ShadowEye.Placement,
        val color: Color4,
        val gait: Gait,
        val twoEyes: Boolean,
        val shape: Shape? = null,
    )

    val discovered = mutableStateListOf<Shape>()
    val friends = mutableStateListOf<CapturedKin>()

    fun record(kin: CapturedKin) {
        if (kin.shape != null && kin.shape !in discovered) discovered.add(kin.shape)
        friends.add(kin)
        if (friends.size > 8) friends.removeAt(0)
    }

    fun clearFriends() {
        friends.clear()
    }
}
