package app.financialgps.data

import okio.FileSystem
import okio.Path

internal expect val databaseFileSystem: FileSystem

internal expect fun <T> withDatabaseLock(block: () -> T): T

internal expect val storageDispatcher: kotlinx.coroutines.CoroutineDispatcher

internal expect fun openSQLite(path: String): SQLiteConnection

internal expect fun persistDatabaseFile(path: Path)

internal expect fun SQLiteConnection.exportSnapshot(destination: Path)

internal expect fun SQLiteConnection.prepareFileReplacement()

internal interface SQLiteConnection : AutoCloseable {
    fun prepare(sql: String): SQLiteStatement
}

internal interface SQLiteStatement : AutoCloseable {
    fun step(): Boolean
    fun bindNull(index: Int)
    fun bindLong(index: Int, value: Long)
    fun bindDouble(index: Int, value: Double)
    fun bindText(index: Int, value: String)
    fun bindBlob(index: Int, value: ByteArray)
    fun isNull(index: Int): Boolean
    fun getLong(index: Int): Long
    fun getDouble(index: Int): Double
    fun getText(index: Int): String
    fun getBlob(index: Int): ByteArray
}

internal fun SQLiteConnection.execSQL(sql: String) = prepare(sql).use { while (it.step()) Unit }
