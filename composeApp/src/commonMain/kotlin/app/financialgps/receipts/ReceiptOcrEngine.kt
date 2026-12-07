package app.financialgps.receipts

data class OcrTextLine(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val confidence: Float? = null,
)

interface ReceiptOcrEngine {
    suspend fun recognizeText(imageBytes: ByteArray): Result<List<OcrTextLine>>
}

internal const val RECEIPT_MAX_DIMENSION = 1600
internal const val RECEIPT_MAX_BYTES = 32 * 1024 * 1024

internal fun receiptDimensions(width: Int, height: Int): Pair<Int, Int> {
    require(width > 0 && height > 0)
    val longest = maxOf(width, height)
    if (longest <= RECEIPT_MAX_DIMENSION) return width to height
    return (width.toLong() * RECEIPT_MAX_DIMENSION / longest).toInt().coerceAtLeast(1) to
        (height.toLong() * RECEIPT_MAX_DIMENSION / longest).toInt().coerceAtLeast(1)
}

internal fun normalizedOcrLine(
    text: String, left: Int, top: Int, right: Int, bottom: Int, width: Int, height: Int, confidence: Float? = null,
): OcrTextLine {
    fun scaled(value: Int, dimension: Int) = (value.toFloat() / dimension).coerceIn(0f, 1f)
    return OcrTextLine(text.trim(), scaled(left, width), scaled(top, height),
        scaled(right, width), scaled(bottom, height), confidence?.coerceIn(0f, 1f))
}
