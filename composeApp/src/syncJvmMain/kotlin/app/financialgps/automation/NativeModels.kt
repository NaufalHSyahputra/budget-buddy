package app.financialgps.automation

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.ContinuationInterceptor
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.FileSystem
import okio.Path.Companion.toOkioPath

internal data class NativeModelPack(val url: String, val name: String, val bytes: Long, val sha256: String)

private val modelPacks = mapOf(
    ModelPack.QWEN to NativeModelPack(
        "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/91cad51170dc346986eccefdc2dd33a9da36ead9/qwen2.5-1.5b-instruct-q4_k_m.gguf",
        "qwen2.5-1.5b-q4_k_m.gguf", 1_117_320_736, "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e",
    ),
    ModelPack.WHISPER to NativeModelPack(
        "https://huggingface.co/ggerganov/whisper.cpp/resolve/5359861c739e955e79d9a303bcbc70fb988958b1/ggml-base-q5_1.bin",
        "whisper-base-q5_1.bin", 59_707_625, "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898",
    ),
)

internal class NativeModels(
    private val directory: File,
    private val canDownload: () -> Boolean,
    private val usableMemory: (Long) -> Boolean,
    private val manifests: Map<ModelPack, NativeModelPack> = modelPacks,
    private val runtime: NativeModelRuntime = JniNativeModelRuntime,
    private val enabled: (ModelPack) -> Boolean = { true },
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val modelLock = Mutex()
    private val downloadLock = Mutex()
    private val supported by lazy { runtime.supported.intersect(manifests.keys) }
    private val statuses = MutableStateFlow<Map<ModelPack, ModelPackStatus>>(emptyMap())
    private var loadedQwen = 0L
    private var loadedQwenModifiedAt = 0L
    private var idle: Job? = null

    private fun file(pack: ModelPack) = File(directory, manifests.getValue(pack).name)
    private fun installed(pack: ModelPack) = statuses.value[pack] == ModelPackStatus.INSTALLED
    private fun hasPack(pack: ModelPack): Boolean {
        val model = manifests[pack] ?: return false
        val target = file(pack)
        return target.isFile && target.length() == model.bytes && statuses.value[pack] != ModelPackStatus.INVALID
    }
    private fun status(pack: ModelPack, value: ModelPackStatus) {
        statuses.update { it + (pack to value) }
    }

    private suspend fun verifyInstalled(pack: ModelPack): Boolean {
        val target = file(pack)
        if (!target.exists()) {
            status(pack, ModelPackStatus.MISSING)
            return false
        }
        val model = manifests.getValue(pack)
        val modified = target.lastModified()
        val verified = target.isFile && target.length() == model.bytes && try {
            val digest = MessageDigest.getInstance("SHA-256")
            target.inputStream().use { input ->
                val buffer = ByteArray(128 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            target.length() == model.bytes && target.lastModified() == modified && digest.hex() == model.sha256
        } catch (_: IOException) {
            false
        }
        status(pack, if (verified) ModelPackStatus.INSTALLED else ModelPackStatus.INVALID)
        return verified
    }

    val controls: ModelPackControls by lazy {
        statuses.update { current ->
            supported.associateWith { current[it] ?: ModelPackStatus.CHECKING }
        }
        scope.launch {
            downloadLock.withLock {
                for (pack in supported) {
                    if (statuses.value[pack] == ModelPackStatus.CHECKING) verifyInstalled(pack)
                }
            }
        }
        ModelPackControls(supported, statuses.asStateFlow(), ::download, ::delete)
    }

    val slm = object : LocalSlmEngine {
        override val isSupported get() = enabled(ModelPack.QWEN) && hasPack(ModelPack.QWEN) && usableMemory(1_200_000_000L)

        @OptIn(DelicateCoroutinesApi::class)
        override suspend fun complete(prompt: String, grammar: String, timeoutMillis: Long): String? {
            if (timeoutMillis <= 0 || !isSupported || !modelLock.tryLock()) return null
            val budget = timeoutMillis.coerceAtMost(10_000)
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(budget)
            // The worker owns the native handle and lock until JNI returns, even if its caller times out.
            val worker = scope.async(start = CoroutineStart.ATOMIC) {
                idle?.cancel()
                try {
                    ensureActive()
                    if (!isSupported) return@async null
                    val target = file(ModelPack.QWEN)
                    if (loadedQwen != 0L && (!target.isFile || target.lastModified() != loadedQwenModifiedAt ||
                            target.length() != manifests.getValue(ModelPack.QWEN).bytes)) unloadQwen()
                    if (loadedQwen == 0L) {
                        if (!verifyInstalled(ModelPack.QWEN)) return@async null
                        ensureActive()
                        if (!enabled(ModelPack.QWEN) || !runtime.supports(ModelPack.QWEN)) return@async null
                        val loadBudget = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())
                        if (loadBudget <= 0) return@async null
                        loadedQwen = runtime.loadClassifier(target, loadBudget)
                        loadedQwenModifiedAt = target.lastModified()
                    }
                    val left = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())
                    if (loadedQwen == 0L || left <= 0L || !enabled(ModelPack.QWEN)) return@async null
                    ensureActive()
                    runtime.complete(loadedQwen, prompt, grammar, left)?.take(4_096)
                } finally {
                    if (!enabled(ModelPack.QWEN)) unloadQwen()
                    if (loadedQwen != 0L) idle = scope.launch {
                        delay(60_000)
                        modelLock.withLock { unloadQwen() }
                    }
                    modelLock.unlock()
                }
            }
            return try {
                withTimeoutOrNull(budget) { worker.await() }
            } finally {
                worker.cancel()
            }
        }
    }

    val whisper: WhisperTranscriber = object : WhisperTranscriber {
        override val available get() = enabled(ModelPack.WHISPER) && hasPack(ModelPack.WHISPER) && usableMemory(600_000_000L)
        override suspend fun text(pcm: FloatArray, count: Int, vocabulary: String) = withContext(Dispatchers.IO) {
            check(modelLock.tryLock()) { "The offline model is busy" }
            try {
                check(available && verifyInstalled(ModelPack.WHISPER)) { "Offline speech model is unavailable" }
                ensureActive()
                check(enabled(ModelPack.WHISPER) && runtime.supports(ModelPack.WHISPER)) { "Offline speech model is unavailable" }
                runtime.transcribe(file(ModelPack.WHISPER), pcm, count, vocabulary)
            } finally {
                modelLock.unlock()
            }
        }
    }

    private suspend fun download(pack: ModelPack, progress: (Float?) -> Unit) {
        val callbackDispatcher = currentCoroutineContext()[ContinuationInterceptor] ?: Dispatchers.Default
        withContext(Dispatchers.IO) { downloadPack(pack) { withContext(callbackDispatcher) { progress(it) } } }
    }

    private suspend fun downloadPack(pack: ModelPack, progress: suspend (Float?) -> Unit) {
        downloadLock.withLock {
            require(enabled(pack)) { "Enable ${pack.label} in Manage features first" }
            require(pack in controls.supported) { "This build has no offline runtime for ${pack.label}" }
            require(canDownload()) { "Connect to Wi-Fi to download this model" }
            if ((installed(pack) || statuses.value[pack] == ModelPackStatus.CHECKING) && verifyInstalled(pack)) return@withLock
            check(directory.isDirectory || directory.mkdirs()) { "Couldn’t open model storage" }
            val model = manifests.getValue(pack)
            check(directory.usableSpace >= model.bytes) { "Not enough storage for this model" }
            val target = file(pack)
            val digest = MessageDigest.getInstance("SHA-256")
            val connection = (URL(model.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 15_000
            }
            var temporary: File? = null
            try {
                val staged = File.createTempFile("download-", ".part", directory).also { temporary = it }
                val buffer = ByteArray(128 * 1024)
                var total = 0L
                var reported = -1
                connection.inputStream.use { input ->
                    staged.outputStream().use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            check(enabled(pack)) { "Model download was disabled" }
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            check(total <= model.bytes) { "Model download is larger than expected" }
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                            val percent = (100 * total / model.bytes).toInt()
                            if (percent != reported) {
                                reported = percent
                                progress(percent / 100f)
                            }
                        }
                    }
                }
                require(total == model.bytes && digest.hex() == model.sha256) {
                    "The model failed SHA-256 verification"
                }
                modelLock.withLock {
                    check(enabled(pack)) { "Model download was disabled" }
                    if (pack == ModelPack.QWEN) unloadQwen()
                    FileSystem.SYSTEM.atomicMove(staged.toOkioPath(), target.toOkioPath())
                    status(pack, ModelPackStatus.INSTALLED)
                }
            } finally {
                connection.disconnect()
                temporary?.delete()
            }
        }
    }

    private suspend fun delete(pack: ModelPack) = withContext(Dispatchers.IO) {
        downloadLock.withLock {
            modelLock.withLock {
                if (pack == ModelPack.QWEN) unloadQwen()
                val stored = file(pack)
                check(!stored.exists() || stored.delete()) { "Couldn’t delete the model" }
                status(pack, ModelPackStatus.MISSING)
            }
        }
    }

    private fun unloadQwen() {
        if (loadedQwen != 0L) {
            runtime.freeClassifier(loadedQwen)
            loadedQwen = 0L
        }
    }
}

private fun MessageDigest.hex() = digest().joinToString("") { "%02x".format(it) }

internal interface NativeModelRuntime {
    val supported: Set<ModelPack>
    fun supports(pack: ModelPack): Boolean = pack in supported
    fun loadClassifier(file: File, timeoutMillis: Long): Long
    fun complete(handle: Long, prompt: String, grammar: String, timeoutMillis: Long): String?
    fun freeClassifier(handle: Long)
    fun transcribe(file: File, pcm: FloatArray, count: Int, vocabulary: String): String?
}

private object JniNativeModelRuntime : NativeModelRuntime {
    override val supported by lazy { ModelPack.entries.filter(::supports).toSet() }
    override fun supports(pack: ModelPack) = when (pack) {
        ModelPack.QWEN -> BudgetBuddyLlama.loaded
        ModelPack.WHISPER -> BudgetBuddyWhisper.loaded
    }
    override fun loadClassifier(file: File, timeoutMillis: Long) =
        BudgetBuddyLlama.load(file.absolutePath.toByteArray(), timeoutMillis)
    override fun complete(handle: Long, prompt: String, grammar: String, timeoutMillis: Long) =
        BudgetBuddyLlama.complete(handle, prompt.toByteArray(), grammar.toByteArray(), timeoutMillis)?.decodeToString()
    override fun freeClassifier(handle: Long) = BudgetBuddyLlama.free(handle)
    override fun transcribe(file: File, pcm: FloatArray, count: Int, vocabulary: String) =
        BudgetBuddyWhisper.transcribe(file.absolutePath.toByteArray(), pcm, count, vocabulary.toByteArray())?.decodeToString()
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
