package at.designer2k2.nearscan.util

import kotlinx.coroutines.CancellableContinuation
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Guards a [CancellableContinuation] against being resumed twice. A broadcast receiver (main
 * thread) and the scan coroutine's own fallback path can both reach `resume`; checking
 * `cont.isActive` first isn't atomic, so both could pass it and the loser threw
 * `IllegalStateException: Already resumed`, which killed the process.
 */
class ResumeOnce<T>(private val cont: CancellableContinuation<T>) {
    private val done = AtomicBoolean(false)

    /** Resumes with [value] if nobody has yet; returns whether this call was the one that did. */
    fun resume(value: T): Boolean {
        if (!done.compareAndSet(false, true)) return false
        if (cont.isActive) cont.resume(value)
        return true
    }
}
