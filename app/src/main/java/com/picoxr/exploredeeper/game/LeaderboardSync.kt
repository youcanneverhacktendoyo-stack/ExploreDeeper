package com.picoxr.exploredeeper.game

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Drains locally stored [ScoreRecord]s flagged `pendingUpload` to the online leaderboard.
 *
 * - All network work runs on [Dispatchers.IO]; callers may invoke [flush] from any thread.
 * - Triggers are coalesced: at most one flush is in flight, and a trigger arriving mid-flush
 *   schedules one more pass so records submitted during upload are not stranded.
 * - A failed upload keeps every remaining record pending for the next app/startup retry;
 *   successfully uploaded rows are cleared via [LeaderboardRepository.markUploaded].
 */
class LeaderboardSync(
    private val repository: LeaderboardRepository,
    private val adapter: OnlineLeaderboardAdapter,
) : Closeable {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = AtomicBoolean(false)
    private val rerunRequested = AtomicBoolean(false)

    fun flush() {
        if (!inFlight.compareAndSet(false, true)) {
            rerunRequested.set(true)
            return
        }
        scope.launch {
            try {
                do {
                    rerunRequested.set(false)
                    drainPending()
                } while (rerunRequested.get())
            } finally {
                inFlight.set(false)
            }
        }
    }

    private fun drainPending() {
        val pending = repository.pendingUploads()
        if (pending.isEmpty()) return
        for (record in pending) {
            val result = adapter.upload(record)
            if (result.isSuccess) {
                repository.markUploaded(record.timestampMillis)
            } else {
                // Keep this row and everything behind it pending; retry on next flush/startup.
                Log.w(TAG, "upload deferred depth=${record.maximumDepth} score=${record.score}")
                break
            }
        }
    }

    override fun close() {
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    private companion object {
        const val TAG = "LeaderboardSync"
    }
}
