package app.financialgps.quickactions

import android.content.pm.ApplicationInfo
import android.content.res.XmlResourceParser
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.test.platform.app.InstrumentationRegistry
import app.financialgps.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.xmlpull.v1.XmlPullParser

class WidgetBackupRulesTest {
    @Test
    fun cloudBackupAndDeviceTransferExcludeBothWidgetCachesAndTheLedger() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertFalse(context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP != 0)
        val glanceFile = PreferencesGlanceStateDefinition.getLocation(context, "appWidget-42")
        val glanceDirectory = glanceFile.parentFile!!.relativeTo(context.filesDir).invariantSeparatorsPath
        val excluded = setOf(
            "database" to ".", "sharedpref" to "home-ui.xml", "sharedpref" to "quick-launcher.xml", "file" to glanceDirectory,
        )
        context.resources.getXml(R.xml.data_extraction_rules).use { rules ->
            val policies = readExclusions(rules)
            assertEquals(mapOf("cloud-backup" to excluded, "device-transfer" to excluded), policies)
        }
    }

    private fun readExclusions(rules: XmlResourceParser): Map<String, Set<Pair<String, String>>> {
        val policies = mutableMapOf<String, MutableSet<Pair<String, String>>>()
        var policy: MutableSet<Pair<String, String>>? = null
        while (rules.next() != XmlPullParser.END_DOCUMENT) {
            if (rules.eventType != XmlPullParser.START_TAG) continue
            when (rules.depth) {
                2 -> policy = policies.getOrPut(rules.name) { mutableSetOf() }
                3 -> {
                    assertEquals("exclude", rules.name)
                    policy!!.add(rules.getAttributeValue(null, "domain") to rules.getAttributeValue(null, "path").trimEnd('/'))
                }
            }
        }
        return policies
    }
}
