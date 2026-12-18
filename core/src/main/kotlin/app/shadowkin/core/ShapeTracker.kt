package app.shadowkin.core

import kotlin.math.exp

/**
 * Turns noisy per-frame scores into one calm decision: smooth the scores, pick a candidate,
 * and confirm it only after the hand has held it for [holdSeconds]. After a confirmation the
 * same shape cannot fire again until the hand has clearly left it, so one pose makes one creature.
 */
class ShapeTracker(
    private val holdSeconds: Float = 0.7f,
    private val enter: Float = 0.6f,
    private val release: Float = 0.35f,
    private val smoothingSeconds: Float = 0.12f,
) {
    private val smoothed = FloatArray(Shape.entries.size)
    private var held = 0f
    private var lastFired: Shape? = null

    /** The shape currently being held, or null. */
    var candidate: Shape? = null
        private set

    /** 0..1 how far the hold has come; drives the shadow's glow. */
    val progress: Float get() = if (candidate == null) 0f else (held / holdSeconds).coerceIn(0f, 1f)

    fun score(s: Shape) = smoothed[s.ordinal]

    /** Feed one frame; returns the shape confirmed on this frame, if any. Pass null scores when no hand is seen. */
    fun update(scores: FloatArray?, dt: Float): Shape? {
        val a = 1f - exp(-dt / smoothingSeconds)
        for (i in smoothed.indices) smoothed[i] += a * ((scores?.get(i) ?: 0f) - smoothed[i])

        lastFired?.let { if (smoothed[it.ordinal] < release) lastFired = null }

        val bi = ShapeClassifier.best(smoothed)
        var next = if (bi >= 0 && smoothed[bi] >= enter) Shape.entries[bi] else null
        if (next == lastFired) next = null
        val cur = candidate
        if (next == null && cur != null && smoothed[cur.ordinal] >= release) {
            held += dt // hysteresis: a short dip below `enter` keeps the hold going
        } else if (next != cur) {
            candidate = next
            held = 0f
        } else if (next != null) {
            held += dt
        }

        val c = candidate ?: return null
        if (held >= holdSeconds) {
            lastFired = c
            candidate = null
            held = 0f
            return c
        }
        return null
    }

    fun reset() {
        smoothed.fill(0f)
        held = 0f
        candidate = null
        lastFired = null
    }
}
