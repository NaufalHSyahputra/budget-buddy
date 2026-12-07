package app.financialgps.data

import okio.FileSystem

private val databaseLock = Any()

internal actual val databaseFileSystem: FileSystem get() = FileSystem.SYSTEM

internal actual fun <T> withDatabaseLock(block: () -> T): T = synchronized(databaseLock, block)

actual typealias SQLitePortabilityService = FileDatabasePortabilityService
