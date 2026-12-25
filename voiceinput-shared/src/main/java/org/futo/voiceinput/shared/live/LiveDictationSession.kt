package org.futo.voiceinput.shared.live

enum class LiveSessionPhase {
    Idle,
    Recording,
    LivePass,
    Finishing,
    FinalPass,
    Done,
    Cancelled
}

enum class LivePassKind {
    Live,
    Final
}

sealed class LiveSessionAction {
    data class CancelPass(val passId: Long) : LiveSessionAction()
    data class StartFinalPass(
        val passId: Long,
        val audioStart: Long,
        val audioEnd: Long,
        val quiet: Boolean
    ) : LiveSessionAction()
    data class PublishPartial(val text: String) : LiveSessionAction()
    data class Commit(val text: String) : LiveSessionAction()
    data class Invalidate(val token: Long) : LiveSessionAction()
}

class LiveDictationSession(
    private val liveTextEnabled: Boolean,
    private val newPassId: () -> Long = defaultPassIdSource()
) {
    var phase: LiveSessionPhase = LiveSessionPhase.Idle
        private set
    var token: Long = 0
        private set
    var currentPassId: Long? = null
        private set
    var currentPassKind: LivePassKind? = null
        private set

    private var finishRequested = false
    private var finalStarted = false
    private var finalAudioStart = 0L
    private var finalAudioEnd = 0L
    private var cancelledLivePassId: Long? = null

    fun start(): Long {
        token += 1
        phase = LiveSessionPhase.Recording
        currentPassId = null
        currentPassKind = null
        finishRequested = false
        finalStarted = false
        finalAudioStart = 0L
        finalAudioEnd = 0L
        cancelledLivePassId = null
        return token
    }

    fun beginLivePass(): Long? {
        if (phase != LiveSessionPhase.Recording || currentPassId != null || cancelledLivePassId != null) {
            return null
        }
        val id = newPassId()
        currentPassId = id
        currentPassKind = LivePassKind.Live
        phase = LiveSessionPhase.LivePass
        return id
    }

    fun onLivePassFinished(passId: Long, text: String): List<LiveSessionAction> {
        if (passId == cancelledLivePassId) {
            cancelledLivePassId = null
            val actions = mutableListOf<LiveSessionAction>()
            if (finishRequested && !finalStarted) actions += startFinalPass()
            return actions
        }
        if (passId != currentPassId || currentPassKind != LivePassKind.Live) return emptyList()

        currentPassId = null
        currentPassKind = null
        val actions = mutableListOf<LiveSessionAction>()
        if (phase == LiveSessionPhase.LivePass) {
            if (liveTextEnabled && text.isNotBlank()) {
                actions += LiveSessionAction.PublishPartial(text)
            }
            phase = if (finishRequested) LiveSessionPhase.Finishing else LiveSessionPhase.Recording
        }
        if (finishRequested && !finalStarted) actions += startFinalPass()
        return actions
    }

    fun onLivePassCancelled(passId: Long): List<LiveSessionAction> {
        if (passId == cancelledLivePassId) {
            cancelledLivePassId = null
            val actions = mutableListOf<LiveSessionAction>()
            if (finishRequested && !finalStarted) actions += startFinalPass()
            return actions
        }
        if (passId != currentPassId || currentPassKind != LivePassKind.Live) return emptyList()

        currentPassId = null
        currentPassKind = null
        val actions = mutableListOf<LiveSessionAction>()
        if (phase == LiveSessionPhase.LivePass) {
            phase = if (finishRequested) LiveSessionPhase.Finishing else LiveSessionPhase.Recording
        }
        if (finishRequested && !finalStarted) actions += startFinalPass()
        return actions
    }

    fun requestFinish(audioStart: Long, audioEnd: Long): List<LiveSessionAction> {
        if (phase == LiveSessionPhase.Idle ||
            phase == LiveSessionPhase.Cancelled ||
            phase == LiveSessionPhase.Done
        ) {
            return emptyList()
        }
        finishRequested = true
        finalAudioStart = audioStart
        finalAudioEnd = audioEnd
        val actions = mutableListOf<LiveSessionAction>()
        if (currentPassId != null && currentPassKind == LivePassKind.Live) {
            actions += LiveSessionAction.CancelPass(currentPassId!!)
            phase = LiveSessionPhase.Finishing
        } else if (!finalStarted && cancelledLivePassId == null) {
            actions += startFinalPass()
        }
        return actions
    }

    fun onFinalPassFinished(passId: Long, text: String): List<LiveSessionAction> {
        if (passId != currentPassId ||
            currentPassKind != LivePassKind.Final ||
            phase != LiveSessionPhase.FinalPass
        ) {
            return emptyList()
        }
        currentPassId = null
        currentPassKind = null
        phase = LiveSessionPhase.Done
        return listOf(LiveSessionAction.Commit(text))
    }

    fun onTapSplit(audioPos: Long): List<LiveSessionAction> {
        if (phase == LiveSessionPhase.Idle ||
            phase == LiveSessionPhase.Cancelled ||
            phase == LiveSessionPhase.Done
        ) {
            return emptyList()
        }
        finalAudioStart = audioPos
        val actions = mutableListOf<LiveSessionAction>()
        if (currentPassId != null && currentPassKind == LivePassKind.Live) {
            val id = currentPassId!!
            actions += LiveSessionAction.CancelPass(id)
            cancelledLivePassId = id
            currentPassId = null
            currentPassKind = null
            if (phase == LiveSessionPhase.LivePass) {
                phase = if (finishRequested) LiveSessionPhase.Finishing else LiveSessionPhase.Recording
            }
        }
        return actions
    }

    fun cancel(): List<LiveSessionAction> {
        if (phase == LiveSessionPhase.Idle ||
            phase == LiveSessionPhase.Cancelled ||
            phase == LiveSessionPhase.Done
        ) {
            return emptyList()
        }
        val actions = mutableListOf<LiveSessionAction>()
        val passToCancel = currentPassId ?: cancelledLivePassId
        passToCancel?.let { actions += LiveSessionAction.CancelPass(it) }
        currentPassId = null
        currentPassKind = null
        cancelledLivePassId = null
        phase = LiveSessionPhase.Cancelled
        token += 1
        actions += LiveSessionAction.Invalidate(token)
        return actions
    }

    fun close(): List<LiveSessionAction> = cancel()

    fun isCurrentPass(passId: Long): Boolean = passId == currentPassId

    private fun startFinalPass(): LiveSessionAction.StartFinalPass {
        val id = newPassId()
        currentPassId = id
        currentPassKind = LivePassKind.Final
        phase = LiveSessionPhase.FinalPass
        finalStarted = true
        return LiveSessionAction.StartFinalPass(id, finalAudioStart, finalAudioEnd, quiet = liveTextEnabled)
    }

    companion object {
        private fun defaultPassIdSource(): () -> Long {
            var next = 0L
            return { ++next }
        }
    }
}
