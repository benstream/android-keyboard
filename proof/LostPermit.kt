@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.scheduling.BlockingContext
import kotlinx.coroutines.scheduling.CoroutineScheduler
import kotlinx.coroutines.scheduling.NonBlockingContext
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    val maxIterations = args[0].toLong()
    val maxSeconds = args[1].toLong()
    println("coroutines jar: " + Dispatchers::class.java.protectionDomain.codeSource.location)
    val scheduler = CoroutineScheduler(1, 2, Long.MAX_VALUE)
    val start = System.nanoTime()
    var i = 0L
    while (i < maxIterations && System.nanoTime() - start < maxSeconds * 1_000_000_000L) {
        val cpuLatch = CountDownLatch(1)
        scheduler.dispatch({ cpuLatch.countDown() }, NonBlockingContext, false)
        check(cpuLatch.await(1, TimeUnit.SECONDS)) { "Failed to start CPU worker on iteration $i" }
        val ioLatch = CountDownLatch(1)
        scheduler.dispatch({ ioLatch.countDown() }, BlockingContext, false)
        ioLatch.await()
        val finalLatch = CountDownLatch(1)
        scheduler.dispatch({ finalLatch.countDown() }, NonBlockingContext, false)
        if (!finalLatch.await(1, TimeUnit.SECONDS)) {
            println("scheduler: $scheduler")
            val revived = CountDownLatch(1)
            scheduler.dispatch({ revived.countDown() }, BlockingContext, false)
            revived.await(3, TimeUnit.SECONDS)
            println("stranded task ran after one extra dispatch: " + finalLatch.await(3, TimeUnit.SECONDS))
            println("RESULT hang iteration=$i")
            exitProcess(0)
        }
        i++
    }
    println("RESULT nohang iterations=$i")
    exitProcess(0)
}
