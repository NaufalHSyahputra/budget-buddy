package app.financialgps.automation

import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import kotlin.test.*

class NativeModelsTest {
    private val valid = "synthetic model pack".encodeToByteArray()
    private val wrong = ByteArray(valid.size) { 1 }
    private val sha = MessageDigest.getInstance("SHA-256").digest(valid).joinToString("") { "%02x".format(it) }

    @Test
    fun constructingAdaptersDoesNotProbeTheNativeLibraries() = withFolder { root ->
        val runtime = FakeRuntime()
        val models = models(root, runtime)
        assertFalse(models.slm.isSupported)
        assertEquals(0, runtime.supportProbes)
        assertEquals(setOf(ModelPack.QWEN), models.controls.supported)
        assertEquals(1, runtime.supportProbes)
    }

    @Test
    fun nativeGreedyDecodingEnforcesGrammarThroughEndOfGeneration() {
        val model = System.getenv("BUDGETBUDDY_NATIVE_TEST_MODEL")
        assumeTrue("Set BUDGETBUDDY_NATIVE_TEST_MODEL to run the JNI grammar test", model != null)
        assertTrue(BudgetBuddyLlama.loaded, "The JNI classifier must be available for this test")
        val handle = BudgetBuddyLlama.load(checkNotNull(model).encodeToByteArray(), 10_000)
        assertNotEquals(0L, handle)
        try {
            val prompt = "Reply with the word forbidden.".encodeToByteArray()
            for (expected in listOf("approved", "Rp 25.000 ✓", "")) {
                val grammar = "root ::= \"$expected\"".encodeToByteArray()
                val result = BudgetBuddyLlama.complete(handle, prompt, grammar, 9_000)
                assertEquals(expected, assertNotNull(result).decodeToString())
            }
        } finally {
            BudgetBuddyLlama.free(handle)
        }
    }

    @Test
    fun aSameSizeCorruptPackIsRejectedBeforeFirstLoad() = withFolder { root ->
        val file = root.resolve("test-model.bin")
        file.writeBytes(wrong)
        val runtime = FakeRuntime()
        val corrupt = models(root, runtime)
        assertEquals(ModelPackStatus.INVALID, corrupt.awaitStatus())
        assertFalse(corrupt.slm.isSupported)
        assertNull(corrupt.slm.complete("probe", "grammar", 1_000))
        assertEquals(0, runtime.loads)

        file.writeBytes(valid)
        val initiallyValid = models(root, runtime)
        assertEquals(ModelPackStatus.INSTALLED, initiallyValid.awaitStatus())
        file.writeBytes(wrong)
        assertNull(initiallyValid.slm.complete("probe", "grammar", 1_000))
        assertEquals(ModelPackStatus.INVALID, initiallyValid.awaitStatus())
        assertEquals(0, runtime.loads)
    }

    @Test
    fun verifiesDownloadsBeforeReplacingFilesAndCleansUpPartialPacks() = withFolder { root ->
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/valid") { exchange ->
            exchange.sendResponseHeaders(200, valid.size.toLong())
            exchange.responseBody.use { it.write(valid) }
        }
        server.createContext("/corrupt") { exchange ->
            exchange.sendResponseHeaders(200, wrong.size.toLong())
            exchange.responseBody.use { it.write(wrong) }
        }
        server.createContext("/short") { exchange ->
            val partial = valid.copyOf(valid.size / 2)
            exchange.sendResponseHeaders(200, partial.size.toLong())
            exchange.responseBody.use { it.write(partial) }
        }
        server.start()
        try {
            val endpoint = "http://127.0.0.1:${server.address.port}"
            for (route in listOf("corrupt", "short")) {
                val rejected = models(root, FakeRuntime(), "$endpoint/$route")
                assertFails { rejected.controls.download(ModelPack.QWEN) {} }
                assertTrue(root.listFiles().orEmpty().isEmpty())
            }
            val installed = models(root, FakeRuntime(), "$endpoint/valid")
            installed.controls.download(ModelPack.QWEN) {}
            assertEquals(ModelPackStatus.INSTALLED, installed.awaitStatus())
            assertContentEquals(valid, root.resolve("test-model.bin").readBytes())
            installed.controls.delete(ModelPack.QWEN)
            assertEquals(ModelPackStatus.MISSING, installed.awaitStatus())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun timesOutCallerWithoutFreeingHandleAndRejectsAnOverlappingCall() = withFolder { root ->
        root.resolve("test-model.bin").writeBytes(valid)
        val runtime = FakeRuntime()
        val models = models(root, runtime)
        assertEquals(ModelPackStatus.INSTALLED, models.awaitStatus())
        assertEquals("response", models.slm.complete("probe", "grammar", 1_000))
        assertEquals(1, runtime.loads)

        val entered = CountDownLatch(1)
        val finish = CountDownLatch(1)
        runtime.inference = {
            entered.countDown()
            check(finish.await(5, TimeUnit.SECONDS))
            "late"
        }
        val request = async { models.slm.complete("probe", "grammar", 500) }
        try {
            assertTrue(withContext(Dispatchers.IO) { entered.await(2, TimeUnit.SECONDS) })
            assertNull(models.slm.complete("overlapping", "grammar", 1_000))
            assertNull(withTimeout(2_000) { request.await() })
            assertEquals(0, runtime.frees)
            val deletion = async { models.controls.delete(ModelPack.QWEN) }
            assertFalse(deletion.isCompleted)
            finish.countDown()
            withTimeout(2_000) { deletion.await() }
            assertEquals(1, runtime.frees)
        } finally {
            finish.countDown()
        }
    }

    @Test
    fun cancelledCallerLeavesNativeWorkOwnedUntilItReturns() = withFolder { root ->
        root.resolve("test-model.bin").writeBytes(valid)
        val runtime = FakeRuntime()
        val entered = CountDownLatch(1)
        val finish = CountDownLatch(1)
        runtime.inference = {
            entered.countDown()
            check(finish.await(5, TimeUnit.SECONDS))
            null
        }
        val models = models(root, runtime)
        assertEquals(ModelPackStatus.INSTALLED, models.awaitStatus())
        val request = async { models.slm.complete("probe", "grammar", 5_000) }
        try {
            assertTrue(withContext(Dispatchers.IO) { entered.await(2, TimeUnit.SECONDS) })
            withTimeout(2_000) { request.cancelAndJoin() }
            assertNull(models.slm.complete("overlapping", "grammar", 1_000))
            assertEquals(0, runtime.frees)
        } finally {
            finish.countDown()
            models.controls.delete(ModelPack.QWEN)
        }
        assertEquals(1, runtime.frees)
    }

    @Test
    fun failedInitializationFallsBackAndMemoryGateSkipsNativeLoad() = withFolder { root ->
        root.resolve("test-model.bin").writeBytes(valid)
        val runtime = FakeRuntime().apply { handle = 0L }
        var memoryAvailable = false
        val models = models(root, runtime, usableMemory = { memoryAvailable })
        assertEquals(ModelPackStatus.INSTALLED, models.awaitStatus())
        assertNull(models.slm.complete("probe", "grammar", 1_000))
        assertEquals(0, runtime.loads)
        memoryAvailable = true
        assertNull(models.slm.complete("probe", "grammar", 1_000))
        assertEquals(1, runtime.loads)
        assertEquals(0, runtime.frees)
    }

    private fun models(
        root: File, runtime: FakeRuntime, url: String = "", usableMemory: (Long) -> Boolean = { true },
    ) = NativeModels(root, { true }, usableMemory,
        mapOf(ModelPack.QWEN to NativeModelPack(url, "test-model.bin", valid.size.toLong(), sha)), runtime)

    private suspend fun NativeModels.awaitStatus() = withTimeout(2_000) {
        controls.status.first { it[ModelPack.QWEN] != ModelPackStatus.CHECKING }.getValue(ModelPack.QWEN)
    }

    private fun withFolder(test: suspend kotlinx.coroutines.CoroutineScope.(File) -> Unit) {
        val root = Files.createTempDirectory("bb-model").toFile()
        try {
            runBlocking { test(root) }
        } finally {
            root.deleteRecursively()
        }
    }

    private class FakeRuntime : NativeModelRuntime {
        var supportProbes = 0
            private set
        override val supported: Set<ModelPack>
            get() {
                supportProbes++
                return setOf(ModelPack.QWEN)
            }
        var loads = 0
            private set
        var frees = 0
            private set
        var handle = 1L
        var inference: () -> String? = { "response" }
        override fun loadClassifier(file: File, timeoutMillis: Long): Long {
            loads++
            return handle
        }
        override fun complete(handle: Long, prompt: String, grammar: String, timeoutMillis: Long) = inference()
        override fun freeClassifier(handle: Long) { frees++ }
        override fun transcribe(file: File, pcm: FloatArray, count: Int, vocabulary: String) = error("No Whisper runtime")
    }
}
