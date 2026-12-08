package app.financialgps.sync

internal sealed interface SqlValue {
    data object Null : SqlValue
    data class Integer(val value: Long) : SqlValue
    data class Text(val value: String) : SqlValue
    data class Real(val value: Double) : SqlValue
    data class Blob(val value: ByteArray) : SqlValue
}

internal data class SyncRecord(
    val table: SyncTable,
    val id: String,
    val hlc: String,
    val device: String,
    val deletedAt: Long?,
    val fields: Map<String, SqlValue>,
) {
    init {
        require(id.isNotBlank() && id.length <= 256)
        require(HlcStamp.parse(hlc).device == device)
        require(deletedAt == null || deletedAt >= 0L)
    }

    val generatedFee get() = table.local == "transactions" && fields["parent_transaction_id"] is SqlValue.Text

    fun columns() = mapOf(
        "id" to SqlValue.Text(id), "updated_hlc" to SqlValue.Text(hlc),
        "origin_device_id" to SqlValue.Text(device),
        "deleted_at_epoch" to (deletedAt?.let(SqlValue::Integer) ?: SqlValue.Null),
    ) + fields
}

internal data class SyncStatement(val sql: String, val args: List<SqlValue> = emptyList(), val wantRows: Boolean = false)
