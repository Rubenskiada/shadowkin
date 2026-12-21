package app.shadowkin.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class Sprint2And3Test {

    @Test
    fun `all synthesized wav clips have valid RIFF headers and audible content`() {
        val clips = listOf(
            "matchLantern" to SoundSynth.matchLantern(),
            "lanternHum" to SoundSynth.lanternHum(),
            "holdShimmer" to SoundSynth.holdShimmer(),
            "awakenPeel" to SoundSynth.awakenPeel(),
            "landThump" to SoundSynth.landThump(),
            "petChirp" to SoundSynth.petChirp(),
        ) + Shape.entries.map { it.name to SoundSynth.speciesVoice(it) }

        for ((name, wav) in clips) {
            assertTrue(wav.size > 440, "$name too short: ${wav.size} bytes")
            assertEquals("RIFF", String(wav, 0, 4), "$name missing RIFF header")
            assertEquals("WAVE", String(wav, 8, 4), "$name missing WAVE header")
            var peak = 0
            for (i in 44 until wav.size step 2) {
                val sample = (wav[i].toInt() and 0xFF) or (wav[i + 1].toInt() shl 8)
                val absVal = if (sample < 0) -sample else sample
                if (absVal > peak) peak = absVal
            }
            assertTrue(peak in 200..32767, "$name peak amplitude out of range: $peak")
        }
    }

    @Test
    fun `reaching near a roaming creature pets it`() {
        val interact = HandInteract()
        val roamer = HandInteract.Roamer(index = 0, position = Vec3(0.1f, 0f, -0.9f), height = 0.30f, canPet = true)
        val hand = SyntheticHand.build(SyntheticHand.openHand, Side.RIGHT, Vec3(0.12f, 0.20f, -0.88f), Vec3.UP, Vec3(0f, 0f, -1f))
        val actions = interact.update(listOf(hand), listOf(roamer), holdingShadow = false, dt = 0.016f)
        assertTrue(actions.any { it is HandInteract.Action.Pet && it.creatureIndex == 0 }, "expected Pet action, got $actions")
    }

    @Test
    fun `holding an open hand low beckons the nearest creature over`() {
        val interact = HandInteract()
        val roamers = listOf(
            HandInteract.Roamer(index = 0, position = Vec3(-0.7f, 0f, -1.2f), height = 0.30f, canPet = true),
            HandInteract.Roamer(index = 1, position = Vec3(0.25f, 0f, -0.9f), height = 0.28f, canPet = true),
        )
        val lowHand = SyntheticHand.build(SyntheticHand.openHand, Side.RIGHT, Vec3(0.2f, 0.85f, -0.45f), Vec3.UP, Vec3(0f, 0f, -1f))
        var beckon: HandInteract.Action.Beckon? = null
        repeat(30) {
            val actions = interact.update(listOf(lowHand), roamers, holdingShadow = false, dt = 0.02f)
            beckon = beckon ?: actions.filterIsInstance<HandInteract.Action.Beckon>().firstOrNull()
        }
        assertEquals(1, beckon?.creatureIndex, "expected nearest creature (1) to be beckoned")
    }

    @Test
    fun `a brisk open-hand wave scatters creatures`() {
        val interact = HandInteract()
        val roamer = HandInteract.Roamer(index = 0, position = Vec3(0f, 0f, -1.0f), height = 0.30f, canPet = true)
        val h1 = SyntheticHand.build(SyntheticHand.openHand, Side.RIGHT, Vec3(-0.15f, 1.15f, -0.45f), Vec3.UP, Vec3(0f, 0f, -1f))
        val h2 = SyntheticHand.build(SyntheticHand.openHand, Side.RIGHT, Vec3(0.10f, 1.15f, -0.45f), Vec3.UP, Vec3(0f, 0f, -1f))
        interact.update(listOf(h1), listOf(roamer), holdingShadow = false, dt = 0.05f)
        val actions = interact.update(listOf(h2), listOf(roamer), holdingShadow = false, dt = 0.05f)
        assertTrue(actions.any { it is HandInteract.Action.WaveScatter }, "expected WaveScatter, got $actions")
    }
}
