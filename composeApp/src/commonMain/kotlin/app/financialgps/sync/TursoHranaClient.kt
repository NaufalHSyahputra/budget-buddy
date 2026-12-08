package app.financialgps.sync

import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.encodedPath
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import kotlin.io.encoding.Base64

internal fun tursoEndpoint(input: String): String {
    val candidate = input.trim().let { if (it.startsWith("libsql://", true)) "https://" + it.substring(9) else it }
    require(candidate.startsWith("https://", true)) { "Enter a Turso HTTPS or libsql URL" }
    val url = Url(candidate)
    require(url.protocol == URLProtocol.HTTPS && url.host.isNotBlank() && url.user == null && url.password == null &&
        url.parameters.isEmpty() && url.fragment.isEmpty() && url.port == 443 &&
        url.encodedPath.trimEnd('/') in setOf("", "/v2/pipeline")) { "Enter a Turso database URL" }
    return URLBuilder(url).apply { encodedPath = "/v2/pipeline" }.buildString()
}

internal data class HranaResult(val rows: List<Map<String, SqlValue>>)
internal class HranaHttpError(val status: Int) : RuntimeException("Turso returned HTTP $status")
internal class HranaSqlError(val code: String, val details: String) : RuntimeException("Turso rejected a SQL statement")
internal class HranaProtocolError : RuntimeException("Unexpected response from Turso")

internal interface HranaSession {
    suspend fun execute(statements: List<SyncStatement>, ignoreDuplicateColumns: Boolean = false): List<HranaResult>
}
internal interface HranaTransport {
    suspend fun <T> transaction(write: Boolean, run: suspend HranaSession.() -> T): T
}

internal class TursoHranaClient(
    private val client: HttpClient,
    url: String,
    private val token: String,
) : HranaTransport {
    private val endpoint = tursoEndpoint(url)
    private val host = Url(endpoint).host

    override suspend fun <T> transaction(write: Boolean, run: suspend HranaSession.() -> T): T {
        val stream = Stream()
        try {
            stream.execute(listOf(SyncStatement(if (write) "BEGIN IMMEDIATE" else "BEGIN")))
            val result = stream.run()
            stream.submit(listOf(SyncStatement("COMMIT")), close = true)
            return result
        } catch (failure: Throwable) {
            withContext(NonCancellable) {
                if (stream.baton != null) runCatching {
                    stream.submit(listOf(SyncStatement("ROLLBACK")), close = true)
                }
            }
            throw failure
        }
    }

    private inner class Stream : HranaSession {
        var baton: String? = null
            private set
        private var target = endpoint

        override suspend fun execute(statements: List<SyncStatement>, ignoreDuplicateColumns: Boolean): List<HranaResult> =
            statements.chunked(100).flatMap { submit(it, ignoreDuplicateColumns = ignoreDuplicateColumns) }

        suspend fun submit(
            statements: List<SyncStatement>, close: Boolean = false, ignoreDuplicateColumns: Boolean = false,
        ): List<HranaResult> {
            val payload = buildJsonObject {
                put("baton", baton?.let(::JsonPrimitive) ?: JsonNull)
                putJsonArray("requests") {
                    statements.forEach { statement ->
                        addJsonObject {
                            put("type", "execute")
                            putJsonObject("stmt") {
                                put("sql", statement.sql)
                                put("want_rows", statement.wantRows)
                                put("args", JsonArray(statement.args.map(SqlValue::hrana)))
                            }
                        }
                    }
                    if (close) addJsonObject { put("type", "close") }
                }
            }
            val response = client.post(target) {
                bearerAuth(token)
                contentType(ContentType.Application.Json)
                setBody(payload.toString())
            }
            if (response.status.value !in 200..299) throw HranaHttpError(response.status.value)
            val envelope = Json.parseToJsonElement(response.bodyAsText()).jsonObject
            baton = envelope["baton"]?.jsonPrimitive?.contentOrNull
            if (!close && baton == null) throw HranaProtocolError()
            envelope["base_url"]?.jsonPrimitive?.contentOrNull?.let { redirected ->
                val next = Url(tursoEndpoint(redirected))
                // A regional Turso stream can supply a sticky URL. Never forward credentials to a foreign domain.
                if (next.host != host && !(host.endsWith(".turso.io") && next.host.endsWith(".turso.io"))) {
                    throw HranaProtocolError()
                }
                target = next.toString()
            }
            val results = envelope["results"]?.jsonArray ?: throw HranaProtocolError()
            if (results.size != statements.size + if (close) 1 else 0) throw HranaProtocolError()
            return results.mapIndexedNotNull { index, result ->
                val entry = result.jsonObject
                if (entry["type"]?.jsonPrimitive?.content != "ok") {
                    val error = entry["error"]?.jsonObject ?: throw HranaProtocolError()
                    val message = error["message"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (ignoreDuplicateColumns && message.contains("duplicate column name", ignoreCase = true)) {
                        return@mapIndexedNotNull HranaResult(emptyList())
                    }
                    throw HranaSqlError(error["code"]?.jsonPrimitive?.contentOrNull.orEmpty(), message)
                }
                val inner = entry["response"]?.jsonObject ?: throw HranaProtocolError()
                if (index >= statements.size) {
                    if (inner["type"]?.jsonPrimitive?.content != "close") throw HranaProtocolError()
                    null
                } else {
                    val resultSet = inner["result"]?.jsonObject ?: throw HranaProtocolError()
                    val columns = resultSet["cols"]?.jsonArray?.map { it.jsonObject.getValue("name").jsonPrimitive.content }.orEmpty()
                    val rows = resultSet["rows"]?.jsonArray?.map { row ->
                        require(row.jsonArray.size == columns.size)
                        columns.zip(row.jsonArray.map(::decodeHranaValue)).toMap()
                    }.orEmpty()
                    HranaResult(rows)
                }
            }
        }
    }
}

internal fun SqlValue.hrana(): JsonObject = buildJsonObject {
    when (val value = this@hrana) {
        SqlValue.Null -> put("type", "null")
        is SqlValue.Integer -> { put("type", "integer"); put("value", value.value.toString()) }
        is SqlValue.Real -> { put("type", "float"); put("value", value.value) }
        is SqlValue.Text -> { put("type", "text"); put("value", value.value) }
        is SqlValue.Blob -> { put("type", "blob"); put("base64", Base64.encode(value.value)) }
    }
}

internal fun decodeHranaValue(element: JsonElement): SqlValue {
    val value = element.jsonObject
    return when (value["type"]?.jsonPrimitive?.content) {
        "null" -> SqlValue.Null
        "integer" -> SqlValue.Integer(value.getValue("value").jsonPrimitive.content.toLong())
        "float", "real" -> SqlValue.Real(value.getValue("value").jsonPrimitive.double.also { require(it.isFinite()) })
        "text" -> SqlValue.Text(value.getValue("value").jsonPrimitive.content)
        "blob" -> SqlValue.Blob(Base64.decode(value.getValue("base64").jsonPrimitive.content))
        else -> throw HranaProtocolError()
    }
}

internal fun Map<String, SqlValue>.text(name: String) = (get(name) as? SqlValue.Text)?.value
internal fun Map<String, SqlValue>.long(name: String) = (get(name) as? SqlValue.Integer)?.value
