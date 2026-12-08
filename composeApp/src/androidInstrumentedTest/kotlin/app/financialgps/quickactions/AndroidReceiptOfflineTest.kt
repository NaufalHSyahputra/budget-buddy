package app.financialgps.quickactions

import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AndroidReceiptOfflineTest {
    @Test
    fun bundledRecognitionWorksWithTheRemoteTransportBackendRemoved() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        @Suppress("DEPRECATION")
        val transport = context.packageManager.getServiceInfo(
            ComponentName(context, "com.google.android.datatransport.runtime.backends.TransportBackendDiscovery"),
            PackageManager.GET_META_DATA,
        )
        assertFalse(transport.metaData?.containsKey("backend:com.google.android.datatransport.cct.CctBackendFactory") == true)
        val bitmap = Bitmap.createBitmap(600, 180, Bitmap.Config.ARGB_8888)
        val png = try {
            Canvas(bitmap).apply {
                drawColor(Color.WHITE)
                drawText("TOTAL 50000", 32f, 108f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 68f
                    color = Color.BLACK
                })
            }
            ByteArrayOutputStream().use { output ->
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
                output.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
        try {
            val lines = runBlocking { AndroidReceiptOcrEngine().recognizeText(png).getOrThrow() }
            assertTrue(lines.any { it.text.contains("TOTAL", ignoreCase = true) && it.text.contains("50000") })
        } finally {
            png.fill(0)
        }
    }
}
