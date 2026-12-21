package app.shadowkin.core

import kotlin.math.abs

/**
 * Brings *any* expressive hand silhouette to life—even shapes outside the six named recipes—
 * completely offline by reading the cast shadow's geometry (wingspan, peaks, solidity, stance).
 */
object FreeformShadow {
    data class Persona(
        val name: String,
        val gait: Gait,
        val red: Float,
        val green: Float,
        val blue: Float,
        val twoEyes: Boolean = false,
    )

    /** Reads geometric silhouette cues from [shadow] and [grid] to pick a fitting name, color, and gait. */
    fun describe(shadow: Mesh2D, grid: ShadowGrid): Persona {
        val (minX, minY, maxX, maxY) = shadow.bounds()
        val w = (maxX - minX).coerceAtLeast(1e-4f)
        val h = (maxY - minY).coerceAtLeast(1e-4f)
        val aspect = h / w
        val solidity = (shadow.area() / (w * h)).coerceIn(0f, 1f)
        val peaks = countTopPeaks(grid, minX, maxX, minY, maxY)

        return when {
            aspect < 0.72f && solidity < 0.56f -> Persona(
                name = "Night Moth",
                gait = Gait(0.26f, 1.4f, 0.075f, 7f, Gait.Kind.GLIDE, 0.9f..2.2f),
                red = 0.76f, green = 0.68f, blue = 0.95f,
            )
            aspect < 0.75f -> Persona(
                name = "Shadow Crab",
                gait = Gait(0.36f, 3.2f, 0.012f, 8f, Gait.Kind.SCUTTLE, 0.5f..1.8f),
                red = 0.90f, green = 0.44f, blue = 0.42f,
                twoEyes = true,
            )
            peaks >= 2 && aspect >= 1.15f -> Persona(
                name = "Horned Sprite",
                gait = Gait(0.44f, 1.8f, 0.095f, 3f, Gait.Kind.HOP, 0.7f..2.2f),
                red = 0.92f, green = 0.56f, blue = 0.74f,
            )
            peaks >= 2 -> Persona(
                name = "Little Dragon",
                gait = Gait(0.48f, 2.3f, 0.045f, 5f, Gait.Kind.TROT, 0.7f..2.0f),
                red = 0.94f, green = 0.46f, blue = 0.34f,
            )
            aspect > 1.55f -> Persona(
                name = "Tower Kin",
                gait = Gait(0.30f, 1.5f, 0.07f, 4f, Gait.Kind.HOP, 1.0f..2.6f),
                red = 0.66f, green = 0.88f, blue = 0.78f,
            )
            solidity < 0.52f -> Persona(
                name = "Sky Dancer",
                gait = Gait(0.24f, 1.1f, 0.065f, 5f, Gait.Kind.GLIDE, 1.0f..2.5f),
                red = 0.56f, green = 0.84f, blue = 0.94f,
            )
            else -> Persona(
                name = "Pebble Critter",
                gait = Gait(0.28f, 2.1f, 0.02f, 10f, Gait.Kind.WADDLE, 1.0f..2.6f),
                red = 0.95f, green = 0.78f, blue = 0.48f,
            )
        }
    }

    /** Counts distinct local maxima along the silhouette's upper profile (ears, horns, wings). */
    private fun countTopPeaks(grid: ShadowGrid, minX: Float, maxX: Float, minY: Float, maxY: Float): Int {
        val bins = 18
        val top = FloatArray(bins) { -1f }
        val spanX = (maxX - minX).coerceAtLeast(1e-4f)
        val spanY = (maxY - minY).coerceAtLeast(1e-4f)
        for (b in 0 until bins) {
            val u = minX + (b + 0.5f) / bins * spanX
            for (step in 16 downTo 0) {
                val frac = step / 16f
                val v = minY + frac * spanY
                if (grid.sample(u, v) >= 0f) {
                    top[b] = frac
                    break
                }
            }
        }
        var peaks = 0
        var inPeak = false
        for (b in 1 until bins - 1) {
            val h = top[b]
            if (h > 0.62f && h >= top[b - 1] && h >= top[b + 1] && (h - minOf(top[b - 1], top[b + 1]) > 0.07f || !inPeak)) {
                if (!inPeak) {
                    peaks++
                    inPeak = true
                }
            } else if (h < 0.54f) {
                inPeak = false
            }
        }
        return peaks
    }
}

/**
 * Watches for any steady, expressive hand silhouette that isn't a relaxed open hand and isn't
 * already matching one of the six named shapes. Holding steady for [holdSeconds] fires once.
 */
class FreeformTracker(
    private val holdSeconds: Float = 1.35f,
    private val maxDriftMeters: Float = 0.028f,
) {
    private var anchorWrist: Vec3? = null
    private var anchorTip: Vec3? = null
    private var held = 0f
    private var cooldown = false

    /** 0..1 steady-hold progress while imagining a custom silhouette. */
    val progress: Float get() = if (cooldown) 0f else (held / holdSeconds).coerceIn(0f, 1f)

    /** True once the user has started holding a custom silhouette steadily. */
    val imagining: Boolean get() = !cooldown && held > 0.25f

    /** Returns the steady [HandFrame] on the exact frame it completes a freeform hold, else null. */
    fun update(hands: List<HandFrame>, namedHolding: Boolean, lightDirFor: (HandFrame) -> Vec3, dt: Float): HandFrame? {
        if (namedHolding || hands.isEmpty()) {
            reset()
            return null
        }
        val hand = hands.first()
        val f = HandFeatures.of(hand)
        val facing = abs(f.palmNormal dot lightDirFor(hand)) > 0.30f
        val relaxedOpen = Finger.entries.all { f.straight(it) > 0.84f } &&
            f.spreads[0] < 15f && f.spreads[1] < 15f && f.spreads[2] < 15f
        if (!facing || relaxedOpen) {
            reset()
            return null
        }

        val wrist = hand[Joint.WRIST]
        val tip = hand[Joint.MIDDLE_TIP]
        val aw = anchorWrist
        val at = anchorTip
        if (aw == null || at == null) {
            anchorWrist = wrist
            anchorTip = tip
            held = 0f
            return null
        }
        if (wrist.distanceTo(aw) > maxDriftMeters || tip.distanceTo(at) > maxDriftMeters * 1.4f) {
            // Moved enough to start a fresh shape (also clears cooldown after a previous release).
            anchorWrist = wrist
            anchorTip = tip
            held = 0f
            cooldown = false
            return null
        }
        if (cooldown) return null

        held += dt
        if (held >= holdSeconds) {
            cooldown = true
            held = 0f
            return hand
        }
        return null
    }

    fun reset() {
        anchorWrist = null
        anchorTip = null
        held = 0f
        cooldown = false
    }
}
