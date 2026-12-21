package app.shadowkin.core

import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Synthesizes lightweight, rights-clean mono 16-bit PCM WAV clips for Shadowkin's 3D spatial audio.
 * Mono is intentional: PICO's ObjectAudioComponent spatializes mono sources cleanly in 3D space.
 */
object SoundSynth {
    const val SAMPLE_RATE = 22050

    /** Soft match strike blooming into a warm pentatonic theatre chord. */
    fun matchLantern(): ByteArray {
        val n = (SAMPLE_RATE * 1.35f).toInt()
        val s = FloatArray(n)
        val rng = Random(11)
        var lp = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            // Soft filtered match spark in the first 0.22 s.
            val noise = (rng.nextFloat() * 2f - 1f)
            lp += 0.28f * (noise - lp)
            val matchEnv = if (t < 0.26f) sin((t / 0.26f) * PI).toFloat() * exp(-t * 8f) else 0f
            // Warm pentatonic swell (C4, G4, D5, E5) entering at 0.16 s.
            val ct = (t - 0.16f).coerceAtLeast(0f)
            val chordEnv = if (t > 0.16f) (1f - exp(-ct * 12f)) * exp(-ct * 2.4f) else 0f
            val chord = (
                sin(2 * PI * 261.63 * ct) * 0.32 +
                    sin(2 * PI * 392.00 * ct) * 0.26 +
                    sin(2 * PI * 587.33 * ct) * 0.20 +
                    sin(2 * PI * 659.25 * ct) * 0.14
                ).toFloat()
            s[i] = lp * matchEnv * 0.55f + chord * chordEnv * 0.34f
        }
        return encodeWav(s)
    }

    /** Gentle seamless 3-second warm lantern hum with tiny occasional wick crackles. */
    fun lanternHum(): ByteArray {
        val dur = 3.0f
        val n = (SAMPLE_RATE * dur).toInt()
        val s = FloatArray(n)
        val rng = Random(23)
        var lp = 0f
        // Integer cycles over 3.0 s guarantee a click-free loop boundary.
        val f1 = 110.0 // 330 cycles
        val f2 = 165.0 // 495 cycles
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val noise = rng.nextFloat() * 2f - 1f
            lp += 0.04f * (noise - lp)
            val swell = (0.85 + 0.15 * sin(2 * PI * (1.0 / dur) * t)).toFloat()
            val drone = (sin(2 * PI * f1 * t) * 0.10 + sin(2 * PI * f2 * t) * 0.05).toFloat() * swell
            val crackle = if (rng.nextFloat() < 0.00055f) (rng.nextFloat() * 2f - 1f) * 0.14f else 0f
            s[i] = (drone + lp * 0.08f + crackle) * 0.45f
        }
        return encodeWav(s)
    }

    /** Rising warm crystalline shimmer heard while holding a shadow shape (0..0.7 s). */
    fun holdShimmer(): ByteArray {
        val n = (SAMPLE_RATE * 0.80f).toInt()
        val s = FloatArray(n)
        val rng = Random(37)
        var bp = 0f
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val u = (t / 0.80f).coerceIn(0f, 1f)
            val freq = 330.0 + 330.0 * u * u
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val env = sin(u * PI).toFloat() * (0.35f + 0.65f * u)
            val noise = rng.nextFloat() * 2f - 1f
            bp += 0.16f * (noise - bp)
            val tone = (sin(phase) * 0.55 + sin(phase * 2.0) * 0.18).toFloat()
            s[i] = (tone * 0.26f + bp * 0.12f) * env
        }
        return encodeWav(s)
    }

    /** Two-stage awakening: celesta eye-pop chime followed by a crisp paper peel whoosh. */
    fun awakenPeel(): ByteArray {
        val n = (SAMPLE_RATE * 0.78f).toInt()
        val s = FloatArray(n)
        val rng = Random(53)
        var lp = 0f
        var hp = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            // Bright wooden celesta double-ding during awakening (0.0..0.38 s).
            val d1 = exp(-t * 11f) * (sin(2 * PI * 587.33 * t) * 0.5 + sin(2 * PI * 1174.66 * t) * 0.2).toFloat()
            val t2 = (t - 0.11f).coerceAtLeast(0f)
            val d2 = if (t > 0.11f) exp(-t2 * 9f) * (sin(2 * PI * 880.0 * t2) * 0.55 + sin(2 * PI * 1760.0 * t2) * 0.18).toFloat() else 0f

            // Paper peel rustle & lift whoosh starting around 0.30 s.
            val noise = rng.nextFloat() * 2f - 1f
            lp += 0.22f * (noise - lp)
            hp = noise - lp
            val pt = (t - 0.28f).coerceAtLeast(0f)
            val peelEnv = if (t > 0.28f && pt < 0.48f) sin((pt / 0.48f) * PI).toFloat() * exp(-pt * 2.2f) else 0f
            val rustle = (hp * 0.48f + lp * 0.35f) * peelEnv
            s[i] = (d1 * 0.34f + d2 * 0.38f + rustle * 0.60f).coerceIn(-0.95f, 0.95f)
        }
        return encodeWav(s)
    }

    /** Soft papery landing pat when a creature touches down on the room floor. */
    fun landThump(): ByteArray {
        val n = (SAMPLE_RATE * 0.26f).toInt()
        val s = FloatArray(n)
        val rng = Random(71)
        var lp = 0f
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val freq = 145.0 * exp(-t * 9.0) + 58.0
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val thump = sin(phase).toFloat() * exp(-t * 18f)
            val noise = rng.nextFloat() * 2f - 1f
            lp += 0.30f * (noise - lp)
            val pat = lp * exp(-t * 28f)
            s[i] = (thump * 0.45f + pat * 0.25f)
        }
        return encodeWav(s)
    }

    /** Cheerful rising double-chirp when a creature is petted or called over. */
    fun petChirp(): ByteArray {
        val n = (SAMPLE_RATE * 0.36f).toInt()
        val s = FloatArray(n)
        var p1 = 0.0
        var p2 = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val f1 = 620.0 + 280.0 * (t / 0.14f).coerceIn(0f, 1f)
            p1 += 2.0 * PI * f1 / SAMPLE_RATE
            val e1 = if (t < 0.15f) sin((t / 0.15f) * PI).toFloat() else 0f

            val t2 = (t - 0.14f).coerceAtLeast(0f)
            val f2 = 780.0 + 440.0 * (t2 / 0.18f).coerceIn(0f, 1f)
            p2 += 2.0 * PI * f2 / SAMPLE_RATE
            val e2 = if (t in 0.14f..0.34f) sin(((t - 0.14f) / 0.20f) * PI).toFloat() else 0f
            s[i] = (sin(p1).toFloat() * e1 * 0.30f + sin(p2).toFloat() * e2 * 0.36f)
        }
        return encodeWav(s)
    }

    /** Species-distinct subtle 3D voice emitted from a creature's position as it roams. */
    fun speciesVoice(shape: Shape): ByteArray = when (shape) {
        Shape.RABBIT -> synthSweep(0.24f, 240.0, 520.0, harmonics = 0.15f, doubleBeat = true)
        Shape.FOX -> synthSweep(0.28f, 520.0, 960.0, harmonics = 0.28f, doubleBeat = false)
        Shape.DOG -> synthSweep(0.30f, 280.0, 175.0, harmonics = 0.35f, doubleBeat = true)
        Shape.DUCK -> synthQuack()
        Shape.SWAN -> synthFlute(0.55f, 523.25, 659.25)
        Shape.SPIDER -> synthScuttle()
    }

    private fun synthSweep(dur: Float, fStart: Double, fEnd: Double, harmonics: Float, doubleBeat: Boolean): ByteArray {
        val n = (SAMPLE_RATE * dur).toInt()
        val s = FloatArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val u = (t / dur).coerceIn(0f, 1f)
            val beatU = if (doubleBeat) (u * 2f) % 1f else u
            val freq = fStart + (fEnd - fStart) * beatU
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val env = sin(beatU * PI).toFloat() * exp(-beatU * 2.2f)
            val wave = sin(phase).toFloat() + harmonics * sin(phase * 2.0).toFloat()
            s[i] = wave * env * 0.32f
        }
        return encodeWav(s)
    }

    private fun synthQuack(): ByteArray {
        val n = (SAMPLE_RATE * 0.34f).toInt()
        val s = FloatArray(n)
        var p = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val u = ((t / 0.34f) * 2f) % 1f
            val env = sin(u * PI).toFloat() * exp(-u * 2.8f)
            val f = 340.0 - 95.0 * u
            p += 2.0 * PI * f / SAMPLE_RATE
            // Nasal odd+even harmonics approximate a cute wooden duck call.
            val wave = (sin(p) * 0.45 + sin(p * 2.0) * 0.35 + sin(p * 3.0) * 0.25 + sin(p * 4.0) * 0.12).toFloat()
            s[i] = wave * env * 0.30f
        }
        return encodeWav(s)
    }

    private fun synthFlute(dur: Float, f1: Double, f2: Double): ByteArray {
        val n = (SAMPLE_RATE * dur).toInt()
        val s = FloatArray(n)
        var p = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val u = (t / dur).coerceIn(0f, 1f)
            val f = f1 + (f2 - f1) * smoothstep(u) + 3.5 * sin(2.0 * PI * 5.2 * t)
            p += 2.0 * PI * f / SAMPLE_RATE
            val env = sin(u * PI).toFloat()
            s[i] = (sin(p) * 0.65 + sin(p * 2.0) * 0.12).toFloat() * env * 0.28f
        }
        return encodeWav(s)
    }

    private fun synthScuttle(): ByteArray {
        val n = (SAMPLE_RATE * 0.36f).toInt()
        val s = FloatArray(n)
        val taps = floatArrayOf(0.00f, 0.07f, 0.14f, 0.21f, 0.28f)
        val freqs = doubleArrayOf(920.0, 1180.0, 980.0, 1260.0, 1040.0)
        for (k in taps.indices) {
            val start = (taps[k] * SAMPLE_RATE).toInt()
            val len = (0.045f * SAMPLE_RATE).toInt()
            for (j in 0 until len) {
                val idx = start + j
                if (idx >= n) break
                val lt = j.toFloat() / SAMPLE_RATE
                s[idx] += sin(2.0 * PI * freqs[k] * lt).toFloat() * exp(-lt * 65f) * 0.34f
            }
        }
        return encodeWav(s)
    }

    /** Encodes normalized [-1, 1] mono float samples as a standard 44-byte-header 16-bit PCM WAV. */
    fun encodeWav(samples: FloatArray, sampleRate: Int = SAMPLE_RATE): ByteArray {
        val dataBytes = samples.size * 2
        val out = ByteArrayOutputStream(44 + dataBytes)
        fun str(v: String) = v.forEach { out.write(it.code) }
        fun i32(v: Int) {
            out.write(v and 0xFF)
            out.write((v ushr 8) and 0xFF)
            out.write((v ushr 16) and 0xFF)
            out.write((v ushr 24) and 0xFF)
        }
        fun i16(v: Int) {
            out.write(v and 0xFF)
            out.write((v ushr 8) and 0xFF)
        }
        str("RIFF"); i32(36 + dataBytes); str("WAVE")
        str("fmt "); i32(16); i16(1); i16(1); i32(sampleRate); i32(sampleRate * 2); i16(2); i16(16)
        str("data"); i32(dataBytes)
        for (v in samples) {
            val q = (v.coerceIn(-1f, 1f) * 32767f).toInt().coerceIn(-32768, 32767)
            i16(q)
        }
        return out.toByteArray()
    }
}
