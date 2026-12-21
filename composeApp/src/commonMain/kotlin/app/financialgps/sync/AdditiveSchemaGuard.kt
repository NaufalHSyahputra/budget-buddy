package app.financialgps.sync

internal object AdditiveSchemaGuard {
    private val bootstrap = listOf(
        SyncStatement("""CREATE TABLE IF NOT EXISTS _sync_meta (
            id INTEGER PRIMARY KEY CHECK (id = 1), e2ee INTEGER NOT NULL, salt TEXT, verifier TEXT)"""),
        SyncStatement("""CREATE TABLE IF NOT EXISTS _sync_changes (
            seq INTEGER PRIMARY KEY AUTOINCREMENT, table_name TEXT NOT NULL, record_id TEXT NOT NULL,
            UNIQUE(table_name, record_id))"""),
    ) + syncTables.map {
        SyncStatement("CREATE TABLE IF NOT EXISTS ${it.remote} (id TEXT PRIMARY KEY)")
    }

    suspend fun initialize(session: HranaSession) = with(session) {
        execute(bootstrap)
        val introspection = execute(syncTables.map { SyncStatement("PRAGMA table_info(${it.remote})", wantRows = true) })
        val additions = syncTables.zip(introspection).flatMap { (table, result) ->
            val name = table.remote
            val known = result.rows.mapNotNull { it.text("name") }.toSet()
            val columns = listOf("updated_hlc TEXT NOT NULL DEFAULT ''", "deleted_at_epoch INTEGER",
                "origin_device_id TEXT NOT NULL DEFAULT ''") + table.fields.map { "${it.name} ${it.remoteKind.sql}${it.defaultSql}" }
            columns.filterNot { it.substringBefore(' ') in known }.map {
                SyncStatement("ALTER TABLE $name ADD COLUMN $it")
            }
        }
        execute(additions, ignoreDuplicateColumns = true)
        execute(syncTables.flatMap { table ->
            val name = table.remote
            listOf(
                SyncStatement("CREATE INDEX IF NOT EXISTS bb_${name}_hlc ON $name(updated_hlc)"),
                SyncStatement("""CREATE TRIGGER IF NOT EXISTS bb_${name}_insert AFTER INSERT ON $name
                    BEGIN INSERT INTO _sync_changes(table_name, record_id) VALUES ('$name', NEW.id); END"""),
                // An outer UPSERT can override a trigger's OR REPLACE conflict policy.
                SyncStatement("""CREATE TRIGGER IF NOT EXISTS bb_${name}_update AFTER UPDATE ON $name
                    BEGIN
                        DELETE FROM _sync_changes WHERE table_name = '$name' AND record_id = NEW.id;
                        INSERT INTO _sync_changes(table_name, record_id) VALUES ('$name', NEW.id);
                    END"""),
                SyncStatement("""INSERT OR IGNORE INTO _sync_changes(table_name, record_id)
                    SELECT '$name', id FROM $name WHERE updated_hlc != ''
                    AND NOT EXISTS (SELECT 1 FROM _sync_changes WHERE table_name = '$name' AND record_id = $name.id)"""),
            )
        })
    }

    fun decode(table: SyncTable, columns: Map<String, SqlValue>): SyncRecord = SyncRecord(
        table, requireNotNull(columns.text("id")), requireNotNull(columns.text("updated_hlc")),
        requireNotNull(columns.text("origin_device_id")), columns.long("deleted_at_epoch"),
        columns.filterKeys { it in table.byName },
    )

    fun upsert(row: SyncRecord, initializeOnly: Boolean = false): SyncStatement {
        val values = row.columns()
        val table = row.table.remote
        val assignments = values.keys.filterNot { it == "id" }.joinToString { "$it = excluded.$it" }
        if (initializeOnly) return SyncStatement(
            "INSERT INTO $table (${values.keys.joinToString()}) VALUES (${values.keys.joinToString { "?" }}) ON CONFLICT(id) DO NOTHING",
            values.values.toList(),
        )
        // A stale edit from a disconnected device never resurrects a deletion.
        return SyncStatement(
            """INSERT INTO $table (${values.keys.joinToString()}) VALUES (${values.keys.joinToString { "?" }})
                ON CONFLICT(id) DO UPDATE SET $assignments WHERE ${if (row.table.replaceable || row.generatedFee) "excluded.updated_hlc > $table.updated_hlc"
                    else "(excluded.deleted_at_epoch IS NOT NULL AND $table.deleted_at_epoch IS NULL) OR " +
                        "((excluded.deleted_at_epoch IS NULL) = ($table.deleted_at_epoch IS NULL) AND excluded.updated_hlc > $table.updated_hlc)"}""",
            values.values.toList(),
        )
    }
}
