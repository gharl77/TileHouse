package com.homepanel.kiosk

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException

/** Ce que l'app fait quand Home Assistant ou le broker MQTT disparaît, redémarre ou revient. */
class LostConnectionTest {
    private val bell = "event.sonnette"
    private val yesterday = "2026-12-10T21:14:03.120+00:00"
    private val justNow = "2026-12-11T09:59:30.000+00:00"
    private val now = CameraHealth.iso("2026-12-11T10:00:00+00:00")!!

    // ------------------------------------------------------------ sonnette et détections

    @Test fun anOldRingIsNotAnnouncedWhenHomeAssistantRestarts() {
        val w = EventWatch()
        assertFalse("premier état reçu", w.isNew(bell, yesterday, now))
        w.connectionLost()
        assertFalse(w.isNew(bell, "unavailable", now)); assertFalse(w.isNew(bell, yesterday, now))
        // L'intégration de la caméra recharge, sans coupure de la connexion.
        assertFalse(w.isNew(bell, "unavailable", now)); assertFalse(w.isNew(bell, yesterday, now))
        assertTrue("le vrai coup de sonnette suivant", w.isNew(bell, justNow, now)); assertFalse("une seule fois", w.isNew(bell, justNow, now))
    }

    @Test fun aRingMissedDuringACutIsAnnouncedOnlyIfRecent() {
        fun after(ring: String) = EventWatch().run { isNew(bell, "2026-12-09T08:00:00+00:00", now); connectionLost(); isNew(bell, ring, now) }
        assertFalse(after(yesterday)); assertTrue(after(justNow))
        // Muette au démarrage de l'app : son premier vrai état n'est pas un événement.
        assertFalse(EventWatch().run { isNew(bell, "unavailable", now); isNew(bell, yesterday, now) })
    }

    @Test fun aWrongClockDoesNotLoseARing() {
        val late = now + 5 * 3_600_000L // l'horloge de la tablette avance de cinq heures
        val w = EventWatch(); w.isNew(bell, yesterday, late); assertTrue(w.isNew(bell, justNow, late))
        // Tout premier coup de sonnette d'une sonnette neuve.
        val fresh = EventWatch(); fresh.isNew(bell, "unknown", late); fresh.connectionLost(); fresh.isNew(bell, "unknown", late); assertTrue(fresh.isNew(bell, justNow, late))
    }

    // ------------------------------------------------------------ états de Home Assistant

    @Test fun anEntityThatIsGoneNoLongerKeepsItsState() {
        val states = hashMapOf(
            "lock.entree" to EntityState("lock.entree", "locked", JSONObject().put("friendly_name", "Porte d'entrée"), 5L),
            "light.salon" to EntityState("light.salon", "on", JSONObject()),
            "sensor.muet" to EntityState("sensor.muet", "unknown", JSONObject()),
            "lock.autre" to EntityState("lock.autre", "locked", JSONObject()))
        val mute = states.getValue("sensor.muet")
        val gone = HaClient.markMissing(states, listOf("lock.entree", "light.salon", "sensor.muet", "switch.jamais_vu"), JSONObject().put("light.salon", JSONObject()), now)
        assertEquals(listOf("lock.entree"), gone)
        val lock = states.getValue("lock.entree")
        assertEquals("unavailable", lock.state); assertEquals("locked", lock.known); assertEquals("Porte d'entrée", lock.name); assertEquals(now, lock.changed)
        assertEquals("on", states.getValue("light.salon").state); assertSame(mute, states["sensor.muet"])
        assertEquals("suivie par un autre abonnement", "locked", states.getValue("lock.autre").state); assertNull(states["switch.jamais_vu"])
    }

    @Test fun onlyARealAnswerAboutACameraIsKept() {
        fun error(code: String?) = JSONObject().put("success", false).put("error", JSONObject().put("message", "x").also { if (code != null) it.put("code", code) })
        assertTrue(CameraResolver.settled(JSONObject().put("success", true))); assertTrue("caméra écrite en YAML", CameraResolver.settled(error("not_found")))
        assertFalse("pas connecté", CameraResolver.settled(error(null))); assertFalse("Home Assistant démarre", CameraResolver.settled(error("unknown_command"))); assertFalse(CameraResolver.settled(JSONObject()))
    }

    // ------------------------------------------------------------ MQTT

    private fun packet(type: Int, size: Int): ByteArray {
        val o = ByteArrayOutputStream(); o.write(type)
        var n = size
        do { var b = n % 128; n /= 128; if (n > 0) b = b or 0x80; o.write(b) } while (n > 0)
        o.write(ByteArray(size) { 7 })
        return o.toByteArray()
    }

    @Test fun aHugeMessageIsSkippedAndTheNextOneIsRead() {
        val i = DataInputStream((packet(0x31, 1_500_000) + packet(0x30, 300)).inputStream())
        assertEquals(0x31, i.readUnsignedByte()); assertNull(MqttClient.readBody(i))
        assertEquals(0x30, i.readUnsignedByte()); assertEquals(300, MqttClient.readBody(i)!!.size); assertEquals(-1, i.read())
        // Coupée au milieu : une erreur, pas une boucle.
        val cut = DataInputStream(packet(0x31, 1_500_000).copyOf(900_000).inputStream()); cut.readUnsignedByte()
        assertThrows(EOFException::class.java) { MqttClient.readBody(cut) }
    }

    @Test fun twoTabletsWithTheSameNameSlowDown() {
        var d = 2000L
        val waits = List(7) { d = MqttClient.nextDelay(d, 1_000L); d }
        assertEquals(listOf(4_000L, 8_000L, 16_000L, 32_000L, 60_000L, 60_000L, 60_000L), waits)
        assertEquals("chassée par l'autre, qui attendait une minute", 60_000L, MqttClient.nextDelay(d, 61_000L))
        assertEquals("connexion qui a tenu : reprise rapide", 2_000L, MqttClient.nextDelay(d, 3_600_000L))
    }
}
