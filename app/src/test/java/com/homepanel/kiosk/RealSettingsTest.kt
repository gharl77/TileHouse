package com.homepanel.kiosk

import android.content.ContextWrapper
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

/** Ce qui ne doit jamais se perdre : les vrais réglages pendant la démo, les secrets devant un fichier abîmé ou une clé absente. */
class RealSettingsTest {
    private val m = HashMap<String, Any?>()

    private fun store(): ConfigStore {
        val loader = javaClass.classLoader
        lateinit var edit: SharedPreferences.Editor
        edit = Proxy.newProxyInstance(loader, arrayOf(SharedPreferences.Editor::class.java)) { _, f, a ->
            when {
                f.name.startsWith("put") -> { m[a[0] as String] = a[1]; edit }
                f.name == "remove" -> { m.remove(a[0] as String); edit }
                f.name == "commit" -> true
                else -> null
            }
        } as SharedPreferences.Editor
        val prefs = Proxy.newProxyInstance(loader, arrayOf(SharedPreferences::class.java)) { _, f, a ->
            when {
                f.name == "edit" -> edit
                f.name == "contains" -> (a[0] as String) in m
                f.name.startsWith("get") && a != null -> m[a[0] as String] ?: a[1]
                else -> null
            }
        } as SharedPreferences
        return ConfigStore(object : ContextWrapper(null) { override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs })
    }

    @Test fun theDemoNeverReplacesTheRealSettings() {
        val c = store()
        c.customChips = JSONArray("""[{"entity":"sensor.laveuse"}]"""); c.weatherAlerts = listOf("sensor.alertes"); c.peakReminder = 30; c.birthdayCalendar = "calendar.fetes"; c.tmdbKey = "cle"
        c.demo = true
        val before = HashMap(m)
        c.customChips = JSONArray(); c.morningSources = JSONArray(); c.timerPresets = JSONArray(); c.trackers = JSONArray(); c.weatherAlerts = emptyList(); c.personPhotos = JSONObject()
        c.launchSkip = listOf("scene.x"); c.summaryOn = listOf("scene.x"); c.summaryOff = emptyList(); c.nightShortcut = "scene.x"; c.departShortcut = "scene.x"
        c.recycleCalendar = "calendar.x"; c.wasteCalendar = "calendar.x"; c.recycleKeyword = "x"; c.wasteKeyword = "x"; c.peakCalendar = "calendar.x"; c.peakReminder = 0; c.coverPrice = "sensor.x"
        c.birthdayCalendar = "calendar.x"; c.radarCamera = "camera.x"; c.batteryLow = 1; c.maintenanceLow = 1; c.morningStart = 0; c.morningEnd = 0; c.tmdbKey = "x"; c.youtubeKey = "x"; c.musicToken = "x"
        c.shortcuts = emptyList(); c.hiddenSections = listOf("weather"); c.homeFavorites = emptyList(); c.todoLists = emptyList()
        assertEquals(before, m)
        c.demo = false
        assertEquals("sensor.laveuse", c.customChips.getJSONObject(0).getString("entity")); assertEquals(listOf("sensor.alertes"), c.weatherAlerts); assertEquals(30, c.peakReminder); assertEquals("calendar.fetes", c.birthdayCalendar); assertEquals("cle", c.tmdbKey)
        // Hors de la démo, tout s'enregistre.
        c.peakReminder = 45; assertEquals(45, c.peakReminder)
    }

    /** Une page restée ouverte sur les pièces de la démo ne peut pas les enregistrer à la place des vraies. */
    @Test fun leavingTheDemoIsANewListOfRooms() {
        val c = store(); val real = c.roomsRev
        c.demo = true; val demo = c.roomsRev; assertNotEquals(real, demo)
        c.demo = false; assertNotEquals(demo, c.roomsRev); assertNotEquals(real, c.roomsRev)
    }

    @Test fun anUnreadablePinIsNotAMissingPin() {
        m["pin"] = "enc:AAAA"; m["token"] = "enc:AAAA"; m["url"] = "http://192.168.1.10:8123"
        val c = store()
        assertEquals("", c.pin); assertTrue(c.pinUnreadable); assertTrue(c.hasSecret("token"))
        assertTrue("le jeton illisible reste protégé", Guard.leaks(c, JSONObject("""{"url":"http://192.168.1.66:8123"}""")))
        // L'échec n'est pas retenu : dès que la lecture est possible, le code est de nouveau demandé.
        m["pin"] = "1234"; assertEquals("1234", c.pin); assertFalse(c.pinUnreadable)
        c.pin = ""; assertFalse(c.pinUnreadable)
    }

    @Test fun aDamagedBackupChangesNothing() {
        val c = store().apply { url = "http://192.168.1.10:8123"; token = "jeton"; mqttHost = "192.168.1.11"; mqttPass = "motdepasse" }
        val before = HashMap(m)
        val bad = JSONObject("""{"format":"homepanel-config","rooms":[{"id":"a","entities":[]}],"connection":{"url":"http://192.168.1.66:8123"},"mqtt":{"host":"192.168.1.66"}}""")
        assertThrows(Exception::class.java) { c.importJson(bad, trusted = false) }
        assertEquals(before, m); assertEquals("jeton", c.token); assertEquals("motdepasse", c.mqttPass)
    }

    @Test fun aCapitalLetterInAnAddressIsTheSameMachine() {
        val c = store().apply { url = "Http://192.168.1.10:8123"; token = "jeton"; immichUrl = "HTTP://192.168.1.20:2283/"; immichKey = "cle" }
        assertEquals("http://192.168.1.10:8123", c.url); assertEquals("http://192.168.1.20:2283", c.immichUrl)
        assertFalse(Guard.leaks(c, JSONObject("""{"url":"HTTP://192.168.1.10:8123","immichUrl":"Http://192.168.1.20:2283"}"""))); assertTrue(Guard.leaks(c, JSONObject("""{"url":"HTTP://192.168.1.66:8123"}""")))
        c.importJson(JSONObject("""{"format":"homepanel-config","connection":{"url":"HTTP://192.168.1.10:8123"},"display":{"immichUrl":"HTTP://192.168.1.20:2283"}}"""), trusted = false)
        assertEquals("http://192.168.1.10:8123", c.url); assertEquals("jeton", c.token); assertEquals("cle", c.immichKey)
    }
}
