package app.financialgps.receipts

import androidx.compose.ui.graphics.ImageBitmap

internal interface ReceiptPlatform {
    val engine: ReceiptOcrEngine
    val supported: Boolean get() = true
    val hasCamera: Boolean get() = false
    fun captureReceipt() = Unit
    fun pickReceipt()
    suspend fun prepareImage(bytes: ByteArray): ByteArray

    companion object {
        val None = object : ReceiptPlatform {
            override val supported = false
            override val engine = object : ReceiptOcrEngine {
                override suspend fun recognizeText(imageBytes: ByteArray): Result<List<OcrTextLine>> =
                    Result.success(emptyList())
            }
            override fun pickReceipt() = Unit
            override suspend fun prepareImage(bytes: ByteArray) = bytes.copyOf()
        }
    }
}

internal class ReceiptReview(val image: ImageBitmap?, val parsed: ParsedReceipt)
