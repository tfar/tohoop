package io.github.tfar.tohoop.core.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration

/**
 * Plans local change uploads in [scope], for platforms without a job scheduler (desktop).
 * While a sync waits, later changes ride along. A change during a running sync plans a new one.
 */
public class CoroutineUploadScheduler(
    private val scope: CoroutineScope,
    private val upload: suspend () -> Unit,
) : UploadScheduler {
    private val mutex = Mutex()
    private var waiting: Job? = null

    override suspend fun schedule(delay: Duration) {
        mutex.withLock {
            if (waiting?.isActive == true) return
            waiting =
                scope.launch {
                    delay(delay)
                    // From here on, a new change needs a new upload.
                    mutex.withLock { waiting = null }
                    upload()
                }
        }
    }
}

/** One [CoroutineUploadScheduler] per folder (ADR-0017). [upload] syncs the folder with that local id. */
public class CoroutineFolderUploadScheduler(
    private val scope: CoroutineScope,
    private val upload: suspend (localId: String) -> Unit,
) : FolderUploadScheduler {
    private val schedulers = mutableMapOf<String, CoroutineUploadScheduler>()
    private val mutex = Mutex()

    override suspend fun schedule(
        localId: String,
        delay: Duration,
    ) {
        val scheduler =
            mutex.withLock {
                schedulers.getOrPut(
                    localId,
                ) { CoroutineUploadScheduler(scope) { upload(localId) } }
            }
        scheduler.schedule(delay)
    }
}
