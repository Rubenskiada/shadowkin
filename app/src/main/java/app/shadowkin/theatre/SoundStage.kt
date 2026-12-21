package app.shadowkin.theatre

import android.content.Context
import android.util.Log
import app.shadowkin.core.Shape
import app.shadowkin.core.SoundSynth
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.audio.AmbisonicsType
import com.pico.spatial.core.ecs.audio.AudioPlayerController
import com.pico.spatial.core.ecs.audio.AudioResourceConfig
import com.pico.spatial.core.ecs.resource.AudioResource
import java.io.File

/**
 * Synthesizes Shadowkin's procedural WAV clips into app cache once and plays them through PICO's
 * 3D ObjectAudioComponent so every lantern crackle, paper peel and creature chirp is spatialized.
 */
class SoundStage(context: Context) {
    private val resources = ArrayList<AudioResource>()
    private val active = ArrayList<AudioPlayerController>()
    private var lanternLoop: AudioPlayerController? = null
    private var holdController: AudioPlayerController? = null

    private val matchLantern: AudioResource?
    private val lanternHum: AudioResource?
    private val holdShimmer: AudioResource?
    private val awakenPeel: AudioResource?
    private val landThump: AudioResource?
    private val petChirp: AudioResource?
    private val voices: Map<Shape, AudioResource?>

    var muted: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (value) {
                runCatching { lanternLoop?.pause() }
                stopHold()
            } else {
                runCatching { lanternLoop?.resume() }
            }
        }

    init {
        val dir = File(context.cacheDir, "shadowkin_audio_v1").apply { mkdirs() }
        matchLantern = loadClip(dir, "match_lantern", loop = false) { SoundSynth.matchLantern() }
        lanternHum = loadClip(dir, "lantern_hum", loop = true) { SoundSynth.lanternHum() }
        holdShimmer = loadClip(dir, "hold_shimmer", loop = false) { SoundSynth.holdShimmer() }
        awakenPeel = loadClip(dir, "awaken_peel", loop = false) { SoundSynth.awakenPeel() }
        landThump = loadClip(dir, "land_thump", loop = false) { SoundSynth.landThump() }
        petChirp = loadClip(dir, "pet_chirp", loop = false) { SoundSynth.petChirp() }
        voices = Shape.entries.associateWith { shape ->
            loadClip(dir, "voice_${shape.name.lowercase()}", loop = false) { SoundSynth.speciesVoice(shape) }
        }
    }

    /** Attaches a 3D mono ObjectAudioComponent to [entity] so sounds radiate from its world position. */
    fun attachSpatial(entity: Entity, volume: Float = 0.85f) {
        runCatching {
            if (!entity.components.has(ObjectAudioComponent::class.java)) {
                entity.components.set(ObjectAudioComponent(volume = volume.coerceIn(0f, 1f)))
            }
        }.onFailure { Log.w(TAG, "attachSpatial failed: ${it.message}") }
    }

    fun startAmbience(lantern: Entity) {
        attachSpatial(lantern, volume = 0.65f)
        if (!muted) playOneShot(lantern, matchLantern, volume = 0.72f)
        val hum = lanternHum ?: return
        runCatching {
            val ctrl = lantern.prepareAudio(hum)
            if (ctrl.valid) {
                ctrl.setLoop(true)
                ctrl.setVolume(0.24f)
                if (!muted) ctrl.play()
                lanternLoop = ctrl
            }
        }.onFailure { Log.w(TAG, "lanternHum failed: ${it.message}") }
    }

    fun startHold(screen: Entity) {
        if (muted) return
        stopHold()
        attachSpatial(screen, volume = 0.75f)
        val clip = holdShimmer ?: return
        runCatching {
            val ctrl = screen.playAudio(clip)
            if (ctrl.valid) {
                ctrl.setVolume(0.45f)
                holdController = ctrl
            }
        }.onFailure { Log.w(TAG, "holdShimmer failed: ${it.message}") }
    }

    fun stopHold() {
        val ctrl = holdController ?: return
        holdController = null
        runCatching {
            if (ctrl.valid) {
                ctrl.stop()
                ctrl.close()
            }
        }
    }

    fun playAwaken(entity: Entity) {
        stopHold()
        playOneShot(entity, awakenPeel, volume = 0.88f)
    }

    fun playLand(entity: Entity, shape: Shape) {
        playOneShot(entity, landThump, volume = 0.75f)
        playOneShot(entity, voices[shape], volume = 0.55f)
    }

    fun playSpeciesVoice(entity: Entity, shape: Shape, volume: Float = 0.42f) {
        playOneShot(entity, voices[shape], volume = volume)
    }

    fun playPet(entity: Entity) {
        playOneShot(entity, petChirp, volume = 0.80f)
    }

    fun close() {
        stopHold()
        runCatching {
            lanternLoop?.let { if (it.valid) { it.stop(); it.close() } }
            lanternLoop = null
        }
        for (c in active) {
            runCatching { if (c.valid) { c.stop(); c.close() } }
        }
        active.clear()
        for (r in resources) {
            runCatching { r.close() }
        }
        resources.clear()
    }

    private fun playOneShot(entity: Entity, clip: AudioResource?, volume: Float) {
        if (muted || clip == null || !entity.valid) return
        pruneFinished()
        runCatching {
            if (!entity.components.has(ObjectAudioComponent::class.java)) {
                entity.components.set(ObjectAudioComponent(volume = 0.85f))
            }
            val ctrl = entity.playAudio(clip)
            if (ctrl.valid) {
                ctrl.setVolume(volume.coerceIn(0f, 1f))
                active += ctrl
            }
        }.onFailure { Log.w(TAG, "playOneShot failed: ${it.message}") }
    }

    private fun pruneFinished() {
        val it = active.iterator()
        while (it.hasNext()) {
            val c = it.next()
            val done = runCatching { !c.valid || c.isCompleted() }.getOrDefault(true)
            if (done) {
                runCatching { if (c.valid) c.close() }
                it.remove()
            }
        }
    }

    private fun loadClip(dir: File, name: String, loop: Boolean, synth: () -> ByteArray): AudioResource? =
        runCatching {
            val file = File(dir, "$name.wav")
            if (!file.exists() || file.length() < 48L) {
                file.writeBytes(synth())
            }
            val cfg = AudioResourceConfig("", AmbisonicsType.NONE, false, loop)
            val res = AudioResource.load(name, file.absolutePath, LoadType.FROM_STORAGE, cfg)
            resources += res
            res
        }.onFailure { Log.w(TAG, "loadClip($name) failed: ${it.message}") }.getOrNull()

    private companion object {
        const val TAG = "ShadowkinAudio"
    }
}
