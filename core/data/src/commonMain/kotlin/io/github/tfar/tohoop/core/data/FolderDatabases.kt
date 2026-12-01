package io.github.tfar.tohoop.core.data

import app.cash.sqldelight.db.SqlDriver
import io.github.tfar.tohoop.core.data.db.TohoopDatabase
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * One SQLite database per shared folder (ADR-0017). The first folder keeps `tohoop.db`, so
 * installs from before several folders need no migration. Platforms give [driver].
 */
internal class FolderDatabases(
    private val driver: (fileName: String) -> SqlDriver,
    private val deleteFile: (fileName: String) -> Unit,
) {
    // A coroutine mutex, not @Synchronized: @Synchronized works only on the JVM (ADR-0033).
    private val mutex = Mutex()
    private val open = mutableMapOf<String, Pair<SqlDriver, TohoopDatabase>>()

    suspend fun open(localId: String): TohoopDatabase =
        mutex.withLock {
            open.getOrPut(localId) { driver(fileName(localId)).let { it to TohoopDatabase(it) } }.second
        }

    /** Closes and deletes the database of a removed folder. */
    suspend fun delete(localId: String): Unit =
        mutex.withLock {
            open.remove(localId)?.first?.close()
            deleteFile(fileName(localId))
        }

    companion object {
        fun fileName(localId: String): String =
            if (localId ==
                AccountSettings.MAIN_FOLDER
            ) {
                "tohoop.db"
            } else {
                "tohoop-${localId.filter { it.isLetterOrDigit() || it == '-' }}.db"
            }
    }
}
