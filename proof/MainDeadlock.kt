import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import kotlinx.coroutines.CompletableDeferred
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
import kotlin.system.exitProcess

val reading = CountDownLatch(1)
val finishRead = CompletableDeferred<Unit>()

object SlowFirstRead : Serializer<Int> {
    override val defaultValue = 0
    override suspend fun readFrom(input: InputStream): Int {
        reading.countDown()
        finishRead.await()
        return input.read()
    }
    override suspend fun writeTo(t: Int, output: OutputStream) = output.write(t)
}

fun main(args: Array<String>) {
    val collectOn = args[0]
    println("coroutines jar: " + Dispatchers::class.java.protectionDomain.codeSource.location)
    val file = File.createTempFile("settings", ".bin").apply { writeBytes(byteArrayOf(7)) }
    val store = DataStoreFactory.create(
        serializer = SlowFirstRead,
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    ) { file }

    val executor = Executors.newSingleThreadExecutor { Thread(it, "main") }
    val collector = if (collectOn == "main") executor.asCoroutineDispatcher() else Dispatchers.IO
    executor.execute {
        CoroutineScope(collector).launch(start = CoroutineStart.UNDISPATCHED) { store.data.collect {} }
    }
    check(reading.await(10, TimeUnit.SECONDS)) { "the first read never started" }

    val done = CountDownLatch(1)
    val blocking = CountDownLatch(1)
    executor.execute {
        blocking.countDown()
        val value = runBlocking { store.data.first() }
        println("main read value=$value")
        done.countDown()
    }
    blocking.await()
    Thread.sleep(500)
    finishRead.complete(Unit)

    if (done.await(15, TimeUnit.SECONDS)) {
        println("RESULT nohang collector=$collectOn")
        exitProcess(0)
    }
    Thread.getAllStackTraces()
        .filterKeys { it.name == "main" || it.name.startsWith("DefaultDispatcher") }
        .forEach { (t, st) ->
            println("--- ${t.name} ${t.state}")
            st.take(8).forEach { println("    at $it") }
        }
    val ran = CountDownLatch(1)
    Dispatchers.Default.dispatch(kotlin.coroutines.EmptyCoroutineContext, Runnable { ran.countDown() })
    println("extra no-op on Dispatchers.Default ran: " + ran.await(3, TimeUnit.SECONDS))
    println("main unblocked after it: " + done.await(5, TimeUnit.SECONDS))
    println("RESULT hang collector=$collectOn")
    exitProcess(0)
}
