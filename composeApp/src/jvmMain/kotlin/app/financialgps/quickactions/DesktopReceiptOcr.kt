package app.financialgps.quickactions

import app.financialgps.receipts.OcrTextLine
import app.financialgps.receipts.RECEIPT_MAX_BYTES
import app.financialgps.receipts.RECEIPT_MAX_DIMENSION
import app.financialgps.receipts.ReceiptOcrEngine
import app.financialgps.receipts.normalizedOcrLine
import app.financialgps.receipts.receiptDimensions
import java.awt.Color
import java.awt.Image
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.GZIPInputStream
import javax.imageio.ImageIO
import javax.imageio.stream.MemoryCacheImageInputStream
import javax.imageio.stream.MemoryCacheImageOutputStream
import javax.swing.ImageIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.sourceforge.tess4j.ITessAPI
import net.sourceforge.tess4j.Tesseract
import okio.buffer
import okio.source

internal class DesktopReceiptOcr : ReceiptOcrEngine {
    override suspend fun recognizeText(imageBytes: ByteArray): Result<List<OcrTextLine>> = withContext(Dispatchers.IO) {
        try {
            val bitmap = decodeReceipt(imageBytes)
            try {
                val engine = Tesseract().apply {
                    setDatapath(tessdata.absolutePath)
                    setLanguage("eng+ind")
                    setOcrEngineMode(ITessAPI.TessOcrEngineMode.OEM_LSTM_ONLY)
                    setPageSegMode(ITessAPI.TessPageSegMode.PSM_AUTO)
                    setVariable("user_defined_dpi", "150")
                }
                Result.success(engine.getWords(listOf(bitmap), ITessAPI.TessPageIteratorLevel.RIL_TEXTLINE).map { line ->
                    val bounds = line.boundingBox
                    normalizedOcrLine(line.text, bounds.x, bounds.y, bounds.x + bounds.width,
                        bounds.y + bounds.height, bitmap.width, bitmap.height, line.confidence / 100f)
                })
            } finally {
                bitmap.flush()
            }
        } catch (failure: Exception) {
            Result.failure(failure)
        } catch (failure: LinkageError) {
            Result.failure(failure)
        }
    }

    private companion object {
        val tessdata: File by lazy {
            Files.createTempDirectory("budgetbuddy-tessdata-").toFile().also { folder ->
                folder.deleteOnExit()
                for (language in listOf("eng", "ind")) {
                    val file = folder.resolve("$language.traineddata").also(File::deleteOnExit)
                    GZIPInputStream(checkNotNull(DesktopReceiptOcr::class.java.getResourceAsStream("/ocr/$language.traineddata.gz"))).use { input ->
                        file.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            }
        }
    }
}

internal fun fileReceipt(file: File): ByteArray = file.source().buffer().use { input ->
    require(!input.request(RECEIPT_MAX_BYTES.toLong() + 1)) { "Receipt image is too large" }
    input.readByteArray()
}

internal fun prepareDesktopImage(bytes: ByteArray): ByteArray {
    val image = decodeReceipt(bytes)
    try {
        return encodeReceipt(image)
    } finally {
        image.flush()
    }
}

internal fun clipboardReceipt(source: Image): ByteArray {
    val image = ImageIcon(source)
    val bitmap = scaleReceipt(image.image, image.iconWidth, image.iconHeight)
    try {
        return encodeReceipt(bitmap)
    } finally {
        bitmap.flush()
    }
}

private fun decodeReceipt(bytes: ByteArray): BufferedImage {
    require(bytes.size in 1..RECEIPT_MAX_BYTES)
    return MemoryCacheImageInputStream(bytes.inputStream()).use { input ->
        val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull() ?: error("Unrecognized receipt image")
        try {
            reader.setInput(input, true, true)
            val width = reader.getWidth(0)
            val height = reader.getHeight(0)
            require(width > 0 && height > 0)
            val sample = (maxOf(width, height) / RECEIPT_MAX_DIMENSION).coerceAtLeast(1)
            val source = reader.read(0, reader.defaultReadParam.apply { setSourceSubsampling(sample, sample, 0, 0) })
            try {
                val (targetWidth, targetHeight) = receiptDimensions(width, height)
                scaleReceipt(source, targetWidth, targetHeight)
            } finally {
                source.flush()
            }
        } finally {
            reader.dispose()
        }
    }
}

private fun scaleReceipt(image: Image, width: Int, height: Int): BufferedImage {
    val (w, h) = receiptDimensions(width, height)
    return BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).apply {
        val graphics = createGraphics()
        try {
            graphics.color = Color.WHITE
            graphics.fillRect(0, 0, w, h)
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            graphics.drawImage(image, 0, 0, w, h, null)
        } finally {
            graphics.dispose()
        }
    }
}

private fun encodeReceipt(image: BufferedImage): ByteArray = ByteArrayOutputStream().use { output ->
    MemoryCacheImageOutputStream(output).use { writer ->
        check(ImageIO.write(image, "png", writer))
    }
    output.toByteArray()
}
