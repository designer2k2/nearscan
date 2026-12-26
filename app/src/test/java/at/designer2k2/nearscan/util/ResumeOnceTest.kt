package at.designer2k2.nearscan.util

import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.suspendCancellableCoroutine
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

class ResumeOnceTest {

    @Test
    fun `second resume is ignored instead of throwing Already resumed`() = runTest {
        val results = mutableListOf<Boolean>()
        val value = suspendCancellableCoroutine<String> { cont ->
            val once = ResumeOnce(cont)
            results += once.resume("first")
            results += once.resume("second")
        }
        assertEquals("first", value)
        assertEquals(listOf(true, false), results)
    }

    @Test
    fun `concurrent resumes from two threads resume exactly once`() = runTest {
        repeat(200) {
            val winners = java.util.concurrent.atomic.AtomicInteger()
            val pool = Executors.newFixedThreadPool(2)
            val value = suspendCancellableCoroutine<Int> { cont ->
                val once = ResumeOnce(cont)
                val go = CountDownLatch(1)
                repeat(2) { n ->
                    pool.execute {
                        go.await()
                        if (once.resume(n)) winners.incrementAndGet()
                    }
                }
                go.countDown()
            }
            pool.shutdown()
            pool.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS)
            assertEquals(1, winners.get())
            assertEquals(true, value == 0 || value == 1)
        }
    }
}
