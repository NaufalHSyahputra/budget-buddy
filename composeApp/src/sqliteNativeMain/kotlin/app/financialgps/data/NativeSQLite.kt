package app.financialgps.data

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import okio.Path

internal actual val storageDispatcher get() = Dispatchers.IO

internal actual fun persistDatabaseFile(path: Path) = Unit

internal actual fun openSQLite(path: String): SQLiteConnection {
    val connection = BundledSQLiteDriver().open(path)
    return object : SQLiteConnection {
        override fun prepare(sql: String): SQLiteStatement {
            val statement = connection.prepare(sql)
            return object : SQLiteStatement {
                override fun step() = statement.step()
                override fun bindNull(index: Int) = statement.bindNull(index)
                override fun bindLong(index: Int, value: Long) = statement.bindLong(index, value)
                override fun bindDouble(index: Int, value: Double) = statement.bindDouble(index, value)
                override fun bindText(index: Int, value: String) = statement.bindText(index, value)
                override fun bindBlob(index: Int, value: ByteArray) = statement.bindBlob(index, value)
                override fun isNull(index: Int) = statement.isNull(index)
                override fun getLong(index: Int) = statement.getLong(index)
                override fun getDouble(index: Int) = statement.getDouble(index)
                override fun getText(index: Int) = statement.getText(index)
                override fun getBlob(index: Int) = statement.getBlob(index)
                override fun close() = statement.close()
            }
        }

        override fun close() = connection.close()
    }
}

internal actual fun SQLiteConnection.exportSnapshot(destination: Path) {
    prepare("VACUUM INTO ?").use {
        it.bindText(1, destination.toString())
        it.step()
    }
}

internal actual fun SQLiteConnection.prepareFileReplacement() {
    val mode = rows("PRAGMA journal_mode = DELETE") { it.getText(0) }.single()
    check(mode == "delete") { "Could not close the SQLite write-ahead log" }
}
