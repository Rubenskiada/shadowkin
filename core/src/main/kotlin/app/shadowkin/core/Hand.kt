package app.shadowkin.core

/**
 * The 26 hand joints, in the same order and with the same names as
 * `com.pico.spatial.tracking.hand.HandJoint.Index` (OpenXR layout).
 * PROXIMAL is the knuckle (MCP), INTERMEDIATE the middle joint (PIP), DISTAL the last joint (DIP).
 */
enum class Joint {
    PALM, WRIST,
    THUMB_METACARPAL, THUMB_PROXIMAL, THUMB_DISTAL, THUMB_TIP,
    INDEX_METACARPAL, INDEX_PROXIMAL, INDEX_INTERMEDIATE, INDEX_DISTAL, INDEX_TIP,
    MIDDLE_METACARPAL, MIDDLE_PROXIMAL, MIDDLE_INTERMEDIATE, MIDDLE_DISTAL, MIDDLE_TIP,
    RING_METACARPAL, RING_PROXIMAL, RING_INTERMEDIATE, RING_DISTAL, RING_TIP,
    LITTLE_METACARPAL, LITTLE_PROXIMAL, LITTLE_INTERMEDIATE, LITTLE_DISTAL, LITTLE_TIP,
}

enum class Side { LEFT, RIGHT }

/** The four long fingers; each knows its knuckle→tip joint chain. */
enum class Finger(val proximal: Joint, val intermediate: Joint, val distal: Joint, val tip: Joint) {
    INDEX(Joint.INDEX_PROXIMAL, Joint.INDEX_INTERMEDIATE, Joint.INDEX_DISTAL, Joint.INDEX_TIP),
    MIDDLE(Joint.MIDDLE_PROXIMAL, Joint.MIDDLE_INTERMEDIATE, Joint.MIDDLE_DISTAL, Joint.MIDDLE_TIP),
    RING(Joint.RING_PROXIMAL, Joint.RING_INTERMEDIATE, Joint.RING_DISTAL, Joint.RING_TIP),
    LITTLE(Joint.LITTLE_PROXIMAL, Joint.LITTLE_INTERMEDIATE, Joint.LITTLE_DISTAL, Joint.LITTLE_TIP),
}

/** One tracked hand at one instant: 26 joint positions in world space (meters, +Y up). */
class HandFrame(val side: Side, val joints: List<Vec3>, val timeMs: Long = 0L) {
    init {
        require(joints.size == Joint.entries.size) { "expected ${Joint.entries.size} joints, got ${joints.size}" }
    }

    operator fun get(j: Joint): Vec3 = joints[j.ordinal]
}

/**
 * Drops a hand whose joints have not changed for [maxStillMs]. The emulator keeps repeating a lost hand's
 * last pose (and parks unseen hands at rest), while a tracked hand always jitters a little.
 */
class StaleHands(private val maxStillMs: Long = 300) {
    private val last = arrayOfNulls<List<Vec3>>(Side.entries.size)
    private val since = LongArray(Side.entries.size)

    fun filter(hands: List<HandFrame>): List<HandFrame> = hands.filter { h ->
        val i = h.side.ordinal
        if (h.joints != last[i]) { last[i] = h.joints; since[i] = h.timeMs }
        h.timeMs - since[i] < maxStillMs
    }
}
