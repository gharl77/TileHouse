package com.homepanel.kiosk

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InputStream

/** La page web face à un inconnu du Wi-Fi ou à un site Internet : qui peut l'ouvrir, et ce qu'on accepte de lui. */
class PageAccessTest {
    @Test fun onlyAnAddressOfTheHouseOpensThePage() {
        for (h in listOf(null, "", "192.168.1.42:8080", "192.168.1.42", "[fe80::1]:8080", "LOCALHOST:8080", "tablette", "tablette:8080", "Tablette.local:8080", "cuisine.lan", "cuisine.maison.home.arpa:8080", "tablette.localdomain"))
            assertTrue(h.orEmpty(), Guard.localHost(h))
        for (h in listOf("ailleurs.example", "ailleurs.example:8080", "192.168.1.42.ailleurs.example", "tablette.local.ailleurs.example:8080", "a.b", "192.168.1.42@ailleurs.example")) assertFalse(h, Guard.localHost(h))
        // Le nom de Home Assistant sert aussi à ouvrir la page (panneau, serveur mandataire).
        assertTrue(Guard.localHost("ha.example.org:8443", "https://HA.example.org")); assertFalse(Guard.localHost("ailleurs.example", "https://ha.example.org"))
        assertFalse(Guard.localHost("x y", "http://a@b"))
    }

    /** L'adresse de Home Assistant finit dans un en-tête de chaque réponse. */
    @Test fun theOriginNeverBreaksAHeader() {
        assertEquals("http://maison.local:8123", Guard.origin("http://Maison.local:8123/lovelace")); assertEquals("https://ha.example.org", Guard.origin("https://ha.example.org"))
        assertEquals("http://[fe80::1]:8123", Guard.origin("http://[fe80::1]:8123"))
        for (bad in listOf("", "maison", "http://a%0d%0a%0d%0a%3Cscript%3E", "http://a;script-src", "http://a b", "http://")) assertEquals(bad, "", Guard.origin(bad))
    }

    @Test fun aStrangerCannotPutAButtonOnTheScreen() {
        val text = """{"title":"Mise à jour","message":"Touchez OK","imageFile":"/data/x","actions":[{"title":"OK","service":"lock.unlock","entity_id":"lock.entree"}]}"""
        val stranger = JSONObject(Guard.notice(text, known = false)); assertFalse(stranger.has("actions")); assertFalse(stranger.has("imageFile")); assertEquals("Touchez OK", stranger.getString("message"))
        val known = JSONObject(Guard.notice(text, known = true)); assertTrue(known.has("actions")); assertFalse(known.has("imageFile"))
        for (plain in listOf("", "Le souper est prêt", "{pas du json")) assertEquals(plain, Guard.notice(plain, known = false))
    }

    @Test fun aNewPinHasFourDigits() {
        assertEquals("1234", Guard.newPin("1234", "")); assertEquals("123456789012", Guard.newPin("12 34 56 78 90 12 34", ""))
        assertEquals("", Guard.newPin("", "1234"))
        for (bad in listOf("1", "123", "abcd", "1a2")) assertNull(bad, Guard.newPin(bad, "1234"))
        assertEquals("un ancien code court sert encore", "12", Guard.newPin("12", "12"))
    }

    @Test fun theWaitDoublesUpToAnHour() {
        val t = PinTries(); var now = 1_000L
        for (min in listOf(1, 2, 4, 8, 16, 32, 60, 60)) {
            repeat(5) { assertEquals(PinTries.WRONG, t.attempt("a", false, now)) }
            // Pendant l'attente, même le bon code est refusé : sinon, on continuerait d'essayer.
            assertEquals(min * 60_000L, t.attempt("a", true, now))
            now += min * 60_000L
        }
        assertEquals(0L, t.attempt("a", true, now))
        repeat(5) { assertEquals(PinTries.WRONG, t.attempt("a", false, now)) }
        assertEquals(60_000L, t.attempt("a", true, now))
    }

    @Test fun oneDeviceDoesNotLockTheOthers() {
        val t = PinTries()
        assertEquals(0L, t.attempt("maison", true, 0L))
        repeat(5) { t.attempt("inconnu", false, 1_000L) }
        assertTrue(t.attempt("inconnu", true, 1_000L) > 0); assertEquals(0L, t.attempt("maison", true, 1_000L)); assertEquals(0L, t.attempt("autre", true, 1_000L))
    }

    /** Changer d'adresse à chaque essai ne donne pas des essais sans fin ; un appareil déjà entré n'en souffre pas. */
    @Test fun manyAddressesCountTogether() {
        val t = PinTries()
        assertEquals(0L, t.attempt("maison", true, 0L))
        for (i in 1..10) repeat(3) { assertEquals(PinTries.WRONG, t.attempt("192.168.1.$i", false, 1_000L)) }
        assertEquals(60_000L, t.attempt("192.168.1.99", false, 1_000L)); assertEquals(0L, t.attempt("maison", true, 1_000L))
        assertEquals(0L, t.attempt("192.168.1.99", true, 61_000L))
    }

    @Test fun aRequestIsReadAsItArrives() {
        val data = ByteArray(200_000) { (it * 31).toByte() }
        /** Un Wi-Fi qui livre par petits morceaux. */
        fun slow(d: ByteArray) = object : InputStream() {
            var at = 0
            override fun read() = if (at < d.size) d[at++].toInt() and 0xFF else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (at >= d.size) return -1
                val n = minOf(len, 1_000, d.size - at); d.copyInto(b, off, at, at + n); at += n; return n
            }
        }
        assertArrayEquals(data, WebServer.readBody(slow(data), data.size)); assertArrayEquals(data.copyOf(10), WebServer.readBody(slow(data), 10))
        // Coupée, ou annoncée plus grosse qu'elle n'est : ce qui est arrivé, sans plus.
        assertArrayEquals(data, WebServer.readBody(slow(data), 2_000_000)); assertEquals(0, WebServer.readBody(slow(ByteArray(0)), 2_000_000).size)
        assertEquals(0, WebServer.readBody(slow(data), 0).size); assertEquals(0, WebServer.readBody(slow(data), -5).size)
    }

    /** Le code PIN se vérifie avant le corps de la demande : refusée, elle est lue jusqu'au bout (le navigateur reçoit le refus) sans être gardée. */
    @Test fun aRefusedRequestIsReadButNotKept() {
        class Sent(val d: ByteArray) : InputStream() {
            var at = 0
            override fun read() = if (at < d.size) d[at++].toInt() and 0xFF else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (at >= d.size) return -1
                val n = minOf(len, 1_000, d.size - at); d.copyInto(b, off, at, at + n); at += n; return n
            }
        }
        val data = """{"message":"${"a".repeat(300_000)}"}""".toByteArray()
        val no = WebServer.Reply(401, "application/json", "{}")
        var routed = 0
        val refused = Sent(data)
        assertTrue(WebServer.answer(refused, data.size, no) { routed++; WebServer.Reply(200, "application/json", it) } === no)
        assertEquals(0, routed); assertEquals(data.size, refused.at)
        // Annoncée plus grosse qu'elle n'est : on s'arrête à la fin de l'envoi.
        val cut = Sent(data); WebServer.answer(cut, 2_000_000, no) { no }; assertEquals(data.size, cut.at)
        // Acceptée : le corps arrive entier à qui répond.
        val reply = WebServer.answer(Sent(data), data.size, null) { routed++; WebServer.Reply(200, "application/json", it) }
        assertEquals(1, routed); assertEquals(String(data), reply.body)
    }
}
