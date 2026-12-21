package at.designer2k2.nearscan.service

import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * Counts distinct keys (BSSIDs, device addresses, cell identities) seen in the current session.
 * The live counters are documented and labelled as "found", i.e. unique — a plain per-record
 * count would make a stationary logger's number grow by the whole neighbourhood every round.
 */
class UniqueCounter {
    private val seen: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())

    val size: Int get() = seen.size

    /** Adds [keys] and returns the new total of distinct keys. */
    fun addAll(keys: Collection<String>): Int {
        seen.addAll(keys)
        return seen.size
    }

    /** Replaces the contents, e.g. when resuming a session from the database. */
    fun seed(keys: Collection<String>): Int {
        seen.clear()
        seen.addAll(keys)
        return seen.size
    }

    fun clear() = seen.clear()
}
