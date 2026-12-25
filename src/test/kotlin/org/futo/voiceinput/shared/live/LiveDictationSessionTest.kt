package org.futo.voiceinput.shared.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveDictationSessionTest {
    private fun passIds(): () -> Long {
        var next = 0L
        return { ++next }
    }

    private fun session(liveTextEnabled: Boolean = true) =
        LiveDictationSession(liveTextEnabled, passIds())

    @Test
    fun normalFlowPublishesLiveTextAndCommitsFinal() {
        val session = session()
        assertEquals(1L, session.start())
        assertEquals(1L, session.beginLivePass()!!)
        assertEquals(
            listOf(LiveSessionAction.PublishPartial("alpha bravo")),
            session.onLivePassFinished(1L, "alpha bravo")
        )
        assertEquals(2L, session.beginLivePass()!!)
        assertEquals(
            listOf(LiveSessionAction.PublishPartial("alpha bravo charlie")),
            session.onLivePassFinished(2L, "alpha bravo charlie")
        )
        assertEquals(
            listOf(LiveSessionAction.StartFinalPass(3L, 0L, 48000L, quiet = true)),
            session.requestFinish(0L, 48000L)
        )
        assertEquals(
            listOf(LiveSessionAction.Commit("alpha bravo charlie delta")),
            session.onFinalPassFinished(3L, "alpha bravo charlie delta")
        )
        assertEquals(LiveSessionPhase.Done, session.phase)
    }

    @Test
    fun finishCancelsRunningLivePassAndStartsFinalOnlyAfterItEnds() {
        val session = session()
        session.start()
        assertEquals(1L, session.beginLivePass()!!)
        assertEquals(
            listOf(LiveSessionAction.CancelPass(1L)),
            session.requestFinish(0L, 32000L)
        )
        assertEquals(LiveSessionPhase.Finishing, session.phase)
        assertEquals(
            listOf(LiveSessionAction.StartFinalPass(2L, 0L, 32000L, quiet = true)),
            session.onLivePassCancelled(1L)
        )
        assertEquals(LiveSessionPhase.FinalPass, session.phase)
        assertEquals(
            listOf(LiveSessionAction.Commit("alpha")),
            session.onFinalPassFinished(2L, "alpha")
        )
    }

    @Test
    fun finishWhileLivePassFinishesNormallyStartsFinalWithoutPublishing() {
        val session = session()
        session.start()
        session.beginLivePass()
        assertEquals(listOf(LiveSessionAction.CancelPass(1L)), session.requestFinish(0L, 32000L))
        assertEquals(
            listOf(LiveSessionAction.StartFinalPass(2L, 0L, 32000L, quiet = true)),
            session.onLivePassFinished(1L, "alpha")
        )
    }

    @Test
    fun lateResultOrCancelForOldPassIsIgnored() {
        val session = session()
        session.start()
        session.beginLivePass()
        session.onLivePassFinished(1L, "alpha")
        assertEquals(2L, session.beginLivePass()!!)
        assertEquals(emptyList<LiveSessionAction>(), session.onLivePassFinished(1L, "stale"))
        assertEquals(emptyList<LiveSessionAction>(), session.onLivePassCancelled(1L))
        assertEquals(2L, session.currentPassId!!)
        assertEquals(
            listOf(LiveSessionAction.PublishPartial("alpha bravo")),
            session.onLivePassFinished(2L, "alpha bravo")
        )
    }

    @Test
    fun cancelDuringLivePassInvalidatesAndDropsLateResults() {
        val session = session()
        session.start()
        session.beginLivePass()
        assertEquals(
            listOf(LiveSessionAction.CancelPass(1L), LiveSessionAction.Invalidate(2L)),
            session.cancel()
        )
        assertEquals(LiveSessionPhase.Cancelled, session.phase)
        assertEquals(emptyList<LiveSessionAction>(), session.onLivePassFinished(1L, "alpha"))
        assertEquals(emptyList<LiveSessionAction>(), session.onLivePassCancelled(1L))
        assertEquals(emptyList<LiveSessionAction>(), session.onFinalPassFinished(1L, "alpha"))
        assertNull(session.beginLivePass())
    }

    @Test
    fun closeDuringFinalPassDropsLateCommit() {
        val session = session()
        session.start()
        assertEquals(
            listOf(LiveSessionAction.StartFinalPass(1L, 0L, 16000L, quiet = true)),
            session.requestFinish(0L, 16000L)
        )
        assertEquals(
            listOf(LiveSessionAction.CancelPass(1L), LiveSessionAction.Invalidate(2L)),
            session.close()
        )
        assertEquals(emptyList<LiveSessionAction>(), session.onFinalPassFinished(1L, "alpha"))
        assertEquals(LiveSessionPhase.Cancelled, session.phase)
    }

    @Test
    fun liveTextOffDoesNotPublishPartials() {
        val session = session(liveTextEnabled = false)
        session.start()
        session.beginLivePass()
        assertEquals(emptyList<LiveSessionAction>(), session.onLivePassFinished(1L, "alpha"))
        assertEquals(
            listOf(LiveSessionAction.StartFinalPass(2L, 0L, 16000L, quiet = false)),
            session.requestFinish(0L, 16000L)
        )
        assertEquals(
            listOf(LiveSessionAction.Commit("alpha")),
            session.onFinalPassFinished(2L, "alpha")
        )
    }

    @Test
    fun tapSplitCancelsLivePassAndSetsFinalAudioStart() {
        val session = session()
        session.start()
        session.beginLivePass()
        assertEquals(listOf(LiveSessionAction.CancelPass(1L)), session.onTapSplit(24000L))
        assertEquals(LiveSessionPhase.Recording, session.phase)
        assertEquals(emptyList<LiveSessionAction>(), session.onLivePassCancelled(1L))
        assertEquals(2L, session.beginLivePass()!!)
        assertEquals(
            listOf(LiveSessionAction.PublishPartial("bravo")),
            session.onLivePassFinished(2L, "bravo")
        )
        assertEquals(
            listOf(LiveSessionAction.StartFinalPass(3L, 24000L, 48000L, quiet = true)),
            session.requestFinish(24000L, 48000L)
        )
        assertEquals(
            listOf(LiveSessionAction.Commit("bravo")),
            session.onFinalPassFinished(3L, "bravo")
        )
    }

    @Test
    fun tapSplitDuringFinishingStartsFinalAfterCancelledPassEnds() {
        val session = session()
        session.start()
        session.beginLivePass()
        assertEquals(listOf(LiveSessionAction.CancelPass(1L)), session.requestFinish(0L, 32000L))
        assertEquals(listOf(LiveSessionAction.CancelPass(1L)), session.onTapSplit(16000L))
        assertEquals(
            listOf(LiveSessionAction.StartFinalPass(2L, 16000L, 32000L, quiet = true)),
            session.onLivePassCancelled(1L)
        )
    }

    @Test
    fun finishWhileCancelledLivePassIsPendingWaitsForIt() {
        val session = session()
        session.start()
        session.beginLivePass()
        assertEquals(listOf(LiveSessionAction.CancelPass(1L)), session.onTapSplit(8000L))
        assertEquals(emptyList<LiveSessionAction>(), session.requestFinish(8000L, 16000L))
        assertEquals(
            listOf(LiveSessionAction.StartFinalPass(2L, 8000L, 16000L, quiet = true)),
            session.onLivePassCancelled(1L)
        )
    }

    @Test
    fun repeatedFinishRequestsOnlyStartOneFinalPass() {
        val session = session()
        session.start()
        assertEquals(
            listOf(LiveSessionAction.StartFinalPass(1L, 0L, 16000L, quiet = true)),
            session.requestFinish(0L, 16000L)
        )
        assertEquals(emptyList<LiveSessionAction>(), session.requestFinish(0L, 16000L))
        assertEquals(
            listOf(LiveSessionAction.Commit("alpha")),
            session.onFinalPassFinished(1L, "alpha")
        )
    }

    @Test
    fun staleFinalPassResultIsIgnored() {
        val session = session()
        session.start()
        session.requestFinish(0L, 16000L)
        assertEquals(emptyList<LiveSessionAction>(), session.onFinalPassFinished(99L, "stale"))
        assertEquals(
            listOf(LiveSessionAction.Commit("alpha")),
            session.onFinalPassFinished(1L, "alpha")
        )
    }

    @Test
    fun tapSplitBeforeAnyPassSetsFinalAudioStart() {
        val session = session()
        session.start()
        assertEquals(emptyList<LiveSessionAction>(), session.onTapSplit(8000L))
        assertEquals(
            listOf(LiveSessionAction.StartFinalPass(1L, 8000L, 24000L, quiet = true)),
            session.requestFinish(8000L, 24000L)
        )
    }

    @Test
    fun tapSplitDuringFinalPassDoesNotCancelIt() {
        val session = session()
        session.start()
        session.requestFinish(0L, 16000L)
        assertEquals(emptyList<LiveSessionAction>(), session.onTapSplit(8000L))
        assertEquals(
            listOf(LiveSessionAction.Commit("alpha")),
            session.onFinalPassFinished(1L, "alpha")
        )
    }

    @Test
    fun cancelBeforeAnyPassInvalidates() {
        val session = session()
        session.start()
        assertEquals(listOf(LiveSessionAction.Invalidate(2L)), session.cancel())
        assertEquals(emptyList<LiveSessionAction>(), session.requestFinish(0L, 16000L))
        assertNull(session.beginLivePass())
    }
}
