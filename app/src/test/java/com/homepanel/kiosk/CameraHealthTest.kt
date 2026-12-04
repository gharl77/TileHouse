package com.homepanel.kiosk

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Une vignette de caméra dit l'âge vrai de son image, et si la caméra est hors ligne ou sa pile faible. */
class CameraHealthTest {
    @After fun french() = I18n.apply("fr")

    private fun st(id: String, state: String, vararg attrs: Pair<String, String>) = EntityState(id, state, JSONObject().apply { for ((k, v) in attrs) put(k, v) })
    private fun link(state: String, dc: String = "connectivity") = st("binary_sensor.sonnette_connectivity", state, "device_class" to dc)
    private fun pile(state: String, dc: String = "battery", unit: String = "%") = st("sensor.sonnette_battery", state, "device_class" to dc, "unit_of_measurement" to unit)
    private val day = 86_400_000L
    private val now = CameraHealth.iso("2026-12-04T18:50:00+00:00")!!

    @Test fun theDeviceSaysItLostItsLink() {
        assertTrue(CameraHealth.offline(st("camera.sonnette", "idle"), listOf(link("off"))))
        assertTrue(CameraHealth.offline(st("camera.sonnette", "unavailable"), emptyList()))
        // Un capteur qui n'est pas un lien, un lien rétabli ou inconnu : on ne dit rien.
        for (l in listOf(link("off", "problem"), link("on"), link("unknown"), null)) assertFalse(CameraHealth.offline(st("camera.sonnette", "idle"), listOf(l)))
        assertFalse(CameraHealth.offline(null, emptyList()))
    }

    @Test fun theLowestBatteryInPercent() {
        assertEquals(2, CameraHealth.battery(listOf(pile("2"), pile("57.6"))))
        assertEquals(58, CameraHealth.battery(listOf(pile("57.6"))))
        for (bad in listOf(pile("unknown"), pile("12", dc = "temperature"), pile("3.7", unit = "V"), null)) assertNull(CameraHealth.battery(listOf(bad)))
    }

    @Test fun anEventImageIsAsOldAsItsEvent() {
        val image = st("image.sonnette_last_event", "2026-12-04T00:59:51.967055+00:00")
        val detection = st("event.sonnette_detection", "2026-11-23T22:02:28.414+00:00"); val ring = st("event.sonnette_doorbell", "2026-11-23T01:26:12.110+00:00")
        // La même image republiée onze jours plus tard : elle date du dernier événement.
        assertEquals(CameraHealth.iso("2026-11-23T22:02:28.414+00:00"), CameraHealth.takenAt(image, listOf(detection, ring)))
        // L'image suit son événement de quelques secondes : c'est bien elle.
        val fresh = st("image.parking_last_event", "2026-12-04T18:41:30.200824+00:00")
        assertEquals(CameraHealth.iso("2026-12-04T18:41:30.200824+00:00"), CameraHealth.takenAt(fresh, listOf(st("event.parking_detection", "2026-12-04T18:41:26.316+00:00"))))
        // Sans événements, ou sans heure d'image.
        assertEquals(CameraHealth.iso("2026-12-04T00:59:51.967055+00:00"), CameraHealth.takenAt(image, listOf(st("event.x", "unknown"), null)))
        assertEquals(0L, CameraHealth.takenAt(st("image.x", "unknown"), listOf(detection))); assertEquals(0L, CameraHealth.takenAt(null, emptyList()))
    }

    @Test fun howOld() {
        val ago = listOf(0L, 59_000L, 12 * 60_000L, 3 * 3_600_000L, 47 * 3_600_000L, 11 * day).map { CameraHealth.ago(it) }
        assertEquals(listOf("à l'instant", "à l'instant", "il y a 12 min", "il y a 3 h", "il y a 47 h", "il y a 11 j"), ago)
        I18n.apply("en")
        assertEquals(listOf("just now", "12 min ago", "3 h ago", "11 days ago"), listOf(0L, 12 * 60_000L, 3 * 3_600_000L, 11 * day).map { CameraHealth.ago(it) })
    }

    @Test fun whatTheTileSays() {
        val old = now - 11 * day
        assertEquals("Hors ligne · il y a 11 j · pile 2 %" to true, CameraHealth.note(true, 2, old, now, 10))
        assertEquals("il y a 3 h" to false, CameraHealth.note(false, 90, now - 3 * 3_600_000L, now, 10))
        assertEquals("à l'instant · pile 8 %" to true, CameraHealth.note(false, 8, now, now, 10))
        // Pile au-dessus du seuil, ou pastille des piles désactivée (0) : on n'en parle pas.
        assertEquals("Hors ligne" to true, CameraHealth.note(true, 2, 0L, now, 0)); assertEquals("" to false, CameraHealth.note(false, 50, 0L, now, 10))
        I18n.apply("en"); assertEquals("Offline · 11 days ago · battery 2 %" to true, CameraHealth.note(true, 2, old, now, 10))
    }

    @Test fun theDeviceOfAnEufyCamera() {
        val related = listOf("camera.sonnette", "image.sonnette_last_event", "sensor.sonnette_battery", "sensor.sonnette_battery_temperature", "sensor.sonnette_battery_health",
            "binary_sensor.sonnette_connectivity", "binary_sensor.sonnette_motion", "binary_sensor.sonnette_charging", "event.sonnette_detection", "event.sonnette_doorbell", "switch.sonnette_rtsp_stream")
        val info = CameraResolver.build("camera.sonnette", related)
        assertEquals(listOf("binary_sensor.sonnette_connectivity"), info.links); assertEquals(listOf("sensor.sonnette_battery"), info.batteries)
        assertEquals(listOf("event.sonnette_detection", "event.sonnette_doorbell"), info.events)
        assertEquals(setOf("binary_sensor.sonnette_connectivity", "sensor.sonnette_battery", "image.sonnette_last_event", "event.sonnette_detection", "event.sonnette_doorbell"), info.health.toSet())
        // Sans appareil connu : les noms Eufy, essayés tels quels.
        val bare = CameraResolver.build("camera.cour", emptyList())
        assertEquals(listOf("binary_sensor.cour_connectivity"), bare.links); assertEquals(listOf("sensor.cour_battery"), bare.batteries)
    }

    /** La caméra donne l'image de son dernier événement (Eufy) : même photo, réencodée et réduite ; une autre scène, non. */
    @Test fun theSamePictureIsRecognised() {
        val scene = IntArray(ImagePrint.W * ImagePrint.H) { i -> val v = (i * 37 % 200) + 20; (0xFF shl 24) or (v shl 16) or (v shl 8) or v }
        val noisy = IntArray(scene.size) { i -> val v = ((scene[i] and 0xFF) + (if (i % 2 == 0) 1 else -1)).coerceIn(0, 255); (0xFF shl 24) or (v shl 16) or (v shl 8) or v }
        val other = IntArray(scene.size) { i -> val v = (i * 53 % 200) + 20; (0xFF shl 24) or (v shl 16) or (v shl 8) or v }
        val a = ImagePrint.of(scene, 1920, 1080)
        assertTrue(ImagePrint.same(a, ImagePrint.of(noisy, 640, 360)))
        assertFalse(ImagePrint.same(a, ImagePrint.of(other, 640, 360)))
        // Une autre forme (vignette carrée de l'événement), ou pas d'empreinte : pas la même.
        assertFalse(ImagePrint.same(a, ImagePrint.of(scene, 640, 640))); assertFalse(ImagePrint.same(a, IntArray(0)))
    }

    @Test fun theBatteryChipNamesASafetyDevice() {
        val list = Health.parse("""[["Bouton", 10, 0], ["Serrure du cabanon", 4, 1], ["Détecteur", -1, 1]]""")
        assertEquals(listOf(true, true, false), list.map { it.important })
        // Le plus faible des appareils importants (une pile « faible » sans pourcentage compte comme vide).
        assertEquals("Détecteur : pile faible  ·  +2", Health.batteryChip(list)!!.text)
        assertEquals("Serrure du cabanon : pile 4 %  ·  +1", Health.batteryChip(Health.parse("""[["Bouton", 10, 0], ["Serrure du cabanon", 4, 1]]"""))!!.text)
        assertEquals("Serrure du cabanon : pile 4 %", Health.batteryChip(Health.parse("""[["Serrure du cabanon", 4, 1]]"""))!!.text)
        // Rien d'important : comme avant. Et les réponses d'avant (sans le troisième champ) se lisent encore.
        assertEquals("2 piles faibles", Health.batteryChip(Health.parse("""[["Bouton", 10, 0], ["Capteur", 8]]"""))!!.text)
        assertEquals("1 pile faible", Health.batteryChip(Health.parse("""[["Bouton", 10]]"""))!!.text); assertNull(Health.batteryChip(emptyList()))
        I18n.apply("en"); assertEquals("Serrure du cabanon: battery 4 %  ·  +1", Health.batteryChip(Health.parse("""[["Bouton", 10, 0], ["Serrure du cabanon", 4, 1]]"""))!!.text)
    }
}
