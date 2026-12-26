package org.futo.voiceinput.shared.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioWindowCutterTest {
    private val cutter = AudioWindowCutter()
    private val frame = 1600L

    private fun part(count: Int, rms: Float) = List(count) { rms }
    private fun silence(count: Int) = part(count, 0.001f)
    private fun speech(count: Int, volume: Float = 0.1f) =
        List(count) { volume * listOf(1.0f, 0.2f, 1.2f, 0.6f)[it % 4] }

    private fun framesOf(vararg parts: List<Float>) = parts.toList().flatten().mapIndexed { i, rms ->
        AudioFrame(i * frame, (i + 1) * frame, rms)
    }

    private fun decide(frames: List<AudioFrame>, windowStart: Long = 0L) =
        cutter.decide(frames, windowStart, frames.last().endSample)

    @Test
    fun cutsJustInsideAPauseOfHalfASecond() {
        assertEquals(
            CutDecision.Cut(22 * frame, CutReason.Pause),
            decide(framesOf(speech(20), silence(6), speech(5)))
        )
    }

    @Test
    fun doesNotCutOnShortPause() {
        assertEquals(CutDecision.NoCut, decide(framesOf(speech(20), silence(3), speech(5))))
    }

    @Test
    fun doesNotCutWhenPauseEndsBeforeMinimumWindow() {
        assertEquals(CutDecision.NoCut, decide(framesOf(speech(8), silence(6), speech(10))))
    }

    @Test
    fun cutsInsideLongPauseThatReachesMinimumWindow() {
        assertEquals(
            CutDecision.Cut(15 * frame, CutReason.Pause),
            decide(framesOf(speech(8), silence(12), speech(5)))
        )
    }

    @Test
    fun usesTheLastOfSeveralPauses() {
        assertEquals(
            CutDecision.Cut(48 * frame, CutReason.Pause),
            decide(framesOf(speech(20), silence(6), speech(20), silence(6), speech(5)))
        )
    }

    @Test
    fun ignoresPausesBeforeWindowStart() {
        val frames = framesOf(speech(20), silence(6), speech(20))
        assertEquals(CutDecision.NoCut, decide(frames, windowStart = 26 * frame))
    }

    @Test
    fun skipsSilenceButKeepsALeadIn() {
        assertEquals(CutDecision.SkipSilence(17 * frame), decide(framesOf(silence(20))))
    }

    @Test
    fun skipsSteadyBackgroundNoise() {
        assertEquals(CutDecision.SkipSilence(17 * frame), decide(framesOf(part(20, 0.02f))))
    }

    @Test
    fun skipsSilenceAfterSpeech() {
        val frames = framesOf(speech(20), silence(20))
        assertEquals(CutDecision.SkipSilence(37 * frame), decide(frames, windowStart = 22 * frame))
    }

    @Test
    fun silenceBeforeTheFirstWordIsNotAPause() {
        assertEquals(CutDecision.NoCut, decide(framesOf(silence(20), speech(10))))
    }

    @Test
    fun findsPausesInSoftSpeech() {
        assertEquals(
            CutDecision.Cut(22 * frame, CutReason.Pause),
            decide(framesOf(speech(20, 0.009f), silence(6), speech(5, 0.009f)))
        )
        assertEquals(CutDecision.NoCut, decide(framesOf(silence(4), speech(30, 0.009f))))
    }

    @Test
    fun findsPausesInANoisyRoom() {
        assertEquals(
            CutDecision.Cut(22 * frame, CutReason.Pause),
            decide(framesOf(speech(20, 0.15f), part(6, 0.02f), speech(5, 0.15f)))
        )
    }

    @Test
    fun oneLoudClickIsNotSpeech() {
        assertEquals(
            CutDecision.SkipSilence(18 * frame),
            decide(framesOf(silence(10), part(1, 0.9f), silence(10)))
        )
    }

    @Test
    fun cutsAtQuietestPointAtTwentyFiveSeconds() {
        assertEquals(
            CutDecision.Cut(220 * frame + frame / 2, CutReason.Quietest),
            decide(framesOf(speech(220), silence(1), speech(29)))
        )
    }

    @Test
    fun quietestPointIsOnlyLookedForInTheLastFiveSeconds() {
        assertEquals(
            CutDecision.Cut(240 * frame + frame / 2, CutReason.Quietest),
            decide(framesOf(speech(10), silence(1), speech(229), part(1, 0.002f), speech(9)))
        )
    }

    @Test
    fun doesNotCutBeforeTwentyFiveSecondsWithoutPause() {
        assertEquals(CutDecision.NoCut, decide(framesOf(speech(240))))
    }

    @Test
    fun pausesDoNotCountAsSpeech() {
        val frames = framesOf(silence(5), part(10, 0.1f), silence(6), part(4, 0.1f))
        assertEquals(14 * frame, cutter.speechSamples(frames, 0L, 25 * frame))
        assertEquals(6 * frame, cutter.speechSamples(frames, 9 * frame, 21 * frame))
        assertEquals(0L, cutter.speechSamples(frames, 15 * frame, 21 * frame))
        assertEquals(0L, cutter.speechSamples(frames, 25 * frame, 25 * frame))
    }

    @Test
    fun aWordCanOnlyBeCutInTwoInsideSpeech() {
        val frames = framesOf(silence(5), part(5, 0.1f), silence(5))
        assertEquals(listOf(6, 7, 8, 9), (0..15).filter { cutter.isInSpeech(frames, it * frame) })
        assertTrue(cutter.isInSpeech(frames, 5 * frame + 1))
        assertFalse(cutter.isInSpeech(framesOf(part(15, 0.02f)), 7 * frame))
        assertFalse(cutter.isInSpeech(emptyList(), 0L))
    }

    @Test
    fun doesNotCutWhenWindowIsShorterThanMinimum() {
        assertEquals(CutDecision.NoCut, decide(framesOf(speech(8), silence(6))))
    }

    @Test
    fun longBacklogIsCutIntoWindowsOfAtMostTwentyFiveSeconds() {
        val frames = framesOf(speech(1200))
        val end = frames.last().endSample
        var start = 0L
        var cuts = 0
        while (true) {
            val cut = cutter.decide(frames, start, end) as? CutDecision.Cut ?: break
            assertTrue(cut.cutSample > start)
            assertTrue(cut.cutSample - start <= 250 * frame)
            start = cut.cutSample
            cuts += 1
        }
        assertTrue(cuts >= 4)
        assertTrue(end - start < 250 * frame)
    }
}
