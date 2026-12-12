package app.financialgps.automation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import app.financialgps.quickactions.AndroidReceiptOcrEngine
import app.financialgps.receipts.ReceiptParserEngine
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun readAndroidPdf(context: Context, bytes: ByteArray): String = withContext(Dispatchers.IO) {
    val temp = File.createTempFile("statement-", ".pdf", context.cacheDir)
    try {
        temp.writeBytes(bytes)
        val descriptor = ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY)
        temp.delete()
        val renderer = try { PdfRenderer(descriptor) } catch (error: Exception) {
            descriptor.close()
            throw error
        }
        renderer.use { pdf ->
            val engine = AndroidReceiptOcrEngine()
            buildString {
                for (index in 0 until minOf(pdf.pageCount, 20)) {
                    val image = pdf.openPage(index).use { page ->
                        val scale = 1600f / maxOf(page.width, page.height)
                        val bitmap = Bitmap.createBitmap(
                            (page.width * scale).toInt().coerceAtLeast(1),
                            (page.height * scale).toInt().coerceAtLeast(1),
                            Bitmap.Config.ARGB_8888,
                        )
                        try {
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            ByteArrayOutputStream().use {
                                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                                it.toByteArray()
                            }
                        } finally {
                            bitmap.recycle()
                        }
                    }
                    try {
                        val lines = engine.recognizeText(image).getOrThrow()
                        for (row in ReceiptParserEngine.reconstructRows(lines)) appendLine(row.joinToString(" ") { it.text })
                    } finally {
                        image.fill(0)
                    }
                }
            }
        }
    } finally {
        temp.delete()
    }
}
