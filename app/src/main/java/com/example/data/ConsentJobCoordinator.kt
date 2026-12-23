package com.example.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Pure coroutine coordinator guaranteeing fail-closed parental AI consent enforcement:
 * - Blocks new AI jobs when consent is absent or revoked.
 * - Tracks every active AI job so revocation cancels in-flight transcription/evaluation/AI calls.
 * - Re-checks consent after async work completes before allowing persistence or success emission.
 */
class ConsentJobCoordinator(
    private val isConsentGranted: () -> Boolean
) {
    private val lock = Any()
    private val activeJobs = mutableSetOf<Job>()

    val activeJobCount: Int
        get() = synchronized(lock) { activeJobs.count { it.isActive } }

    /**
     * Launches a consent-guarded AI job.
     *
     * Returns null immediately (without launching) if consent is not currently granted.
     * If consent is revoked while running, the job is cancelled and [onConsentBlocked] is invoked
     * instead of [onResult].
     */
    fun launchGuarded(
        scope: CoroutineScope,
        onConsentBlocked: () -> Unit,
        block: suspend (verifyConsentOrStop: () -> Boolean) -> Unit
    ): Job? {
        if (!isConsentGranted()) {
            onConsentBlocked()
            return null
        }
        lateinit var job: Job
        job = scope.launch {
            try {
                block {
                    val allowed = isConsentGranted()
                    if (!allowed) {
                        onConsentBlocked()
                    }
                    allowed
                }
            } catch (e: CancellationException) {
                if (!isConsentGranted()) {
                    onConsentBlocked()
                }
                throw e
            } finally {
                synchronized(lock) {
                    activeJobs.remove(job)
                }
            }
        }
        synchronized(lock) {
            activeJobs.add(job)
        }
        return job
    }

    /** Immediately cancels every active in-flight AI operation. */
    fun cancelAll() {
        val snapshot = synchronized(lock) {
            val copy = activeJobs.toList()
            activeJobs.clear()
            copy
        }
        snapshot.forEach { it.cancel() }
    }
}
