package com.homepanel.kiosk

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Les jetons et les mots de passe ne suivent pas une adresse qui change de machine ; une alarme ne s'arrête pas toute seule. */
class GuardTest {
    @Test fun theMachineOfAnAddress() {
        assertEquals("192.168.1.10", Guard.host("http://192.168.1.10:8123")); assertEquals("192.168.1.10", Guard.host("192.168.1.10")); assertEquals("192.168.1.10", Guard.host(" https://192.168.1.10/lovelace?x=1@y "))
        assertEquals("maison.local", Guard.host("http://Maison.local:8123/")); assertEquals("[fe80::1]", Guard.host("http://[fe80::1]:8123/x"))
        assertEquals("", Guard.host("")); assertEquals("", Guard.host("   "))
    }

    /** Des adresses qui montrent une machine à l'œil et une autre au réseau : on ne devine pas, on redemande le secret. */
    private val traps = listOf("http://192.168.1.10:8123@ailleurs.example/", "http://ailleurs.example\\@192.168.1.10:8123", "http://ailleurs.example#@192.168.1.10:8123",
        "http://ailleurs.example?@192.168.1.10", "http:ailleurs.example/://192.168.1.10", "http:\\\\ailleurs.example/x://192.168.1.10", "http://192.168.1.10\\@ailleurs.example", "http://ailleurs.example 192.168.1.10",
        // L'app n'y reconnaîtrait pas le début et en ajouterait un second : la machine s'appellerait « http ».
        "HTTP://192.168.1.10:8123", "Https://192.168.1.10")

    @Test fun aTrickyAddressIsNotGuessed() {
        for (t in traps) { assertNull(t, Guard.host(t)); assertTrue(t, Guard.moves("http://192.168.1.10:8123", t, saved = true, given = false)) }
        // La bibliothèque réseau, elle, irait bien ailleurs : c'est ce que la règle évite.
        assertEquals("ailleurs.example", traps[1].toHttpUrlOrNull()?.host); assertEquals("ailleurs.example", traps[2].toHttpUrlOrNull()?.host)
        // Toute adresse acceptée désigne la même machine pour la règle et pour la bibliothèque réseau.
        for (a in listOf("http://192.168.1.10:8123", "https://maison.local/x?y=1@z", "http://Maison.local:8123/a#b")) assertEquals(a, Guard.host(a), a.toHttpUrlOrNull()?.host)
    }

    @Test fun aSavedSecretDoesNotFollowAnotherMachine() {
        val home = "http://192.168.1.10:8123"
        assertTrue(Guard.moves(home, "http://192.168.1.66:8123", saved = true, given = false))
        assertTrue(Guard.moves("", home, saved = true, given = false))
        // Saisi de nouveau, jamais enregistré, ou même machine (autre port, https, chemin, casse) : rien à protéger.
        assertFalse(Guard.moves(home, "http://192.168.1.66:8123", saved = true, given = true)); assertFalse(Guard.moves(home, "http://192.168.1.66:8123", saved = false, given = false))
        for (same in listOf("https://192.168.1.10", "192.168.1.10:443", "http://192.168.1.10:8123/x", "")) assertFalse(same, Guard.moves(home, same, saved = true, given = false))
        assertFalse(Guard.moves("http://Maison.local", "http://maison.LOCAL:8123", saved = true, given = false))
        // Une adresse déjà enregistrée, même inhabituelle, peut être renvoyée telle quelle par la page.
        assertFalse(Guard.moves("http://moi@maison.local", "http://moi@maison.local/", saved = true, given = false))
    }

    /** Un clavier met souvent une majuscule au début : l'adresse est remise en forme avant d'être comparée et enregistrée. */
    @Test fun aCapitalLetterInTheSchemeIsCorrected() {
        assertEquals("http://192.168.1.10:8123", Guard.scheme(" HTTP://192.168.1.10:8123 ")); assertEquals("https://Maison.local/X", Guard.scheme("Https://Maison.local/X"))
        for (same in listOf("http://192.168.1.10", "192.168.1.10", "", "httpbin.example")) assertEquals(same, Guard.scheme(same))
        assertFalse(Guard.moves("http://192.168.1.10:8123", Guard.scheme("HTTP://192.168.1.10:8123/x"), saved = true, given = false))
        assertEquals("http", "http://HTTP://192.168.1.10".toHttpUrlOrNull()?.host)
    }

    @Test fun aSecretProtectedByHttpsDoesNotGoBackToPlainText() {
        for (to in listOf("http://maison.local:8123", "maison.local", "HTTP://maison.local")) assertTrue(to, Guard.moves("https://maison.local", to, saved = true, given = false))
        assertFalse(Guard.moves("https://maison.local", "https://maison.local:8443", saved = true, given = false))
        assertFalse(Guard.moves("https://maison.local", "http://maison.local", saved = true, given = true))
    }

    @Test fun anAlarmIsNotStoppedByASilentDetector() {
        assertEquals(true, SafetyAlarm.alert("on")); assertEquals(false, SafetyAlarm.alert("off"))
        // Brûlé, débranché, Home Assistant qui redémarre : on n'en sait rien.
        assertNull(SafetyAlarm.alert("unavailable")); assertNull(SafetyAlarm.alert("unknown"))
    }

    @Test fun timersSurviveARestart() {
        val now = 1_800_000_000_000L
        val running = KitchenTimer(1, "10:00", 600_000L, "Pâtes"); val paused = KitchenTimer(2, "5:00", 300_000L).apply { left = 90_000L }
        val text = KitchenTimers.toJson(listOf(running, paused), now)
        val back = KitchenTimers.parse(text, now + 60_000L)
        assertEquals(listOf("Pâtes", ""), back.map { it.name }); assertEquals(listOf("10:00", "5:00"), back.map { it.label })
        // Celle qui tourne a avancé pendant l'arrêt ; celle en pause a attendu.
        assertEquals(540_000L, back[0].left); assertFalse(back[0].paused); assertEquals(90_000L, back[1].left); assertTrue(back[1].paused)
        // Finie pendant l'arrêt : on sait depuis combien de temps.
        assertEquals(-120_000L, KitchenTimers.parse(text, now + 720_000L)[0].left)
        for (bad in listOf(null, "", "pas du json", "[{}]", """[{"total":0,"end":5}]""")) assertTrue(KitchenTimers.parse(bad, now).isEmpty())
    }

    /** Un nom venu d'ailleurs ne fait pas lire à la tablette, avec son jeton, une autre adresse de Home Assistant que celle prévue. */
    @Test fun aPathStaysWhereItStarts() {
        for (ok in listOf("/api/camera_proxy/camera.entree", "/api/calendars/calendar.les_erables?start=2026-12-18T00%3A00%3A00-05%3A00&end=x", "/api/image/serve/abc123/512x512",
            "/local/photos/lea.jpg?v=2", "/api/history/period/2026-12-18T00%3A00%3A00?filter_entity_id=sensor.salon..x")) assertTrue(ok, Guard.plainPath(ok))
        for (bad in listOf("/api/camera_proxy/camera.x/../../states", "/api/camera_proxy/..", "/api/calendars/%2e%2e/%2E%2e/config", "/api/calendars/.%2E/x", "/api/./states",
            "//ailleurs.example/x", "/api/camera_proxy\\..\\..\\states", "api/states", "", "@ailleurs.example/x")) assertFalse(bad, Guard.plainPath(bad))
    }

    /** Les adresses de la maison, que l'image d'un flux venu d'Internet ne peut pas faire appeler. */
    @Test fun theAddressesOfTheHouse() {
        fun private(a: String) = Guard.privateAddress(java.net.InetAddress.getByName(a))
        for (a in listOf("192.168.1.1", "10.0.0.5", "172.16.4.4", "172.31.255.1", "127.0.0.1", "169.254.10.10", "0.0.0.0", "100.64.0.1", "100.127.9.9",
            "::1", "fe80::1", "fd12:3456::1", "fc00::1", "::ffff:192.168.1.1", "224.0.0.251")) assertTrue(a, private(a))
        for (a in listOf("8.8.8.8", "172.32.0.1", "100.63.255.255", "100.128.0.1", "192.169.1.1", "2606:4700::1111", "::ffff:8.8.8.8")) assertFalse(a, private(a))
    }

    /** Le lecteur d'adresses retire les tabulations et les sauts de ligne avant de chercher les « .. » : pour lui, « .<tab>. » en est un. */
    @Test fun aHiddenCharacterDoesNotMoveThePath() {
        for (bad in listOf("/api/calendars/calendar.x/.\t./.\t./states?start=x", "/api/calendars/calendar.x/.\n./states", "/api/calendars/%2e\r./config",
            "/api/camera_proxy/camera.x/.\u000c./states", "/api/calendars/calendar.x\u0000", "/api/calendars/calendar.x\u007f")) assertFalse(bad.map { it.code }.toString(), Guard.plainPath(bad))
    }

    /** Ce que le garde laisse passer, le réseau le demande tel quel : jamais un chemin plus court que celui qu'on a écrit. */
    @Test fun whatPassesIsWhatTheNetworkAsks() {
        val pieces = listOf("x", "calendar.x", "", ".", "..", "%2e", "%2E%2e", ".%2e", "\t", ".\t.", "\t..", "..\n", "%2e\r.", ".\u000c.", "..\u0000", ". .", ".\u00a0.", "..;", "%252e%252e", "\u2024\u2024", "\uff0e\uff0e")
        val names = pieces + pieces.flatMap { a -> pieces.map { "$a/$it" } } + pieces.flatMap { a -> pieces.flatMap { b -> pieces.map { "$a/$b/$it" } } }
        for (name in names) {
            val path = "/api/calendars/$name"
            if (!Guard.plainPath("$path?start=x")) continue
            val asked = try { okhttp3.Request.Builder().url("http://ha.example:8123$path?start=x").build().url.encodedPath } catch (_: IllegalArgumentException) { continue }
            assertTrue(name.map { it.code }.toString() + " -> " + asked, asked.startsWith("/api/calendars/") && asked.count { it == '/' } == path.count { it == '/' })
        }
    }
}
