package app.shadowkin.core

import java.io.Reader
import java.io.Writer

/**
 * Plain-text recording of hand frames, one per line: `timeMs side x y z ×26`.
 * The app records real tracking with it; tests replay the recordings as fixtures.
 * Lines starting with `#` are comments.
 */
object FrameLog {
    const val HEADER = "# shadowkin hand frames v1: timeMs side(L|R) then x y z for each of 26 joints, meters"

    fun write(frames: Iterable<HandFrame>, out: Writer) {
        out.write(HEADER)
        out.write("\n")
        for (f in frames) out.write(line(f) + "\n")
    }

    fun line(f: HandFrame): String = buildString {
        append(f.timeMs).append(' ').append(if (f.side == Side.LEFT) 'L' else 'R')
        for (p in f.joints) append(' ').append(p.x).append(' ').append(p.y).append(' ').append(p.z)
    }

    fun read(input: Reader): List<HandFrame> = input.readLines().mapIndexedNotNull { n, raw ->
        val s = raw.trim()
        if (s.isEmpty() || s.startsWith("#")) return@mapIndexedNotNull null
        val parts = s.split(' ')
        require(parts.size == 2 + 3 * Joint.entries.size) { "line ${n + 1}: expected ${2 + 3 * Joint.entries.size} fields, got ${parts.size}" }
        val side = when (parts[1]) { "L" -> Side.LEFT; "R" -> Side.RIGHT; else -> error("line ${n + 1}: side must be L or R") }
        val joints = List(Joint.entries.size) { j ->
            Vec3(parts[2 + 3 * j].toFloat(), parts[3 + 3 * j].toFloat(), parts[4 + 3 * j].toFloat())
        }
        HandFrame(side, joints, parts[0].toLong())
    }
}
