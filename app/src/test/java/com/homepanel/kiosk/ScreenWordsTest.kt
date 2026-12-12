package com.homepanel.kiosk

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.TimeZone

/** Ce que disent les écrans : un mot juste, jamais rassurant à tort, et le bon geste derrière chaque toucher. */
class ScreenWordsTest {
    private val zone = TimeZone.getDefault()
    @Before fun setUp() { I18n.apply("fr"); TimeZone.setDefault(TimeZone.getTimeZone("America/Toronto")) }
    @After fun restore() { I18n.apply("fr"); TimeZone.setDefault(zone) }

    private fun st(id: String, state: String, dc: String = "", unit: String = "", name: String = "") =
        id to EntityState(id, state, JSONObject().put("device_class", dc).put("unit_of_measurement", unit).put("friendly_name", name))
    private fun room(vararg ids: String) = Room("r", "Salon").apply { for (id in ids) entities.add(RoomEntity(id)) }
    private fun chip(r: Room, kind: String, vararg states: Pair<String, EntityState>) = Present.chips(r, mapOf(*states)).firstOrNull { it.kind == kind }

    @Test fun shortWordsMustBeWholeToHideATemperature() {
        fun shown(name: String) = chip(room("sensor.t"), "temp", st("sensor.t", "21", "temperature", "°C", name)) != null
        for (n in listOf("Température espace bureau", "Spare room temperature", "Fourth floor temperature", "Température fournaise")) assertTrue(n, shown(n))
        for (n in listOf("Température du four", "Oven temperature", "Température spa", "Température congélateur", "Réfrigérateur", "Freezer", "Température piscine")) assertFalse(n, shown(n))
    }

    @Test fun theCurveIsTheOneOfTheChip() {
        val r = room("sensor.congelateur", "sensor.buse", "sensor.salon", "sensor.hum")
        val states = mapOf(st("sensor.congelateur", "-18", "temperature", "°C", "Température congélateur"), st("sensor.buse", "210", "temperature", "°C", "Buse"),
            st("sensor.salon", "21.5", "temperature", "°C", "Température salon"), st("sensor.hum", "40", "humidity", "%", "Humidité"))
        assertEquals("sensor.salon", Present.chipSensor("temp", r, states)); assertEquals("sensor.hum", Present.chipSensor("hum", r, states))
        assertTrue(Present.chips(r, states).first { it.kind == "temp" }.text.startsWith("21"))
        assertNull(Present.chipSensor("temp", room("sensor.congelateur"), states)); assertNull(Present.chipSensor("temp", r, emptyMap()))
    }

    @Test fun aDetectorThatDoesNotAnswerIsNeverCalm() {
        val r = room("binary_sensor.a", "binary_sensor.b")
        for ((dc, kind) in listOf("smoke" to "smoke", "carbon_monoxide" to "smoke", "gas" to "smoke", "moisture" to "leak")) {
            fun of(a: String, b: String) = chip(r, kind, st("binary_sensor.a", a, dc), st("binary_sensor.b", b, dc))!!
            assertEquals(dc, 0, of("off", "off").level)
            assertEquals(dc, 1, of("off", "unavailable").level); assertEquals("Détecteur sans réponse", of("off", "unknown").text); assertEquals("2 détecteurs sans réponse", of("unknown", "unavailable").text)
            // Une vraie alerte passe toujours devant.
            assertEquals(dc, 2, of("on", "unavailable").level)
        }
        // Pas encore reçu : on n'en dit rien.
        assertNull(chip(r, "smoke", st("light.z", "on"))); assertNull(Present.chips(r, emptyMap()).firstOrNull())
        // La fenêtre de la pastille montre le détecteur de fuite muet.
        assertTrue(Present.listed("leak", st("binary_sensor.a", "unavailable", "moisture").second, false)); assertFalse(Present.listed("leak", st("binary_sensor.a", "off", "moisture").second, false))
        assertEquals("Gaz détecté !", chip(r, "smoke", st("binary_sensor.a", "on", "gas"))!!.text)
    }

    @Test fun onThePriorityHomeASilentDetectorIsAPillNotARedCard() {
        fun c(kind: String, level: Int) = Present.Chip(0, kind, level, kind)
        val rules = HomeFlow.parseRules("")
        val calm = HomeFlow.place(listOf(c("smoke", 1), c("leak", 1)), rules) { _, _ -> true }
        assertTrue(calm.cards.isEmpty()); assertEquals(listOf("smoke", "leak"), calm.info.map { it.kind })
        val alert = HomeFlow.place(listOf(c("leak", 2), c("smoke", 2)), rules) { _, _ -> true }
        assertEquals(listOf("smoke", "leak"), alert.cards.map { it.chip.kind }); assertTrue(alert.cards.all { it.red })
        assertTrue(HomeFlow.silentDetector(c("leak", 1))); assertFalse(HomeFlow.silentDetector(c("leak", 2)) || HomeFlow.silentDetector(c("smoke", 0)) || HomeFlow.silentDetector(c("lock", 1)))
    }

    @Test fun aLockHomeAssistantDoesNotKnowIsNotLocked() {
        val r = room("lock.a", "lock.b"); val b = st("lock.b", "locked")
        val n = HomeCare.night(r, mapOf(b)); assertEquals(listOf("lock.a"), n.mute.map { it.id }); assertFalse(n.locked); assertFalse(n.clear)
        assertEquals("Serrure sans réponse", chip(r, "lock", b)!!.text); assertEquals(1, chip(r, "lock", b)!!.level); assertTrue(Present.listed("lock", null, false))
        // Au démarrage, aucun état n'est encore arrivé : on n'affirme rien, sans alerter.
        val start = HomeCare.night(r, emptyMap()); assertEquals(2, start.settling.size); assertTrue(start.mute.isEmpty()); assertFalse(start.locked)
        assertNull(Present.chips(r, emptyMap()).firstOrNull())
        assertTrue(HomeCare.night(r, mapOf(st("lock.a", "locked"), b)).clear)
    }

    @Test fun onlyOpeningAClosedGateAsksFirst() {
        fun asks(state: String, dc: String) = Present.wouldOpenGate("cover.a", st("cover.a", state, dc).second)
        for (dc in listOf("garage", "gate", "door")) {
            assertTrue(dc, asks("closed", dc))
            for (s in listOf("open", "opening", "closing", "unknown", "unavailable")) assertFalse("$dc $s", asks(s, dc))
        }
        assertFalse(asks("closed", "shade")); assertFalse(asks("closed", "")); assertFalse(Present.wouldOpenGate("cover.a", null))
        assertFalse(Present.wouldOpenGate("light.a", st("light.a", "closed", "garage").second))
    }

    @Test fun theWindowOfAGateAsksBeforeOpeningToo() {
        fun asks(state: String, dc: String = "garage", to: Int = 100) = Present.opensGate("cover.a", st("cover.a", state, dc).second, to)
        for (dc in listOf("garage", "gate", "door")) for (s in listOf("closed", "closing", "unknown", "unavailable")) assertTrue("$dc $s", asks(s, dc))
        assertTrue(asks("closed", to = 1)) // glissée du doigt, même un peu
        assertFalse(asks("closed", to = 0)); assertFalse(asks("closing", to = 0)) // fermer reste immédiat
        assertFalse(asks("open")); assertFalse(asks("opening")); assertFalse(asks("open", to = 40)) // déjà ouverte
        assertFalse(asks("closed", "shade")); assertFalse(asks("closed", "curtain")); assertFalse(Present.opensGate("cover.a", null))
    }

    @Test fun aMovingLockOffersNothing() {
        fun action(s: String) = Present.quickAction("lock.a", st("lock.a", s).second)
        assertNull(action("locking")); assertNull(action("unlocking"))
        assertEquals("Déverrouiller", action("locked")); assertEquals("Verrouiller", action("unlocked")); assertEquals("Verrouiller", action("jammed"))
        assertEquals("Ouverture…", Present.status(st("lock.a", "opening").second))
    }

    @Test fun smallValuesAndPricesKeepTheirDigits() {
        fun v(state: String, unit: String, dc: String = "") = Present.sensorValue(st("sensor.a", state, dc, unit).second)
        assertEquals("0,04 $", v("0.04", "$")); assertEquals("0,078 $/kWh", v("0.0779", "$/kWh")); assertEquals("1,20 €", v("1.2", "€")); assertEquals("3,50 CAD", v("3.5", "CAD", "monetary"))
        assertEquals("0,034 A", v("0.034", "A")); assertEquals("12,3 W", v("12.34", "W")); assertEquals("0 A", v("-0.0001", "A"))
        // Une température ou un pourcentage se lit sans ces décimales.
        assertEquals("0,5°", v("0.46", "°C")); assertEquals("0,5 %", v("0.46", "%")); assertEquals("21,5°", v("21.46", "°C"))
        assertEquals("—", v("unknown", "")); assertEquals("texte", v("texte", ""))
    }

    @Test fun aMomentIsSaidInTheTimeOfTheTablet() {
        // Vendredi 11 décembre 2026, 10 h à Toronto (15 h en temps universel).
        val now = 1_797_001_200_000L
        fun v(state: String, dc: String) = Present.sensorValue(st("sensor.a", state, dc).second, now)
        assertEquals("15:30", v("2026-12-11T20:30:00+00:00", "timestamp")); assertEquals("15:30", v("2026-12-11T20:30:00.123456Z", "timestamp"))
        // Minuit passé en temps universel, mais encore ce soir ici.
        assertEquals("22:15", v("2026-12-12T03:15:00+00:00", "timestamp"))
        assertTrue(v("2026-12-12T20:30:00+00:00", "timestamp").let { it.startsWith("sam") && it.endsWith(" 15:30") && "12" !in it })
        assertTrue(v("2026-12-24T20:30:00+00:00", "timestamp").let { it.startsWith("24 d") && it.endsWith(" 15:30") })
        assertTrue(v("2026-12-10T20:30:00+00:00", "timestamp").startsWith("10 d"))
        assertTrue(v("2026-12-24", "date").startsWith("24 d")); assertTrue(v("2026-12-12", "date").let { it.startsWith("sam") && "12 d" in it })
        I18n.apply("en"); assertEquals("Dec 24 15:30", v("2026-12-24T20:30:00+00:00", "timestamp")); I18n.apply("fr")
        // Illisible, ou pas une date : tel quel.
        assertEquals("bientôt", v("bientôt", "timestamp")); assertEquals("2026-12-11", v("2026-12-11", ""))
    }

    @Test fun anUnreachableSensorDoesNotSendAnyoneOut() {
        fun p(lea: String, hugo: String) = HomeText.presence(listOf("person.lea", "person.hugo"), mapOf(st("person.lea", lea, name = "Léa"), st("person.hugo", hugo, name = "Hugo")))
        assertEquals("Personne n'est à la maison", p("not_home", "not_home")); assertEquals("Tout le monde est à la maison", p("home", "home"))
        assertEquals("", p("unavailable", "unavailable")); assertEquals("", p("not_home", "unavailable")); assertEquals("Léa est à la maison", p("home", "unavailable"))
        // « Inconnu » reste une absence pour un capteur de présence par Bluetooth.
        assertEquals("Personne n'est à la maison", HomeText.presence(listOf("sensor.lea"), mapOf(st("sensor.lea", "unknown", name = "Léa"))))
        assertEquals("Non disponible", HomeText.condition("unavailable")); assertEquals("Non disponible", HomeText.condition("unknown"))
    }

    @Test fun aRoomLineForgetsTheSilentOnes() {
        val states = mapOf(st("binary_sensor.m", "unavailable", "motion"), st("light.a", "unavailable"), st("light.b", "off"))
        assertNull(Cover.roomLine(listOf("binary_sensor.m", "light.a"), states))
        assertEquals("Pendant ce temps… tout est éteint", Cover.roomLine(listOf("binary_sensor.m", "light.a", "light.b"), states))
    }

    @Test fun aFamilyRoomIsNotAGuestRoom() {
        for (n in listOf("Family room", "Salle familiale", "Salle TV")) assertEquals(n, R.drawable.room_c_sofa, HomeText.roomArt(n))
        for (n in listOf("Chambre d'amis", "Amis", "Chambre des amies", "Guest room")) assertEquals(n, R.drawable.room_c_guest, HomeText.roomArt(n))
        assertTrue(HomeText.roomArt("Miami") != R.drawable.room_c_guest)
        assertEquals(R.drawable.room_c_bed_kids, HomeText.roomArt("Chambre d'ado"))
    }

    @Test fun theLaunchCountsTheDevicesItHides() {
        fun r(id: String, state: String = "on") = Launch.Row(id, id, state, state)
        val hidden = listOf(r("lock.a", "unlocked"), r("light.b"), r("light.c", "unavailable"), r("light.d"))
        // La serrure n'est pas dans l'état demandé, une lumière ne répond pas ; la dernière est arrivée, l'autre n'avait rien à faire.
        assertEquals(2, Launch.hiddenWaiting(hidden, setOf("light.d"), mapOf("lock.a" to "locked", "light.d" to "on")))
        assertEquals(1, Launch.hiddenWaiting(hidden, setOf("lock.a"), emptyMap())); assertEquals(0, Launch.hiddenWaiting(emptyList(), emptySet(), null))
        assertFalse(Launch.waits(r("light.b"), null)); assertTrue(Launch.waits(r("light.b", "unknown"), null))
    }
}
