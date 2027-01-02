package com.tiffles.travelingtavern.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Android's backup is off, and a move to a new phone takes nothing along. */
class BackupRulesTest {

    /** Every place Android can copy an app's files from. */
    private val everything = listOf(
        "root", "file", "database", "sharedpref", "external",
        "device_root", "device_file", "device_database", "device_sharedpref"
    ).map { """domain="$it" path="."""" }

    private fun exclusions(section: String): List<String> {
        val rules = File("src/main/res/xml/data_extraction_rules.xml").readText()
            .substringAfter("<$section>").substringBefore("</$section>")
        return Regex("<exclude (.*?) />").findAll(rules).map { it.groupValues[1] }.toList()
    }

    @Test
    fun `the backup is off and names the rules for a move to a new phone`() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("""android:allowBackup="false""""))
        assertTrue(manifest.contains("""android:dataExtractionRules="@xml/data_extraction_rules""""))
    }

    @Test
    fun `the rules for a new phone leave out every kind of stored data`() {
        assertEquals(everything, exclusions("cloud-backup"))
        assertEquals(everything, exclusions("device-transfer"))
    }
}
