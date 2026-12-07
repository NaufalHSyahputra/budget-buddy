package app.financialgps.data

import okio.FileSystem
import platform.Foundation.NSRecursiveLock

private val databaseLock = NSRecursiveLock()

internal actual val databaseFileSystem: FileSystem get() = FileSystem.SYSTEM

internal actual fun <T> withDatabaseLock(block: () -> T): T {
    databaseLock.lock()
    try {
        return block()
    } finally {
        databaseLock.unlock()
    }
}

actual typealias SQLitePortabilityService = FileDatabasePortabilityService
