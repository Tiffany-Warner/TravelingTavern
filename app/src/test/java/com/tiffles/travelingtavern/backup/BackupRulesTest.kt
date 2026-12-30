package com.tiffles.travelingtavern.backup

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** What Android's backup and a move to a new phone leave out. */
class BackupRulesTest {

    private val excluded = listOf(
        """domain="sharedpref" path="tt_credentials_keyset_prefs.xml"""",
        """domain="file" path="datastore/settings.preferences_pb"""",
        """domain="file" path="memory-prompt-copies/"""",
        """domain="file" path="unsaved-character/"""",
        """domain="file" path="chat-backgrounds/"""",
        """domain="root" path="app_webview/""""
    )

    private fun exclusions(file: String, section: String): List<String> {
        val rules = File("src/main/res/xml/$file").readText().substringAfter("<$section>").substringBefore("</$section>")
        return Regex("<exclude (.*?) />").findAll(rules).map { it.groupValues[1] }.toList()
    }

    @Test
    fun `the login, private texts, chat backgrounds and the WebView's cookies stay on the phone`() {
        assertEquals(excluded, exclusions("data_extraction_rules.xml", "cloud-backup"))
        assertEquals(excluded, exclusions("data_extraction_rules.xml", "device-transfer"))
        assertEquals(excluded, exclusions("backup_rules.xml", "full-backup-content"))
    }
}
