package org.futo.voiceinput.shared.live

import org.junit.Assert.assertEquals
import org.junit.Test

class LivePassSchedulerTest {
    private val scheduler = LivePassScheduler()
    private val second = 16000L

    @Test
    fun waitsUntilWindowHasOneAndAHalfSeconds() {
        val state = LivePassSchedulerState()
        assertEquals(LivePassDecision.Wait, scheduler.decide(state, 0L, 23999L))
        assertEquals(LivePassDecision.Start(0L, 24000L), scheduler.decide(state, 0L, 24000L))
    }

    @Test
    fun waitsUntilThreeQuartersOfASecondOfNewAudio() {
        val state = LivePassSchedulerState(lastPassStartAudio = 24000L)
        assertEquals(LivePassDecision.Wait, scheduler.decide(state, 0L, 24000L + 11999L))
        assertEquals(
            LivePassDecision.Start(0L, 24000L + 12000L),
            scheduler.decide(state, 0L, 24000L + 12000L)
        )
    }

    @Test
    fun slowPassSkipsAheadToNewestAudio() {
        val state = LivePassSchedulerState(lastPassStartAudio = 24000L)
        val newest = 6 * second
        assertEquals(LivePassDecision.Start(0L, newest), scheduler.decide(state, 0L, newest))
    }

    @Test
    fun neverQueuesWhilePassIsRunning() {
        val state = LivePassSchedulerState(lastPassStartAudio = 0L, passRunning = true)
        assertEquals(LivePassDecision.Wait, scheduler.decide(state, 0L, 10 * second))
    }

    @Test
    fun thermalPauseStopsLivePassesUntilResumed() {
        val paused = LivePassSchedulerState(thermalPaused = true)
        assertEquals(LivePassDecision.Wait, scheduler.decide(paused, 0L, 10 * second))
        val resumed = LivePassSchedulerState(thermalPaused = false)
        assertEquals(LivePassDecision.Start(0L, 10 * second), scheduler.decide(resumed, 0L, 10 * second))
    }

    @Test
    fun newWindowStartsAfterCut() {
        val state = LivePassSchedulerState(lastPassStartAudio = null)
        assertEquals(LivePassDecision.Wait, scheduler.decide(state, 4 * second, 5 * second))
        assertEquals(
            LivePassDecision.Start(4 * second, 6 * second),
            scheduler.decide(state, 4 * second, 6 * second)
        )
    }
}
