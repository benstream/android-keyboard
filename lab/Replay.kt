import kotlinx.coroutines.*
import org.futo.voiceinput.shared.engine.*
import org.futo.voiceinput.shared.ggml.*
import java.io.*
import java.nio.*
import java.security.MessageDigest
import kotlin.coroutines.CoroutineContext

// Runs the app's own session code over recordings, with a clock that only moves when sound arrives.
// usage: model server cacheDir list out slowness ; list lines: id TAB raw file TAB reference
class Hand : CoroutineDispatcher() {
    val tasks = ArrayDeque<Runnable>()
    override fun dispatch(context: CoroutineContext, block: Runnable) { synchronized(tasks) { tasks.addLast(block) } }
    fun drain() { while (true) (synchronized(tasks) { tasks.removeFirstOrNull() } ?: return).run() }
}
fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
fun main(a: Array<String>) {
    val server = ProcessBuilder(a[1], a[0]).redirectError(ProcessBuilder.Redirect.DISCARD).start()
    val into = DataOutputStream(BufferedOutputStream(server.outputStream)); val from = server.inputStream.bufferedReader()
    val slow = a[5].toDouble()
    fun listen(samples: FloatArray, beam: Boolean): String {
        val b = ByteBuffer.allocate(samples.size * 4 + 8).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(samples.size).putInt(if (beam) 1 else 0); samples.forEach { b.putFloat(it) }
        val f = File(a[2], MessageDigest.getInstance("SHA-1").digest(b.array()).joinToString("") { "%02x".format(it) })
        if (f.exists()) return f.readText()
        into.write(b.array()); into.flush()
        return from.readLine().also { f.writeText(it) }
    }
    PrintWriter(a[4]).use { out ->
        for (line in File(a[3]).readLines()) {
            val (id, raw, ref) = line.split("\t")
            val bytes = ByteBuffer.wrap(File(raw).readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            val audio = FloatArray(bytes.remaining()).also { bytes.get(it) }
            val hand = Hand(); var at = 0; var time = 0.0; var stopped = false; var final: String? = null
            val log = StringBuilder(); var newest = ""
            lateinit var session: WhisperSpeechSession
            fun hear(ms: Double) {
                val until = time + ms
                while (time + 100 <= until || ms == 100.0) {
                    time += 100
                    if (at < audio.size) { val e = minOf(at + 1600, audio.size); session.feed(audio.copyOfRange(at, e)); at = e }
                    else if (!stopped) { stopped = true; session.finish() }
                    if (ms == 100.0) break
                }
            }
            val runner = WhisperPassRunner { s, kind, pass ->
                if (pass.isCancelled) throw InferenceCancelledException()
                val beam = kind != PassKind.Preview
                val text = listen(s, beam)
                hear(((60 + 30.0 * s.size / 16000) * (if (beam) 1.5 else 1.0) * slow))
                log.append((if (log.isEmpty()) "" else ",") + "[" + q(kind.name) + "," + s.size + "," + at + "," + pass.isCancelled + "," + q(text) + "]")
                if (pass.isCancelled) throw InferenceCancelledException()
                text
            }
            session = WhisperSpeechSession(CoroutineScope(SupervisorJob() + hand), runner, object : SpeechListener {
                override fun onUpdate(text: String, coveredSamples: Long) { newest = text; log.append((if (log.isEmpty()) "" else ",") + "[" + q("show") + "," + coveredSamples + "," + at + ",false," + q(text) + "]") }
                override fun onFinal(text: String) { final = text }
                override fun onError(error: Throwable) { final = "ERROR $error" }
            }, true, { false }, { time.toLong() }, 60000L)
            while (final == null) { hand.drain(); if (final == null) hear(100.0) }
            out.println("{" + q("id") + ":" + q(id) + "," + q("ref") + ":" + q(ref) + "," + q("final") + ":" + q(final!!.ifBlank { newest }) + "," + q("log") + ":[" + log + "]}")
            out.flush()
        }
    }
    server.destroy(); kotlin.system.exitProcess(0)
}
