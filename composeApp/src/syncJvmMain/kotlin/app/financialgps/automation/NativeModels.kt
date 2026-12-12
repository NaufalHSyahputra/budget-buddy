package app.financialgps.automation

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class NativeModels(
    private val directory: File,
    private val canDownload: () -> Boolean,
    private val usableMemory: (Long) -> Boolean,
) {
    private data class Pack(val url: String, val name: String, val bytes: Long, val sha256: String)
    private val manifests = mapOf(
        ModelPack.QWEN to Pack(
            "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/91cad51170dc346986eccefdc2dd33a9da36ead9/qwen2.5-1.5b-instruct-q4_k_m.gguf",
            "qwen2.5-1.5b-q4_k_m.gguf", 1_117_320_736, "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e",
        ),
        ModelPack.WHISPER to Pack(
            "https://huggingface.co/ggerganov/whisper.cpp/resolve/5359861c739e955e79d9a303bcbc70fb988958b1/ggml-base-q5_1.bin",
            "whisper-base-q5_1.bin", 59_707_625, "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898",
        ),
    )
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val modelLock = Mutex()
    private val downloadLock = Mutex()
    private var loadedQwen = 0L
    private var idle: Job? = null

    private fun file(pack: ModelPack) = File(directory, manifests.getValue(pack).name)
    private fun installed(pack: ModelPack) = file(pack).let {
        it.isFile && it.length() == manifests.getValue(pack).bytes
    }

    val controls: ModelPackControls = ModelPackControls(
        supported = buildSet {
            if (BudgetBuddyLlama.loaded) add(ModelPack.QWEN)
            if (BudgetBuddyWhisper.loaded) add(ModelPack.WHISPER)
        },
        status = { ModelPack.entries.associateWith(::installed) },
        download = ::download,
        delete = ::delete,
    )

    val slm = object : LocalSlmEngine {
        override val isSupported get() = BudgetBuddyLlama.loaded && installed(ModelPack.QWEN) && usableMemory(1_200_000_000L)

        override suspend fun complete(prompt: String, grammar: String, timeoutMillis: Long): String? = withContext(Dispatchers.IO) {
            val budget = timeoutMillis.coerceIn(1, 10_000)
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(budget)
            modelLock.withLock {
                if (!isSupported) return@withLock null
                idle?.cancel()
                try {
                    val loadBudget = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())
                    if (loadBudget <= 0) return@withLock null
                    if (loadedQwen == 0L) {
                        loadedQwen = BudgetBuddyLlama.load(file(ModelPack.QWEN).absolutePath.toByteArray(), loadBudget)
                    }
                    val left = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())
                    if (loadedQwen == 0L || left <= 0L) return@withLock null
                    BudgetBuddyLlama.complete(loadedQwen, prompt.toByteArray(), grammar.toByteArray(), left)
                        ?.decodeToString()?.take(4_096)
                } finally {
                    idle = scope.launch {
                        delay(60_000)
                        modelLock.withLock { unloadQwen() }
                    }
                }
            }
        }
    }

    val whisper: WhisperTranscriber? = if (BudgetBuddyWhisper.loaded) object : WhisperTranscriber {
        override val available get() = installed(ModelPack.WHISPER) && usableMemory(600_000_000L)
        override suspend fun text(pcm: FloatArray, count: Int, vocabulary: String) = withContext(Dispatchers.IO) {
            modelLock.withLock {
                check(available) { "Install the offline speech model first" }
                BudgetBuddyWhisper.transcribe(file(ModelPack.WHISPER).absolutePath.toByteArray(), pcm, count,
                    vocabulary.toByteArray())?.decodeToString()
            }
        }
    } else null

    private suspend fun download(pack: ModelPack, progress: (Float?) -> Unit) = withContext(Dispatchers.IO) {
        downloadLock.withLock {
            require(pack in controls.supported) { "This build has no offline runtime for ${pack.label}" }
            require(canDownload()) { "Connect to Wi-Fi to download this model" }
            if (installed(pack)) return@withLock
            check(directory.isDirectory || directory.mkdirs()) { "Couldn’t open model storage" }
            val model = manifests.getValue(pack)
            val target = file(pack)
            val temporary = File.createTempFile("download-", ".part", directory)
            val digest = MessageDigest.getInstance("SHA-256")
            val connection = (URL(model.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 15_000
            }
            try {
                val buffer = ByteArray(128 * 1024)
                var total = 0L
                var reported = -1
                connection.inputStream.use { input ->
                    temporary.outputStream().use { output ->
                        while (true) {
                            ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            check(total <= model.bytes) { "Model download is larger than expected" }
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                            val percent = (100 * total / model.bytes).toInt()
                            if (percent != reported) {
                                reported = percent
                                withContext(Dispatchers.Main) { progress(percent / 100f) }
                            }
                        }
                    }
                }
                require(total == model.bytes && digest.digest().joinToString("") { "%02x".format(it) } == model.sha256) {
                    "The model failed SHA-256 verification"
                }
                modelLock.withLock {
                    if (pack == ModelPack.QWEN) unloadQwen()
                    check(temporary.renameTo(target)) { "Couldn’t install the downloaded model" }
                }
            } finally {
                connection.disconnect()
                temporary.delete()
            }
        }
    }

    private suspend fun delete(pack: ModelPack) = withContext(Dispatchers.IO) {
        downloadLock.withLock {
            modelLock.withLock {
                if (pack == ModelPack.QWEN) unloadQwen()
                val stored = file(pack)
                check(!stored.exists() || stored.delete()) { "Couldn’t delete the model" }
            }
        }
    }

    private fun unloadQwen() {
        if (loadedQwen != 0L) {
            BudgetBuddyLlama.free(loadedQwen)
            loadedQwen = 0L
        }
    }
}

internal interface WhisperTranscriber {
    val available: Boolean
    suspend fun text(pcm: FloatArray, count: Int, vocabulary: String): String?
}

internal object BudgetBuddyLlama {
    val loaded = loadNativeAutomation("budgetbuddy_llama")
    external fun load(path: ByteArray, timeoutMillis: Long): Long
    external fun complete(handle: Long, prompt: ByteArray, grammar: ByteArray, timeoutMillis: Long): ByteArray?
    external fun free(handle: Long)
}

internal object BudgetBuddyWhisper {
    val loaded = loadNativeAutomation("budgetbuddy_whisper")
    external fun transcribe(path: ByteArray, pcm: FloatArray, count: Int, vocabulary: ByteArray): ByteArray?
}

private fun loadNativeAutomation(name: String): Boolean {
    val directory = System.getProperty("budgetbuddy.automation.native.dir") ?: System.getProperty("compose.application.resources.dir")
    val bundled = directory?.let { File(it, System.mapLibraryName(name)) }?.takeIf(File::isFile)
    return runCatching {
        if (bundled == null) System.loadLibrary(name) else System.load(bundled.absolutePath)
    }.isSuccess
}
