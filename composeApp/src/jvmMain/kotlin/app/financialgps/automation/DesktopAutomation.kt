package app.financialgps.automation

import app.financialgps.data.FinanceStore
import app.financialgps.domain.FeatureFlag
import app.financialgps.quickactions.DesktopLaunchers
import java.io.File
import java.io.IOException
import java.lang.management.ManagementFactory
import java.util.concurrent.atomic.AtomicBoolean
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.TargetDataLine
import org.apache.pdfbox.Loader
import org.apache.pdfbox.text.PDFTextStripper

internal fun desktopAutomation(store: FinanceStore, launchers: DesktopLaunchers): AutomationPlatform {
    val models = NativeModels(File(store.path.parent.toString(), "automation-models"), canDownload = { true },
        usableMemory = { minimum -> desktopAvailableMemory() >= minimum },
        enabled = { store.featureFlags.isEnabled(if (it == ModelPack.QWEN) FeatureFlag.QWEN else FeatureFlag.WHISPER) })
    return AutomationPlatform(
        whisper = offlineSpeech(models.whisper, ::openDesktopPcm),
        localSlm = models.slm,
        importStatement = launchers::pickStatement,
        extractPdf = { bytes ->
            Loader.loadPDF(bytes).use { pdf ->
                PDFTextStripper().apply { sortByPosition = true; endPage = minOf(20, pdf.numberOfPages) }
                    .getText(pdf).take(200_000)
            }
        },
        modelControls = { models.controls },
    )
}

internal fun desktopAvailableMemory(): Long {
    val available = try {
        File("/proc/meminfo").useLines { lines ->
            lines.firstOrNull { it.startsWith("MemAvailable:") }?.substringAfter(':')?.trim()
                ?.substringBefore(' ')?.toLongOrNull()?.times(1024)
        }
    } catch (_: IOException) {
        null
    }
    if (available != null) return available
    val bean = ManagementFactory.getOperatingSystemMXBean() as? com.sun.management.OperatingSystemMXBean
    return bean?.freeMemorySize ?: Runtime.getRuntime().freeMemory()
}

private fun openDesktopPcm(): MicrophonePcm {
    val format = AudioFormat(16_000f, 16, 1, true, false)
    val line: TargetDataLine = AudioSystem.getTargetDataLine(format)
    try {
        line.open(format, 4_096)
        line.start()
    } catch (error: Exception) {
        line.close()
        throw error
    }
    return object : MicrophonePcm {
        private val closed = AtomicBoolean()
        private val buffer = ByteArray(1_280)
        override fun read(samples: ShortArray): Int {
            val read = line.read(buffer, 0, buffer.size)
            for (index in 0 until read / 2) {
                val low = buffer[index * 2].toInt() and 0xFF
                val high = buffer[index * 2 + 1].toInt() shl 8
                samples[index] = (high or low).toShort()
            }
            buffer.fill(0)
            return read / 2
        }

        override fun close() {
            if (closed.compareAndSet(false, true)) {
                line.stop()
                line.close()
                buffer.fill(0)
            }
        }
    }
}
