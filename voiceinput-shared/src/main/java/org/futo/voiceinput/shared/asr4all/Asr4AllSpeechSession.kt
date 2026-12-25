package org.futo.voiceinput.shared.asr4all

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import org.futo.voiceinput.shared.engine.SpeechListener
import org.futo.voiceinput.shared.engine.SpeechSession
import org.futo.voiceinput.shared.live.LiveAudioBuffer

/** Frames are 40 ms. */
enum class Asr4AllMode(val commitFrames: Int, val rightContextFrames: Int) {
    /** Text arrives as early as the model can give it. */
    Live(16, 4),

    /** Needs less than half the work of [Live], but text only arrives every 20 seconds. */
    Whole(512, 8)
}

/** One recording in the model. Only [cancel] may be called while another call runs. */
interface Asr4AllStream {
    /** Changes only in [preview] and [finish], together with [coveredSamples]. */
    val text: String
    val coveredSamples: Long

    fun feed(samples: FloatArray)
    fun preview()
    fun finish()

    /** Makes the call that is running, and every later one, throw soon. */
    fun cancel()
}

interface Asr4AllStreams {
    /** Runs [block] with a new stream when every earlier one is closed, and then closes it. */
    suspend fun <T> withStream(mode: Asr4AllMode, block: suspend (Asr4AllStream) -> T): T
}

/**
 * One coroutine feeds the audio to the model in order, and asks for the newest words only when it has
 * caught up with the speaker. So on a phone that is too slow the words shown stay as they are while
 * the audio is still recognised, and live words come back as soon as the phone keeps up again.
 */
class Asr4AllSpeechSession(
    scope: CoroutineScope,
    private val streams: Asr4AllStreams,
    private val listener: SpeechListener,
    private val liveUpdates: Boolean,
    private val isTooHot: () -> Boolean = { false },
    private val now: () -> Long = { System.nanoTime() / 1_000_000 }
) : SpeechSession {
    private val audio = LiveAudioBuffer()
    private val wake = Channel<Unit>(Channel.CONFLATED)

    private val lock = Any()
    private var finishing = false
    private var ended = false
    private var runningStream: Asr4AllStream? = null

    private val job: Job = scope.launch { recognise() }

    override fun feed(samples: FloatArray) {
        synchronized(lock) {
            if (finishing || ended) return
            audio.append(samples)
        }
        wake.trySend(Unit)
    }

    override fun finish() {
        synchronized(lock) { finishing = true }
        wake.trySend(Unit)
    }

    override fun cancel() {
        synchronized(lock) {
            ended = true
            runningStream?.cancel()
        }
        job.cancel()
    }

    private fun isFinishing() = synchronized(lock) { finishing }

    private suspend fun recognise() {
        val result = try {
            Result.success((recogniseLive() ?: recogniseWhole()).trim())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
        synchronized(lock) {
            if (!ended) {
                ended = true
                result.fold(listener::onFinal, listener::onError)
            }
        }
    }

    /** Returns null if live updates are off or failed. The audio is still there for [recogniseWhole]. */
    private suspend fun recogniseLive(): String? {
        if (!liveUpdates) return null
        return try {
            withStream(Asr4AllMode.Live, ::followSpeaker)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun recogniseWhole(): String {
        while (!isFinishing()) wake.receive()
        return withStream(Asr4AllMode.Whole) { stream ->
            stream.feed(audio.copy(0L, audio.size))
            stream.finish()
            stream.text
        }
    }

    private suspend fun followSpeaker(stream: Asr4AllStream): String {
        var fed = 0L
        var previewed = 0L
        var nextPreviewTime = Long.MIN_VALUE
        var shown: Pair<String, Long>? = null

        while (true) {
            // Read before the size, because no audio is added after finish
            val isLast = isFinishing()
            val waiting = audio.size - fed
            if (waiting >= STEP_SAMPLES || (isLast && waiting > 0L)) {
                val end = fed + minOf(waiting, MAX_FEED_SAMPLES)
                stream.feed(audio.copy(fed, end))
                fed = end
                continue
            }
            if (isLast) break

            if (fed - previewed >= PREVIEW_SAMPLES && now() >= nextPreviewTime && !isTooHot()) {
                val start = now()
                stream.preview()
                previewed = fed
                nextPreviewTime = start + (now() - start) * PREVIEW_REST_FACTOR

                val update = stream.text.trim() to stream.coveredSamples
                if (update != shown && update.first.isNotEmpty()) publish(update.first, update.second)
                shown = update
                continue
            }
            wake.receive()
        }

        stream.finish()
        return stream.text
    }

    private fun publish(text: String, coveredSamples: Long) = synchronized(lock) {
        if (!finishing && !ended) listener.onUpdate(text, coveredSamples)
    }

    private suspend fun <T> withStream(mode: Asr4AllMode, block: suspend (Asr4AllStream) -> T): T =
        streams.withStream(mode) { stream ->
            synchronized(lock) {
                if (ended) throw CancellationException()
                runningStream = stream
            }
            try {
                block(stream)
            } finally {
                synchronized(lock) { runningStream = null }
            }
        }

    private companion object {
        const val STEP_SAMPLES = 1600L
        const val PREVIEW_SAMPLES = 4000L
        const val MAX_FEED_SAMPLES = 16000L

        /** Previews take at most a third of the time, so that they never make a slow phone fall behind. */
        const val PREVIEW_REST_FACTOR = 3
    }
}
