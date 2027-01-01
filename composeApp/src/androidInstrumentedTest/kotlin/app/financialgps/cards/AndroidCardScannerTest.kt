package app.financialgps.cards

import android.Manifest
import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import app.financialgps.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AndroidCardScannerTest {
    @Test
    fun installedAppDeclaresNfcPermissionAndKeepsHardwareOptional() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val info = context.packageManager.getPackageInfo(context.packageName,
            PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong() or PackageManager.GET_CONFIGURATIONS.toLong()))
        assertTrue(info.requestedPermissions.orEmpty().contains(Manifest.permission.NFC))
        assertTrue(info.reqFeatures.orEmpty().any {
            it.name == PackageManager.FEATURE_NFC && it.flags and android.content.pm.FeatureInfo.FLAG_REQUIRED == 0
        })
    }

    @Test
    fun aNonResumedActivityCannotEnterReaderMode() = runBlocking {
        val outcome = withContext(Dispatchers.Main.immediate) {
            AndroidCardScanner(MainActivity()).scan()
        }
        assertEquals(CardScanOutcome.Paused, outcome)
    }
}
