package app.financialgps.sync

import kotlinx.serialization.json.*

internal data class SyncConfig(
    val remoteUrl: String,
    val authToken: String,
    val deviceId: String,
    val lastPushedHlc: String = "",
    val lastPulledHlc: String = "",
    val lastRemoteSequence: Long = 0,
    val lastSyncEpoch: Long? = null,
    val e2eeSaltBase64: String? = null,
    val keyVerifier: String? = null,
    val derivedKeyBase64: String? = null,
    val databaseId: String = "",
) {
    val e2eeEnabled get() = e2eeSaltBase64 != null

    override fun toString() = "SyncConfig(configured=true, e2ee=$e2eeEnabled)"
}

internal interface SyncSecretStorage {
    suspend fun load(): String?
    suspend fun save(value: String?)
}

internal class SyncConfigStore(private val storage: SyncSecretStorage) {
    suspend fun load(): SyncConfig? = storage.load()?.let { saved ->
        val json = Json.parseToJsonElement(saved).jsonObject
        fun key(name: String) = json[name]?.jsonPrimitive?.contentOrNull
        SyncConfig(
            requireNotNull(key("url")), requireNotNull(key("token")), requireNotNull(key("device")),
            key("lastPushedHlc").orEmpty(), key("lastPulledHlc").orEmpty(), key("lastRemoteSequence")?.toLongOrNull() ?: 0L,
            key("lastSyncEpoch")?.toLongOrNull(), key("e2eeSaltBase64"), key("keyVerifier"), key("derivedKeyBase64"),
            key("databaseId").orEmpty(),
        )
    }

    suspend fun save(config: SyncConfig?) {
        storage.save(config?.let {
            buildJsonObject {
                put("url", it.remoteUrl); put("token", it.authToken); put("device", it.deviceId)
                put("databaseId", it.databaseId)
                put("lastPushedHlc", it.lastPushedHlc); put("lastPulledHlc", it.lastPulledHlc)
                put("lastRemoteSequence", it.lastRemoteSequence); put("lastSyncEpoch", it.lastSyncEpoch)
                put("e2eeEnabled", it.e2eeEnabled); put("e2eeSaltBase64", it.e2eeSaltBase64)
                put("keyVerifier", it.keyVerifier); put("derivedKeyBase64", it.derivedKeyBase64)
            }.toString()
        })
    }
}
