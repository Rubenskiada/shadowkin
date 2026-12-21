package app.shadowkin.core

import kotlin.math.abs

/**
 * Interprets natural hand gestures aimed at roaming creatures (outside shadow-casting poses):
 * - Reaching close to a creature pets it.
 * - Holding an open hand low beckons the nearest creature over.
 * - A brisk sideways wave playfully scatters creatures to new spots.
 */
class HandInteract {
    private val prevPalm = HashMap<Side, Vec3>()
    private var beckonHeld = 0f
    private var beckonCooldown = 0f
    private var waveCooldown = 0f

    sealed interface Action {
        data class Pet(val creatureIndex: Int, val point: Vec3) : Action
        data class Beckon(val creatureIndex: Int, val floorSpot: Vec3) : Action
        data object WaveScatter : Action
    }

    /** Lightweight snapshot of a roaming creature for interaction checks. */
    data class Roamer(val index: Int, val position: Vec3, val height: Float, val canPet: Boolean)

    fun update(
        hands: List<HandFrame>,
        roamers: List<Roamer>,
        holdingShadow: Boolean,
        dt: Float,
    ): List<Action> {
        beckonCooldown = (beckonCooldown - dt).coerceAtLeast(0f)
        waveCooldown = (waveCooldown - dt).coerceAtLeast(0f)
        if (hands.isEmpty() || roamers.isEmpty()) {
            if (hands.isEmpty()) prevPalm.clear()
            beckonHeld = 0f
            return emptyList()
        }

        val actions = ArrayList<Action>()
        var sawLowOpen = false
        var lowPalm = Vec3.ZERO

        for (h in hands) {
            val palm = h[Joint.PALM]
            val tip = h[Joint.INDEX_TIP]
            val prev = prevPalm.put(h.side, palm)

            // 1. Direct touch / petting when a hand reaches near a roaming creature.
            for (r in roamers) {
                if (!r.canPet) continue
                val center = r.position + Vec3(0f, r.height * 0.55f, 0f)
                if (palm.distanceTo(center) < PET_RADIUS || tip.distanceTo(center) < PET_RADIUS) {
                    actions += Action.Pet(r.index, center)
                }
            }

            // Skip beckon/wave while the user is actively holding a shadow puppet shape.
            if (holdingShadow) continue

            val f = HandFeatures.of(h)
            val openHand = Finger.entries.all { f.straight(it) > 0.78f }
            if (openHand && prev != null && dt > 1e-4f && waveCooldown <= 0f) {
                val vx = abs(palm.x - prev.x) / dt
                if (vx > WAVE_SPEED && palm.y < 1.35f) {
                    actions += Action.WaveScatter
                    waveCooldown = 2.0f
                }
            }
            if (openHand && palm.y < BECKON_MAX_Y) {
                sawLowOpen = true
                lowPalm = palm
            }
        }

        // 2. Beckon: hold an open hand low for 0.35 s to invite the nearest creature over.
        if (sawLowOpen && !holdingShadow && beckonCooldown <= 0f) {
            beckonHeld += dt
            if (beckonHeld >= BECKON_HOLD) {
                val floorSpot = Vec3(
                    lowPalm.x.coerceIn(-0.85f, 0.85f),
                    0f,
                    (lowPalm.z - 0.38f).coerceIn(-1.45f, -0.68f),
                )
                val nearest = roamers.minByOrNull { it.position.distanceTo(floorSpot) }
                if (nearest != null) {
                    actions += Action.Beckon(nearest.index, floorSpot)
                    beckonCooldown = 2.2f
                }
                beckonHeld = 0f
            }
        } else {
            beckonHeld = 0f
        }

        return actions
    }

    fun reset() {
        prevPalm.clear()
        beckonHeld = 0f
        beckonCooldown = 0f
        waveCooldown = 0f
    }

    companion object {
        const val PET_RADIUS = 0.28f
        const val BECKON_MAX_Y = 1.05f
        const val BECKON_HOLD = 0.35f
        const val WAVE_SPEED = 1.15f
    }
}
