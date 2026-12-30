package com.homepanel.kiosk

import android.content.ContextWrapper
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Les secrets de la tablette face à une sauvegarde ou à une demande de la page, sans code PIN. */
class RestoreTest {
    private class Prefs : SharedPreferences, SharedPreferences.Editor {
        val m = HashMap<String, Any?>()
        override fun getAll(): MutableMap<String, *> = m
        override fun getString(k: String, d: String?) = m[k] as String? ?: d
        @Suppress("UNCHECKED_CAST") override fun getStringSet(k: String, d: MutableSet<String>?) = m[k] as MutableSet<String>? ?: d
        override fun getInt(k: String, d: Int) = m[k] as Int? ?: d
        override fun getLong(k: String, d: Long) = m[k] as Long? ?: d
        override fun getFloat(k: String, d: Float) = m[k] as Float? ?: d
        override fun getBoolean(k: String, d: Boolean) = m[k] as Boolean? ?: d
        override fun contains(k: String) = k in m
        override fun edit(): SharedPreferences.Editor = this
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun putString(k: String, v: String?) = apply { m[k] = v }
        override fun putStringSet(k: String, v: MutableSet<String>?) = apply { m[k] = v }
        override fun putInt(k: String, v: Int) = apply { m[k] = v }
        override fun putLong(k: String, v: Long) = apply { m[k] = v }
        override fun putFloat(k: String, v: Float) = apply { m[k] = v }
        override fun putBoolean(k: String, v: Boolean) = apply { m[k] = v }
        override fun remove(k: String) = apply { m.remove(k) }
        override fun clear() = apply { m.clear() }
        override fun commit() = true
        override fun apply() {}
    }

    private fun store() = Prefs().let { prefs -> ConfigStore(object : ContextWrapper(null) { override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs }) }

    /** Une tablette réglée : MQTT et Music Assistant sans adresse à eux suivent Home Assistant. */
    private fun home(own: Boolean = true) = store().apply {
        url = "http://192.168.1.10:8123"; token = "jeton"; mqttPass = "motdepasse"; immichUrl = "http://192.168.1.20:2283"; immichKey = "cle"; musicToken = "musique"
        if (own) { mqttHost = "192.168.1.11"; musicUrl = "http://192.168.1.12:8095" }
    }

    private fun backup(url: String = "", host: String = "", display: String = "", secrets: String? = null): JSONObject {
        val o = JSONObject().put("format", "homepanel-config").put("connection", JSONObject().put("url", url)).put("mqtt", JSONObject().put("host", host)).put("display", JSONObject("{$display}"))
        return if (secrets == null) o else o.put("secrets", JSONObject("{$secrets}"))
    }

    private fun ConfigStore.secrets() = listOf(token, mqttPass, immichKey, musicToken)
    private val all = listOf("jeton", "motdepasse", "cle", "musique")

    @Test fun restoringTheSameHouseKeepsTheSecrets() {
        val c = home(); c.importJson(backup("http://192.168.1.10:8123", "192.168.1.11", """"immichUrl":"http://192.168.1.20:2283","musicUrl":"http://192.168.1.12:8095""""), trusted = false)
        assertEquals(all, c.secrets())
        // Un autre port, ou https : la même machine.
        c.importJson(backup("https://192.168.1.10", "192.168.1.11"), trusted = false); assertEquals(all, c.secrets()); assertEquals("https://192.168.1.10", c.url)
    }

    @Test fun aSecretIsForgottenRatherThanSentElsewhere() {
        val ha = home(); ha.importJson(backup("http://192.168.1.66:8123"), trusted = false)
        assertEquals(listOf("", "motdepasse", "cle", "musique"), ha.secrets()); assertEquals("http://192.168.1.66:8123", ha.url)
        val rest = home(); rest.importJson(backup("", "192.168.1.66", """"immichUrl":"http://192.168.1.66","musicUrl":"http://192.168.1.66:8095""""), trusted = false)
        assertEquals(listOf("jeton", "", "", ""), rest.secrets())
        val trap = home(); trap.importJson(backup("http://ailleurs.example\\@192.168.1.10:8123"), trusted = false); assertEquals("", trap.token)
        // Avec ses propres secrets, la sauvegarde s'applique ; et quelqu'un qui connaît le code PIN restaure ce qu'il veut.
        val own = home(); own.importJson(backup("http://192.168.1.66:8123", secrets = """"token":"autre""""), trusted = false); assertEquals("autre", own.token)
        val known = home(); known.importJson(backup("http://192.168.1.66:8123", "192.168.1.66"), trusted = true); assertEquals(all, known.secrets())
    }

    @Test fun thoseWhoFollowHomeAssistantStayWhereTheyWere() {
        val c = home(own = false); assertEquals("192.168.1.10", c.mqttHost); assertEquals("", c.musicUrl)
        c.importJson(backup("http://192.168.1.66:8123"), trusted = false)
        assertEquals("192.168.1.10", c.mqttHost); assertEquals("http://192.168.1.10:8095", c.musicUrl); assertEquals(listOf("", "motdepasse", "cle", "musique"), c.secrets())
        // Rien à protéger : ils continuent de suivre.
        val free = store().apply { url = "http://192.168.1.10:8123"; token = "jeton" }
        free.keepAddresses(); free.url = "http://192.168.1.66:8123"; assertEquals("192.168.1.66", free.mqttHost); assertEquals("", free.musicUrl)
        // Vider l'adresse de Music Assistant, c'est la faire suivre Home Assistant : refusé s'il est ailleurs.
        val m = home(); assertTrue(Guard.leaks(m, JSONObject("""{"musicUrl":""}""")))
        val same = home().apply { musicUrl = "http://192.168.1.10:8095" }; assertFalse(Guard.leaks(same, JSONObject("""{"musicUrl":""}""")))
    }

    @Test fun thePageCannotSendASecretElsewhere() {
        val c = home()
        for (bad in listOf("""{"url":"http://192.168.1.66:8123"}""", """{"url":"http://192.168.1.66:8123","token":" "}""", """{"mqttHost":"192.168.1.66"}""", """{"immichUrl":"http://192.168.1.66"}""",
            """{"musicUrl":"http://192.168.1.66:8095"}""", """{"immichUrl":"http://192.168.1.66","token":"x"}""", """{"url":"http://192.168.1.10:8123","mqttHost":"192.168.1.66","token":"x"}""")) assertTrue(bad, Guard.leaks(c, JSONObject(bad)))
        for (good in listOf("""{}""", """{"theme":"noel"}""", """{"url":"http://192.168.1.10:8124"}""", """{"url":"http://192.168.1.66:8123","token":"autre"}""", """{"mqttHost":"192.168.1.66","mqttPass":"autre"}""",
            """{"mqttHost":"192.168.1.11","mqttPort":8883}""", """{"immichUrl":""}""")) assertFalse(good, Guard.leaks(c, JSONObject(good)))
        // Adresse effacée, puis une autre : le secret est toujours là, il faut le redonner.
        c.immichUrl = ""; assertTrue(Guard.leaks(c, JSONObject("""{"immichUrl":"http://192.168.1.66"}""")))
        // En démo, les secrets ne servent pas, mais ils sont bien là.
        c.demo = true; assertEquals("", c.musicToken); assertTrue(c.hasSecret("musicToken")); assertTrue(Guard.leaks(c, JSONObject("""{"musicUrl":"http://192.168.1.66:8095"}""")))
    }

    @Test fun aBackupDoesNotBringItsPinToATabletInUse() {
        val c = home(); c.importJson(backup(secrets = """"pin":"1234""""), trusted = false); assertEquals("", c.pin)
        val fresh = store(); fresh.importJson(backup("http://192.168.1.10:8123", secrets = """"token":"jeton","pin":"1234""""), trusted = false); assertEquals("1234", fresh.pin); assertEquals("jeton", fresh.token)
    }

    /** Le nom d'un calendrier finit dans une adresse de Home Assistant : seul un nom d'entité est gardé, qu'il vienne de la page ou d'une sauvegarde. */
    @Test fun onlyEntityNamesAreKeptAsCalendars() {
        val c = store()
        c.calendars = listOf("calendar.les_erables", "calendar.x/.\t./.\t./states", "calendar.x/../../states", "calendar.les_rives")
        assertEquals(listOf("calendar.les_erables", "calendar.les_rives"), c.calendars)
        c.recycleCalendar = "calendar.collection"; c.wasteCalendar = "calendar.collection"; c.peakCalendar = "calendar.peaks"
        for (bad in listOf("calendar.x/.\t./.\t./states", "calendar.x/../../states", "calendar.x?y=1", "Calendar.X")) { c.recycleCalendar = bad; c.wasteCalendar = bad; c.peakCalendar = bad }
        assertEquals(listOf("calendar.collection", "calendar.collection", "calendar.peaks"), listOf(c.recycleCalendar, c.wasteCalendar, c.peakCalendar))
        c.importJson(JSONObject().put("format", "homepanel-config").put("home", JSONObject().put("calendars", JSONArray(listOf("calendar.x/.\t./states", "calendar.les_rives"))).put("recycleCalendar", "calendar.x/.\n./config")))
        assertEquals(listOf("calendar.les_rives"), c.calendars); assertEquals("calendar.collection", c.recycleCalendar)
        // Aucun calendrier : le réglage se vide toujours.
        c.recycleCalendar = ""; assertEquals("", c.recycleCalendar)
    }

    /** Le code d'une sauvegarde suit la règle de celui qu'on tape : des chiffres, quatre au moins. Un autre ne pourrait plus être tapé sur la tablette. */
    @Test fun aBackupPinIsOneTheTabletCanType() {
        for (bad in listOf("12ab", "abcd", "123", "12 34")) {
            val fresh = store(); fresh.importJson(backup("http://192.168.1.10:8123", secrets = "\"token\":\"jeton\",\"pin\":\"$bad\""), trusted = false); assertEquals(bad, "", fresh.pin)
            val used = home().apply { pin = "4321" }; used.importJson(backup(secrets = "\"pin\":\"$bad\""), trusted = true); assertEquals(bad, "4321", used.pin)
        }
        val changed = home().apply { pin = "4321" }; changed.importJson(backup(secrets = "\"pin\":\"987654\""), trusted = true); assertEquals("987654", changed.pin)
        val removed = home().apply { pin = "4321" }; removed.importJson(backup(secrets = "\"pin\":\"\""), trusted = true); assertEquals("", removed.pin)
    }

    /** Un port hors limites, venu d'une sauvegarde écrite à la main, est ramené dans les limites. */
    @Test fun aPortStaysAPort() {
        val c = store(); c.mqttPort = 700_000; assertEquals(65535, c.mqttPort); c.mqttPort = -4; assertEquals(1, c.mqttPort)
        c.importJson(JSONObject().put("format", "homepanel-config").put("mqtt", JSONObject().put("port", 99_999))); assertEquals(65535, c.mqttPort)
    }
}
