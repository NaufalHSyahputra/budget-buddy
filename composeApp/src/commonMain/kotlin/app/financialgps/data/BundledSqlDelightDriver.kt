package app.financialgps.data

import app.cash.sqldelight.Query
import app.cash.sqldelight.Transacter
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement

/** Synchronous SQLDelight adapter scoped to one caller and one bundled SQLite connection. */
internal class BundledSqlDelightDriver(private val connection: SQLiteConnection) : SqlDriver {
    private var transaction: Transacter.Transaction? = null
    private val listeners = mutableMapOf<String, MutableSet<Query.Listener>>()

    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> = connection.prepare(sql).use { statement ->
        binders?.invoke(Bindings(statement))
        QueryResult.Value(mapper(Cursor(statement)).value)
    }

    override fun execute(
        identifier: Int?,
        sql: String,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<Long> {
        connection.prepare(sql).use { statement ->
            binders?.invoke(Bindings(statement))
            while (statement.step()) { /* Drain statement. */ }
        }
        val verb = sql.trimStart().takeWhile { !it.isWhitespace() }.uppercase()
        val count = when (verb) {
            "INSERT", "UPDATE", "DELETE", "REPLACE" -> connection.longValue("SELECT changes()")
            else -> 0L
        }
        return QueryResult.Value(count)
    }

    override fun newTransaction(): QueryResult<Transacter.Transaction> {
        val parent = transaction
        if (parent == null) connection.execSQL("BEGIN IMMEDIATE")
        val next = object : Transacter.Transaction() {
            override val enclosingTransaction = parent

            override fun endTransaction(successful: Boolean): QueryResult<Unit> {
                try {
                    if (parent == null) connection.execSQL(if (successful) "COMMIT" else "ROLLBACK")
                } finally {
                    transaction = parent
                }
                return QueryResult.Unit
            }
        }
        transaction = next
        return QueryResult.Value(next)
    }

    override fun currentTransaction() = transaction

    override fun addListener(vararg queryKeys: String, listener: Query.Listener) {
        queryKeys.forEach { listeners.getOrPut(it, ::mutableSetOf).add(listener) }
    }

    override fun removeListener(vararg queryKeys: String, listener: Query.Listener) {
        queryKeys.forEach { listeners[it]?.remove(listener) }
    }

    override fun notifyListeners(vararg queryKeys: String) {
        queryKeys.flatMap { listeners[it].orEmpty() }.toSet().forEach { it.queryResultsChanged() }
    }

    override fun close() = connection.close()

    private class Bindings(private val statement: SQLiteStatement) : SqlPreparedStatement {
        override fun bindBytes(index: Int, bytes: ByteArray?) =
            if (bytes == null) statement.bindNull(index + 1) else statement.bindBlob(index + 1, bytes)

        override fun bindLong(index: Int, long: Long?) =
            if (long == null) statement.bindNull(index + 1) else statement.bindLong(index + 1, long)

        override fun bindDouble(index: Int, double: Double?) =
            if (double == null) statement.bindNull(index + 1) else statement.bindDouble(index + 1, double)

        override fun bindString(index: Int, string: String?) =
            if (string == null) statement.bindNull(index + 1) else statement.bindText(index + 1, string)

        override fun bindBoolean(index: Int, boolean: Boolean?) = bindLong(index, boolean?.toSqlFlag())
    }

    private class Cursor(private val statement: SQLiteStatement) : SqlCursor {
        override fun next() = QueryResult.Value(statement.step())
        override fun getString(index: Int) = if (statement.isNull(index)) null else statement.getText(index)
        override fun getLong(index: Int) = if (statement.isNull(index)) null else statement.getLong(index)
        override fun getBytes(index: Int) = if (statement.isNull(index)) null else statement.getBlob(index)
        override fun getDouble(index: Int) = if (statement.isNull(index)) null else statement.getDouble(index)
        override fun getBoolean(index: Int) = getLong(index)?.let { it != 0L }
    }
}

internal fun Boolean.toSqlFlag(): Long = if (this) 1 else 0

internal fun SQLiteConnection.longValue(sql: String): Long = prepare(sql).use {
    check(it.step())
    it.getLong(0)
}

internal fun <T> SQLiteConnection.rows(sql: String, read: (SQLiteStatement) -> T): List<T> =
    prepare(sql).use { statement -> buildList { while (statement.step()) add(read(statement)) } }
