package org.futo.voiceinput.shared.live

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioWindowCutterTest {
    private val cutter = AudioWindowCutter()
    private val frameSamples = 1600L

    private fun frames(vararg rms: Float): List<AudioFrame> {
        var start = 0L
        return rms.map { value ->
            val frame = AudioFrame(start, start + frameSamples, value)
            start += frameSamples
            frame
        }
    }

    private fun speech(count: Int) = FloatArray(count) { 0.1f }
    private fun silence(count: Int) = FloatArray(count) { 0.001f }

    private fun framesOf(vararg parts: FloatArray): List<AudioFrame> {
        val all = parts.flatMap { it.toList() }
        return frames(*all.toFloatArray())
    }

    @Test
    fun cutsAtPauseStartWhenPauseLastsHalfASecond() {
        val f = framesOf(speech(20), silence(6), speech(5))
        val decision = cutter.decide(f, 0L, 31 * frameSamples)
        assertEquals(CutDecision.Cut(20 * frameSamples, CutReason.Pause), decision)
    }

    @Test
    fun doesNotCutOnShortPause() {
        val f = framesOf(speech(20), silence(3), speech(5))
        assertEquals(CutDecision.NoCut, cutter.decide(f, 0L, 28 * frameSamples))
    }

    @Test
    fun doesNotCutWhenPauseEndsBeforeMinimumWindow() {
        val f = framesOf(speech(8), silence(6), speech(10))
        assertEquals(CutDecision.NoCut, cutter.decide(f, 0L, 24 * frameSamples))
    }

    @Test
    fun cutsInsideLongPauseThatReachesMinimumWindow() {
        val f = framesOf(speech(8), silence(12), speech(5))
        val decision = cutter.decide(f, 0L, 25 * frameSamples)
        assertEquals(CutDecision.Cut(15 * frameSamples, CutReason.Pause), decision)
    }

    @Test
    fun ignoresFramesBeforeWindowStart() {
        val f = framesOf(speech(30), silence(6), speech(5))
        val decision = cutter.decide(f, 10 * frameSamples, 41 * frameSamples)
        assertEquals(CutDecision.Cut(30 * frameSamples, CutReason.Pause), decision)
    }

    @Test
    fun cutsAtQuietestPointInLastFiveSecondsAtTwentyFiveSeconds() {
        val rms = FloatArray(250) { 0.1f }
        rms[220] = 0.0005f
        val f = frames(*rms)
        val decision = cutter.decide(f, 0L, 250 * frameSamples)
        assertEquals(CutDecision.Cut(220 * frameSamples, CutReason.Quietest), decision)
    }

    @Test
    fun doesNotCutBeforeTwentyFiveSecondsWithoutPause() {
        val f = frames(*FloatArray(240) { 0.1f })
        assertEquals(CutDecision.NoCut, cutter.decide(f, 0L, 240 * frameSamples))
    }

    @Test
    fun doesNotCutWhenWindowIsShorterThanMinimum() {
        val f = framesOf(speech(10), silence(4))
        assertEquals(CutDecision.NoCut, cutter.decide(f, 0L, 14 * frameSamples))
    }

    @Test
    fun quietestCutStaysInsideLastFiveSeconds() {
        val rms = FloatArray(250) { 0.1f }
        rms[10] = 0.0001f
        rms[240] = 0.0002f
        val f = frames(*rms)
        val decision = cutter.decide(f, 0L, 250 * frameSamples)
        assertEquals(CutDecision.Cut(240 * frameSamples, CutReason.Quietest), decision)
    }
}
