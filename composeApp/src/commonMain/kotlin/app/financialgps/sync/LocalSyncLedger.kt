package app.financialgps.sync

import app.financialgps.data.FinanceSchema
import app.financialgps.data.SQLiteConnection
import app.financialgps.data.SQLiteStatement
import app.financialgps.data.execSQL
import kotlinx.serialization.json.JsonPrimitive
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

internal fun SQLiteConnection.execute(sql: String, vararg args: SqlValue) = prepare(sql).use {
    it.bind(args)
    while (it.step()) Unit
}

internal fun <T> SQLiteConnection.select(sql: String, vararg args: SqlValue, map: (SQLiteStatement) -> T): List<T> =
    prepare(sql).use { stmt ->
        stmt.bind(args)
        buildList { while (stmt.step()) add(map(stmt)) }
    }

private fun SQLiteStatement.bind(args: Array<out SqlValue>) = args.forEachIndexed { index, arg ->
    val slot = index + 1
    when (arg) {
        SqlValue.Null -> bindNull(slot)
        is SqlValue.Integer -> bindLong(slot, arg.value)
        is SqlValue.Text -> bindText(slot, arg.value)
        is SqlValue.Real -> bindDouble(slot, arg.value)
        is SqlValue.Blob -> bindBlob(slot, arg.value)
    }
}

private fun SQLiteStatement.value(index: Int, kind: Kind): SqlValue = if (isNull(index)) SqlValue.Null else when (kind) {
    Kind.INTEGER -> SqlValue.Integer(getLong(index))
    Kind.TEXT -> SqlValue.Text(getText(index))
    Kind.REAL -> SqlValue.Real(getDouble(index))
    Kind.BLOB -> SqlValue.Blob(getBlob(index))
}

private fun text(value: String) = SqlValue.Text(value)
private fun integer(value: Long) = SqlValue.Integer(value)
private fun String.sqlLiteral() = "'" + replace("'", "''") + "'"

internal val localSyncTriggers: List<String> = localSyncTables.flatMap { table ->
    val capture = "(SELECT capture FROM sync_local_state WHERE id = 1) = 1"
    val name = table.local
    val trackColumns = (table.fields.map(Fields::name) + "deleted_at_epoch").joinToString()
    listOf(
        """CREATE TRIGGER sync_${name}_insert AFTER INSERT ON $name WHEN $capture
            BEGIN INSERT OR IGNORE INTO sync_dirty VALUES ('$name', NEW.rowid); END""",
        """CREATE TRIGGER sync_${name}_update AFTER UPDATE OF $trackColumns ON $name WHEN $capture
            BEGIN INSERT OR IGNORE INTO sync_dirty VALUES ('$name', NEW.rowid); END""",
        """CREATE TRIGGER sync_${name}_delete BEFORE DELETE ON $name WHEN OLD.sync_id IS NOT NULL AND $capture
            BEGIN INSERT OR REPLACE INTO sync_deleted VALUES ('$name', OLD.sync_id, OLD.rowid); END""",
    )
} + listOf(
    """CREATE TRIGGER sync_delete_tx_links AFTER UPDATE OF deleted_at_epoch ON transactions
        WHEN OLD.deleted_at_epoch IS NULL AND NEW.deleted_at_epoch IS NOT NULL
        AND (SELECT capture FROM sync_local_state WHERE id = 1) = 1
        BEGIN
            UPDATE debt_records SET source_transaction_id = NULL WHERE source_transaction_id = CAST(NEW.id AS TEXT);
            UPDATE debt_repayments SET transaction_id = NULL WHERE transaction_id = CAST(NEW.id AS TEXT);
            UPDATE recurring_occurrences SET linked_transaction_id = NULL WHERE linked_transaction_id = CAST(NEW.id AS TEXT);
            DELETE FROM reviewed_transactions WHERE transaction_id = NEW.id;
        END""",
    """CREATE TRIGGER sync_delete_debt_links AFTER UPDATE OF deleted_at_epoch ON debt_records
        WHEN OLD.deleted_at_epoch IS NULL AND NEW.deleted_at_epoch IS NOT NULL
        AND (SELECT capture FROM sync_local_state WHERE id = 1) = 1
        BEGIN
            UPDATE transactions SET deleted_at_epoch = 0 WHERE debt_record_id = NEW.id AND deleted_at_epoch IS NULL;
            UPDATE debt_repayments SET deleted_at_epoch = 0 WHERE debt_record_id = NEW.id AND deleted_at_epoch IS NULL;
        END""",
    """CREATE TRIGGER sync_delete_category_links AFTER UPDATE OF deleted_at_epoch ON categories
        WHEN OLD.deleted_at_epoch IS NULL AND NEW.deleted_at_epoch IS NOT NULL
        AND (SELECT capture FROM sync_local_state WHERE id = 1) = 1
        BEGIN
            UPDATE user_category_rules SET deleted_at_epoch = 0 WHERE category_id = CAST(NEW.id AS TEXT) AND deleted_at_epoch IS NULL;
            UPDATE merchant_category_memory SET deleted_at_epoch = 0, auto_post_enabled = 0 WHERE category_id = NEW.id AND deleted_at_epoch IS NULL;
            DELETE FROM learned_category_rules WHERE category_id = CAST(NEW.id AS TEXT);
            DELETE FROM learned_rule_candidates WHERE category_id = CAST(NEW.id AS TEXT);
        END""",
)

@OptIn(ExperimentalUuidApi::class)
internal object LocalSyncLedger {
    fun identity(db: SQLiteConnection): LocalSyncIdentity = db.select("SELECT device_id, database_id FROM sync_local_state WHERE id = 1") {
        LocalSyncIdentity(it.getText(0), it.getText(1))
    }.single()

    fun clockWatermark(db: SQLiteConnection): String =
        db.select("SELECT clock_hlc FROM sync_local_state WHERE id = 1") { it.getText(0) }.single()

    fun renewDatabaseIdentity(db: SQLiteConnection, current: LocalSyncIdentity, watermark: String) {
        db.execute("UPDATE sync_local_state SET device_id = ?, database_id = ?, clock_hlc = max(clock_hlc, ?) WHERE id = 1",
            text(current.device), text(Uuid.random().toString()), text(watermark))
    }

    fun initialize(db: SQLiteConnection, now: Long) {
        if (db.select("SELECT 1 FROM sync_local_state WHERE id = 1") { true }.isNotEmpty()) return
        db.execute("INSERT INTO sync_local_state(id, device_id, database_id) VALUES (1, ?, ?)",
            text(Uuid.random().toString()), text(Uuid.random().toString()))
        localSyncTables.forEach { table ->
            db.execSQL("INSERT OR IGNORE INTO sync_dirty SELECT '${table.local}', rowid FROM ${table.local} WHERE updated_hlc = ''")
        }
        stamp(db, now, backfill = true)
    }

    fun stamp(db: SQLiteConnection, now: Long, backfill: Boolean = false): Boolean {
        val dirty = db.select("SELECT table_name, local_rowid FROM sync_dirty ORDER BY local_rowid") {
            it.getText(0) to it.getLong(1)
        }.groupBy({ it.first }, { it.second })
        val deleted = db.select("SELECT table_name, sync_id FROM sync_deleted") { it.getText(0) to it.getText(1) }
        if (dirty.isEmpty() && deleted.isEmpty()) return false
        val device = identity(db).device
        val persisted = clockWatermark(db)
        val clock = HybridLogicalClock(device, persisted)
        var watermark = persisted
        db.execSQL("UPDATE sync_local_state SET capture = 0 WHERE id = 1")
        deleted.forEach { (name, id) ->
            watermark = clock.tick(now)
            db.execute("INSERT OR REPLACE INTO sync_tombstones VALUES (?, ?, ?, ?, ?)",
                text(name), text(id), text(watermark), integer(now), text(device))
        }
        localSyncTables.forEach { table ->
            val ids = dirty[table.local].orEmpty()
            for (rowId in ids) {
                val key = db.select("SELECT sync_id FROM ${table.local} WHERE rowid = ?", integer(rowId)) {
                    if (it.isNull(0)) "" else it.getText(0)
                }.singleOrNull() ?: continue
                val syncId = key.ifEmpty { allocateId(db, table, rowId, backfill) }
                watermark = clock.tick(now)
                db.execute("""UPDATE ${table.local} SET sync_id = ?, updated_hlc = ?, origin_device_id = ?,
                    deleted_at_epoch = CASE WHEN deleted_at_epoch = 0 THEN ? ELSE deleted_at_epoch END WHERE rowid = ?""",
                    text(syncId), text(watermark), text(device), integer(now), integer(rowId))
                db.execute("DELETE FROM sync_tombstones WHERE table_name = ? AND sync_id = ?", text(table.local), text(syncId))
            }
        }
        db.execute("UPDATE sync_local_state SET clock_hlc = ?, capture = 1 WHERE id = 1", text(watermark))
        db.execSQL("DELETE FROM sync_dirty")
        db.execSQL("DELETE FROM sync_deleted")
        return true
    }

    private fun allocateId(db: SQLiteConnection, table: SyncTable, rowId: Long, backfill: Boolean): String {
        if (table.local == "transactions") {
            if (!backfill) {
                val generated = generatedTransactionId(db, rowId)
                if (generated != null) {
                    db.execute("UPDATE transaction_identities SET uuid = ? WHERE transaction_id = ?", text(generated), integer(rowId))
                    return generated
                }
            }
            return db.select("SELECT uuid FROM transaction_identities WHERE transaction_id = ?", integer(rowId)) { it.getText(0) }.single()
        }
        if (table.local == "budget_revisions") {
            return db.select("""SELECT b.sync_id, r.effective_on FROM budget_revisions r
                JOIN budgets b ON b.id=r.budget_id WHERE r.rowid = ?""", integer(rowId)) {
                "${it.getText(0)}@${it.getText(1)}"
            }.single()
        }
        if (table.local == "recurring_occurrences") {
            return db.select("SELECT series_id, scheduled_date_epoch FROM recurring_occurrences WHERE rowid = ?", integer(rowId)) {
                "${it.getText(0)}@${it.getLong(1)}"
            }.single()
        }
        if (table.idKind == Kind.TEXT) {
            return db.select("SELECT id FROM ${table.local} WHERE rowid = ?", integer(rowId)) { it.getText(0) }.single()
        }
        if (table.local == "categories" && (backfill || rowId <= 3)) {
            val seed = db.select("SELECT type, name FROM categories WHERE rowid = ?", integer(rowId)) { row ->
                FinanceSchema.defaultCategories.indexOfFirst {
                    it.id == rowId || it.type == row.getText(0) && (it.name == row.getText(1) || it.previousName == row.getText(1))
                }
            }.single()
            if (seed >= 0) return "budgetbuddy-category-$seed"
        }
        return Uuid.random().toString()
    }

    private fun generatedTransactionId(db: SQLiteConnection, rowId: Long): String? {
        val parent = db.select("""SELECT i.uuid FROM transactions t JOIN transaction_identities i
            ON i.transaction_id = t.parent_transaction_id WHERE t.id = ?""", integer(rowId)) { it.getText(0) }.singleOrNull()
        if (parent != null && parent.length == 36) {
            // A transfer has one generated fee even if two devices add it concurrently.
            val first = parent.first().digitToIntOrNull(16) ?: return null
            return (first xor 8).toString(16) + parent.drop(1)
        }
        return db.select("""SELECT series_id, scheduled_date_epoch FROM recurring_occurrences
            WHERE linked_transaction_id = ?""", text(rowId.toString())) {
            val series = it.getText(0)
            val tail = series.takeLast(8).toUIntOrNull(16)
            if (series.length != 36 || tail == null) null else {
                // All posting paths share one UUIDv8 per occurrence.
                val epochDay = (it.getLong(1) / 86_400_000L).toUInt()
                series.replaceRange(14, 15, "8").dropLast(8) + (tail xor epochDay).toString(16).padStart(8, '0')
            }
        }.singleOrNull()
    }

    fun changes(db: SQLiteConnection, after: String): List<SyncRecord> = syncTables.flatMap { table ->
        val fields = table.fields.joinToString { it.name }
        val records = db.select(
            """SELECT sync_id, updated_hlc, origin_device_id, deleted_at_epoch, $fields
                FROM ${table.local} WHERE updated_hlc > ? ${table.where} ORDER BY updated_hlc""", text(after),
        ) { row ->
            val values = table.fields.mapIndexed { index, field -> field.name to row.value(index + 4, field.kind) }.toMap()
            SyncRecord(table, row.getText(0), row.getText(1), row.getText(2),
                if (row.isNull(3)) null else row.getLong(3), values)
        }.map { record ->
            record.copy(fields = record.fields.mapValues { (name, value) ->
                val field = table.byName.getValue(name)
                if (field.parent == null || value == SqlValue.Null) {
                    mapRuleReferences(name, value) { parent, id ->
                        db.select("SELECT sync_id FROM $parent WHERE id = ?", integer(id.content.toLong())) {
                            JsonPrimitive(it.getText(0))
                        }.single()
                    }
                } else {
                    val parent = localSyncTables.single { it.local == field.parent }
                    val arg = if (parent.idKind == Kind.INTEGER && value is SqlValue.Text) integer(value.value.toLong()) else value
                    db.select("SELECT sync_id FROM ${parent.local} WHERE id = ?", arg) { text(it.getText(0)) }.single()
                }
            })
        }
        val tombstones = if (table.segment != null) emptyList() else db.select("""SELECT sync_id, updated_hlc, origin_device_id,
            deleted_at_epoch FROM sync_tombstones WHERE table_name = ? AND updated_hlc > ?""", text(table.local), text(after)) {
            SyncRecord(table, it.getText(0), it.getText(1), it.getText(2), it.getLong(3), emptyMap())
        }
        (records + tombstones).sortedBy(SyncRecord::hlc)
    }

    fun merge(db: SQLiteConnection, records: List<SyncRecord>, now: Long) {
        if (records.isEmpty()) return
        db.execSQL("PRAGMA defer_foreign_keys = ON")
        db.execSQL("UPDATE sync_local_state SET capture = 0 WHERE id = 1")
        val device = identity(db).device
        val stored = clockWatermark(db)
        val clock = HybridLogicalClock(device, stored)
        val observed = clock.update(records.maxOf(SyncRecord::hlc), now)
        val accepted = records.filter { record ->
            val current = localVersion(db, record)
            current == null || shouldApplySyncRecord(current.first, current.second, record)
        }
        val identifiers = allocateLocalIds(db, accepted)
        for (record in accepted.sortedWith(compareBy({ syncTables.indexOf(it.table) }, { it.hlc }))) {
            if (record.deletedAt != null && (record.fields.isEmpty() || record.table.replaceable)) {
                applyDetachedTombstone(db, record)
                continue
            }
            applyRecord(db, record, identifiers)
        }
        db.execute("UPDATE sync_local_state SET clock_hlc = ?, capture = 1 WHERE id = 1", text(observed))
    }

    private fun localVersion(db: SQLiteConnection, record: SyncRecord): Pair<String, Boolean>? =
        db.select("SELECT updated_hlc, deleted_at_epoch FROM ${record.table.local} WHERE sync_id = ?", text(record.id)) {
            it.getText(0) to !it.isNull(1)
        }.singleOrNull() ?: db.select("SELECT updated_hlc FROM sync_tombstones WHERE table_name = ? AND sync_id = ?",
            text(record.table.local), text(record.id)) { it.getText(0) to true }.singleOrNull()

    private fun allocateLocalIds(db: SQLiteConnection, records: List<SyncRecord>): Map<Pair<String, String>, SqlValue> {
        val next = mutableMapOf<String, Long>()
        return buildMap {
            for (record in records) {
                val table = record.table
                if (table.idKind == null || record.fields.isEmpty() || record.deletedAt != null && table.replaceable) continue
                val existing = lookupId(db, table.local, record.id)
                val allocated = existing ?: if (table.idKind == Kind.TEXT) text(record.id) else {
                    val current = next.getOrPut(table.local) {
                        db.select("""SELECT max(coalesce((SELECT max(id) FROM ${table.local}), 0),
                            coalesce((SELECT seq FROM sqlite_sequence WHERE name = ?), 0))""", text(table.local)) { it.getLong(0) }.single()
                    }
                    check(current < Long.MAX_VALUE)
                    next[table.local] = current + 1
                    integer(current + 1)
                }
                put(table.local to record.id, allocated)
            }
        }
    }

    private fun lookupId(db: SQLiteConnection, table: String, syncId: String): SqlValue? {
        val kind = localSyncTables.single { it.local == table }.idKind ?: return null
        return db.select("SELECT id FROM $table WHERE sync_id = ?", text(syncId)) { it.value(0, kind) }.singleOrNull()
    }

    private fun applyDetachedTombstone(db: SQLiteConnection, record: SyncRecord) {
        val id = text(record.id)
        db.execute("DELETE FROM ${record.table.local} WHERE sync_id = ?", id)
        db.execute("INSERT OR REPLACE INTO sync_tombstones VALUES (?, ?, ?, ?, ?)", text(record.table.local), id,
            text(record.hlc), integer(checkNotNull(record.deletedAt)), text(record.device))
    }

    private fun applyRecord(db: SQLiteConnection, record: SyncRecord, ids: Map<Pair<String, String>, SqlValue>) {
        val table = record.table
        val localId = ids[table.local to record.id]
        val values = linkedMapOf<String, SqlValue>()
        if (localId != null) values["id"] = localId
        for ((name, value) in record.fields) {
            val field = table.byName[name] ?: continue
            if (name == "principal_base_idr" && value == SqlValue.Null) continue
            values[name] = if (field.parent == null || value == SqlValue.Null) {
                mapRuleReferences(name, value) { parent, id ->
                    val local = ids[parent to id.content] ?: lookupId(db, parent, id.content)
                    val localId = (local as? SqlValue.Integer)?.value ?: error("Rule has a missing dependency")
                    if (parent == "budgets") JsonPrimitive(localId.toString()) else JsonPrimitive(localId)
                }
            } else {
                val key = (value as SqlValue.Text).value
                val local = ids[field.parent to key] ?: lookupId(db, field.parent, key)
                    ?: error("Sync record has a missing dependency")
                if (field.kind == Kind.TEXT && local is SqlValue.Integer) text(local.value.toString()) else local
            }
        }
        values["sync_id"] = text(record.id)
        values["updated_hlc"] = text(record.hlc)
        values["origin_device_id"] = text(record.device)
        values["deleted_at_epoch"] = record.deletedAt?.let(::integer) ?: SqlValue.Null
        val budgetRetired = record.deletedAt == null && table.local == "budgets" &&
            values["budget_mode"] != text("ADDED_ONLY") && values["is_archived"] != integer(1) &&
            resolveBudgetOverlap(db, record, values)
        resolveNameCollision(db, table, record.id, values)
        val target = when (table.local) {
            "budget_revisions" -> "budget_id, effective_on"
            "recurring_occurrences" -> "series_id, scheduled_date_epoch"
            else -> "id"
        }
        val unchanged = target.split(", ").toSet() + "id"
        val columns = values.keys
        val previous = db.select("SELECT 1 FROM ${table.local} WHERE sync_id = ?", text(record.id)) { true }.isNotEmpty()
        if (previous) {
            val updates = columns.filterNot { it in unchanged }
            db.execute("UPDATE ${table.local} SET ${updates.joinToString { "$it = ?" }} WHERE sync_id = ?",
                *(updates.map(values::getValue) + text(record.id)).toTypedArray())
        } else {
            val updates = columns.filterNot { it in unchanged }.joinToString { "$it = excluded.$it" }
            db.execute("""INSERT INTO ${table.local} (${columns.joinToString()})
                VALUES (${columns.joinToString { "?" }}) ON CONFLICT($target) DO UPDATE SET $updates""",
                *values.values.toTypedArray())
        }
        if (budgetRetired) db.execute("INSERT OR IGNORE INTO sync_dirty VALUES ('budgets', ?)", checkNotNull(localId))
        if (table.local == "transactions") {
            db.execute("INSERT OR REPLACE INTO transaction_identities(uuid, transaction_id) VALUES (?, ?)",
                text(record.id), checkNotNull(localId))
        }
    }

    private fun resolveBudgetOverlap(db: SQLiteConnection, record: SyncRecord, values: MutableMap<String, SqlValue>): Boolean {
        val start = values.getValue("start_date")
        val end = values.getValue("end_date")
        val collisions = db.select("""SELECT id, updated_hlc FROM budgets
            WHERE category_id = ? AND id != ? AND deleted_at_epoch IS NULL
            AND budget_mode = 'CATEGORY_AUTO' AND is_archived = 0
            AND (end_date IS NULL OR end_date >= ?) AND (? IS NULL OR start_date <= ?)""",
            values.getValue("category_id"), values.getValue("id"), start, end, end) { it.getLong(0) to it.getText(1) }
        if (collisions.isEmpty()) return false
        if (collisions.any { it.second > record.hlc }) {
            values["deleted_at_epoch"] = integer(HlcStamp.parse(record.hlc).physical)
            return true
        }
        for ((local, _) in collisions) {
            db.execute("UPDATE budgets SET deleted_at_epoch = ? WHERE id = ?", integer(HlcStamp.parse(record.hlc).physical), integer(local))
            db.execute("INSERT OR IGNORE INTO sync_dirty VALUES ('budgets', ?)", integer(local))
        }
        return false
    }

    private fun resolveNameCollision(db: SQLiteConnection, table: SyncTable, syncId: String, values: MutableMap<String, SqlValue>) {
        if (table.local != "accounts" && table.local != "categories") return
        val name = values["name"] as? SqlValue.Text ?: return
        val type = if (table.local == "categories") " AND type = ${(values.getValue("type") as SqlValue.Text).value.sqlLiteral()}" else ""
        val collision = db.select("SELECT sync_id, deleted_at_epoch FROM ${table.local} WHERE name = ? AND sync_id != ?$type",
            name, text(syncId)) { it.getText(0) to !it.isNull(1) }.singleOrNull() ?: return
        val (otherId, otherDeleted) = collision
        val incomingDeleted = values.getValue("deleted_at_epoch") != SqlValue.Null
        if (!incomingDeleted && (otherDeleted || syncId < otherId)) {
            db.execute("UPDATE ${table.local} SET name = ? WHERE sync_id = ?", text("${name.value} · ${otherId.takeLast(8)}"), text(otherId))
        } else {
            values["name"] = text("${name.value} · ${syncId.takeLast(8)}")
        }
    }
}

internal data class LocalSyncIdentity(val device: String, val database: String)

internal fun shouldApplySyncRecord(localHlc: String, localDeleted: Boolean, incoming: SyncRecord): Boolean {
    if (incoming.table.replaceable || incoming.generatedFee) return incoming.hlc > localHlc
    val deleted = incoming.deletedAt != null
    return if (deleted != localDeleted) deleted else incoming.hlc > localHlc
}
