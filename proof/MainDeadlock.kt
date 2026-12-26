import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.system.exitProcess

const val DAMAGED = 99
val reading = CountDownLatch(1)
val finishRead = CompletableDeferred<Unit>()

class Settings(private val slow: Boolean) : Serializer<Int> {
    override val defaultValue = 0
    override suspend fun readFrom(input: InputStream): Int {
        if (slow) {
            reading.countDown()
            finishRead.await()
        }
        val value = input.read()
        if (value == DAMAGED) throw CorruptionException("damaged")
        return value
    }
    override suspend fun writeTo(t: Int, output: OutputStream) = output.write(t)
}

fun main(args: Array<String>) {
    val case = args[0]
    println("coroutines jar: " + Dispatchers::class.java.protectionDomain.codeSource.location)
    val slow = case in setOf("main", "io", "fixed", "offmain")
    val file = File.createTempFile("settings", ".bin")
    file.writeBytes(byteArrayOf((if (case == "damaged") DAMAGED else 7).toByte()))
    val store = DataStoreFactory.create(
        serializer = Settings(slow),
        corruptionHandler = ReplaceFileCorruptionHandler { runBlocking { 5 } },
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    ) { file }

    val executor = Executors.newSingleThreadExecutor { Thread(it, "ui") }
    val ui = executor.asCoroutineDispatcher()
    val done = CountDownLatch(1)

    fun themeCollector(on: CoroutineDispatcher) {
        CoroutineScope(on).launch(start = CoroutineStart.UNDISPATCHED) { store.data.collect {} }
    }
    fun firstFrame() = executor.execute {
        println("ui read value=" + runBlocking { store.data.first() })
        done.countDown()
    }
    fun slowReadThenFrame() {
        check(reading.await(10, TimeUnit.SECONDS)) { "the first read never started" }
        firstFrame()
        Thread.sleep(500)
        finishRead.complete(Unit)
    }

    when (case) {
        "main", "io" -> {
            executor.execute { themeCollector(if (case == "main") ui else Dispatchers.IO) }
            slowReadThenFrame()
        }
        "fixed", "damaged" -> {
            executor.execute {
                runBlocking { store.data.first() }
                CoroutineScope(Dispatchers.Default).launch { store.data.first() }
                CoroutineScope(Dispatchers.Default).launch { store.data.collect {} }
                themeCollector(ui)
            }
            if (slow) slowReadThenFrame() else firstFrame()
        }
        "offmain" -> {
            thread(isDaemon = true) {
                reading.await()
                runBlocking { store.data.first() }
            }
            executor.execute { themeCollector(ui) }
            slowReadThenFrame()
        }
        "write", "write-io" -> executor.execute {
            runBlocking { store.data.first() }
            CoroutineScope(if (case == "write") ui else Dispatchers.IO)
                .launch(start = CoroutineStart.UNDISPATCHED) { store.updateData { it + 1 } }
            println("ui wrote value=" + runBlocking { store.updateData { it + 1 } })
            done.countDown()
        }
        else -> error("unknown case $case")
    }

    if (done.await(8, TimeUnit.SECONDS)) {
        println("RESULT ok case=$case")
        exitProcess(0)
    }
    Thread.getAllStackTraces()
        .filterKeys { it.name == "ui" || it.name.startsWith("DefaultDispatcher") }
        .forEach { (t, st) ->
            println("--- ${t.name} ${t.state}")
            st.take(9).forEach { println("    at $it") }
        }
    val ran = CountDownLatch(1)
    Dispatchers.Default.dispatch(kotlin.coroutines.EmptyCoroutineContext, Runnable { ran.countDown() })
    println("extra no-op on Dispatchers.Default ran: " + ran.await(2, TimeUnit.SECONDS))
    println("ui unblocked after it: " + done.await(2, TimeUnit.SECONDS))
    println("RESULT hang case=$case")
    exitProcess(0)
}
