package com.homepanel.kiosk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Chaque skin doit rester lisible : c'est ce qui casse le plus facilement quand on en ajoute une. */
class SkinTest {
    private fun lum(c: Int): Double {
        fun ch(shift: Int): Double { val v = ((c shr shift) and 0xFF) / 255.0; return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * ch(16) + 0.7152 * ch(8) + 0.0722 * ch(0)
    }
    private fun contrast(a: Int, b: Int): Double { val x = lum(a); val y = lum(b); return (max(x, y) + 0.05) / (min(x, y) + 0.05) }
    private fun opaque(c: Int) = (c ushr 24) >= 0xE0

    @Test fun keysAreUniqueAndNamed() {
        assertEquals(Skin.keys.size, Skin.keys.toSet().size)
        assertEquals(Skin.keys.size, Skin.names.size)
        assertTrue(Skin.names.all { it.isNotBlank() })
        assertEquals("homekit", Skin.keys.first())
    }

    @Test fun unknownKeyFallsBackToHomeKit() {
        Skin.use("n-existe-pas")
        assertEquals("homekit", Skin.key)
    }

    @Test fun textIsReadableOnPanels() {
        for (k in Skin.keys) {
            Skin.use(k)
            assertTrue("$k : texte illisible sur les fenêtres", contrast(Skin.ink, Skin.panel) >= 7.0)
            assertTrue("$k : texte du bouton principal illisible", contrast(Skin.onPrimary, Skin.primary) >= 4.5)
        }
    }

    @Test fun tileTextIsReadableOnOpaqueTiles() {
        for (k in Skin.keys) {
            Skin.use(k)
            for (active in listOf(true, false)) {
                val look = Skin.tile(active, 0xFFFFB300.toInt())
                if (opaque(look.fill)) {
                    assertTrue("$k (allumé=$active) : nom illisible", contrast(look.name, look.fill) >= 4.5)
                    assertTrue("$k (allumé=$active) : statut illisible", contrast(look.status, look.fill) >= 3.0)
                }
            }
        }
    }

    @Test fun onAndOffTilesLookDifferent() {
        for (k in Skin.keys) {
            Skin.use(k)
            val on = Skin.tile(true, 0xFFFFB300.toInt()); val off = Skin.tile(false, 0xFFFFB300.toInt())
            assertTrue("$k : une tuile allumée doit se distinguer", on.fill != off.fill || on.stroke != off.stroke || on.iconTint != off.iconTint)
        }
    }

    @Test fun sizesAreSane() {
        for (k in Skin.keys) {
            Skin.use(k)
            assertTrue(k, Skin.tileH >= Skin.iconD + 2 * 8)
            assertTrue(k, Skin.tileMinW in 120..480) // les rangées de la bande dessinée sont larges : deux par ligne
            assertTrue(k, Skin.textScale in 0.8f..1.5f)
        }
    }


    /**
     * La bande dessinée suit le tableau de bord « Comic Book » de Home Assistant : page bleu nuit à points quel que soit le
     * thème, qui ne se montre plus que par le ruban de la couverture (« Édition de Noël »…).
     */
    @Test fun comicBookLooksLikeTheHaDashboard() {
        Skin.use("bd")
        assertTrue("fond uni absent", Skin.plainBackground != 0 && opaque(Skin.plainBackground))
        assertTrue("trame de points absente", Skin.dots != 0)
        assertTrue("texte illisible sur la page", contrast(Skin.ink, Skin.plainBackground) >= 7.0)
        assertTrue("cartouche illisible", contrast(Skin.cartoucheInk, 0xFFFFF3C4.toInt()) >= 7.0)
        assertTrue(Skin.cover)
        val row = Skin.tile(true, 0)
        assertTrue("l'icône allumée n'est pas dans l'étoile", row.iconBurst != 0 && row.bar != 0)
        for (t in Themes.all) assertTrue(t.key, Cover.edition(t).isNotBlank() && !Cover.edition(t).contains("SPÉCIALE"))
        // Les autres skins n'ont ni bandeau, ni trame, ni cartouches, ni couverture.
        for (k in Skin.keys - "bd") { Skin.use(k); assertTrue(k, !Skin.hasBanner && Skin.dots == 0 && Skin.titleFace == null && !Skin.cover && Skin.plainBackground == 0) }
    }

    @Test fun coverIssueAndInitials() {
        val c = java.util.Calendar.getInstance().apply { set(2026, java.util.Calendar.DECEMBER, 6) }
        assertTrue(Cover.issue(c), Cover.issue(c).startsWith("N° 340 · ") && Cover.issue(c).endsWith("2026"))
        assertEquals("L", Cover.initial(" léa"))
        assertEquals("?", Cover.initial(""))
        assertEquals("Les Érables", Cover.house("  Les Érables "))
        assertEquals("", Cover.edition(null))
        assertTrue(Cover.festive("noel") && !Cover.festive("automne") && !Cover.festive(null))
        // Ruban : rouge de Noël et texte blanc ; texte foncé sur les rubans clairs.
        assertEquals(0xFFC8102E.toInt() to 0xFFFFFFFF.toInt(), Cover.ribbonColors("noel"))
        assertEquals(0xFF16181D.toInt(), Cover.ribbonColors("halloween").second)
    }

    private fun st(id: String, state: String, vararg attrs: Pair<String, Any>) =
        EntityState(id, state, org.json.JSONObject().apply { for ((k, v) in attrs) put(k, v) })

    @Test fun stickersAndBubbles() {
        assertEquals("Ouvert !", Cover.sticker(st("binary_sensor.porte_cote", "on", "device_class" to "door"))?.text)
        assertEquals(null, Cover.sticker(st("binary_sensor.porte_cote", "off", "device_class" to "door")))
        assertEquals(null, Cover.sticker(st("binary_sensor.mouvement", "on", "device_class" to "motion")))
        assertTrue(Cover.sticker(st("lock.entree", "unlocked"))!!.stamp)
        assertEquals(null, Cover.sticker(st("cover.store", "open", "device_class" to "blind")))
        assertEquals("Zzz…", Cover.sticker(st("vacuum.robot", "docked"))?.text)
        assertTrue(Cover.sticker(st("vacuum.robot", "error"))!!.alert)
        assertEquals("Léa n'est pas là", Cover.whereabouts("Léa", false, "cuisine"))
        assertEquals("Hugo est là ! (bureau)", Cover.whereabouts("Hugo", true, "bureau"))
        assertEquals("", Cover.room("home")); assertEquals("salle de jeux", Cover.room("salle_de_jeux"))
        // Cartouche du haut d'une pièce : présence et lumières ; rien si la pièce n'a ni l'une ni les autres.
        val room = mapOf(
            "binary_sensor.mvt" to st("binary_sensor.mvt", "on", "device_class" to "motion"),
            "light.a" to st("light.a", "on"), "light.b" to st("light.b", "on"), "light.c" to st("light.c", "off"))
        assertEquals("Pendant ce temps… quelqu'un est là · 2 lumières allumées", Cover.roomLine(room.keys.toList(), room))
        assertEquals("Pendant ce temps… tout est éteint", Cover.roomLine(listOf("light.c"), room))
        assertEquals(null, Cover.roomLine(listOf("switch.x"), room))
    }

    @Test fun avatarPhotosAndPhoneBattery() {
        val states = mapOf(
            "person.lea" to st("person.lea", "home", "friendly_name" to "Léa", "device_trackers" to org.json.JSONArray().put("device_tracker.tel_lea")),
            "sensor.tel_lea_battery_level" to st("sensor.tel_lea_battery_level", "12"),
            "sensor.tel_lea_battery_state" to st("sensor.tel_lea_battery_state", "discharging"),
            "sensor.lea_presence" to st("sensor.lea_presence", "cuisine", "friendly_name" to "Léa Presence"),
        )
        // Un capteur de présence prend la personne du même prénom ; un choix fait dans la page web l'emporte.
        assertEquals("person.lea", Avatars.personFor("sensor.lea_presence", "Léa", org.json.JSONObject(), states))
        assertEquals("person.hugo", Avatars.personFor("sensor.lea_presence", "Léa", org.json.JSONObject().put("sensor.lea_presence", "person.hugo"), states))
        assertEquals(12, Avatars.lowBattery(states["person.lea"], states))
        val charging = states + ("sensor.tel_lea_battery_state" to st("sensor.tel_lea_battery_state", "charging"))
        assertEquals(null, Avatars.lowBattery(charging["person.lea"], charging))
        // La tablette doit suivre la personne choisie et les piles de son téléphone, sinon elle ne voit pas la photo.
        val w = Avatars.wanted(listOf("sensor.lea_presence"), org.json.JSONObject().put("sensor.lea_presence", "person.lea"), states)
        assertTrue(w.toString(), w.containsAll(listOf("person.lea", "device_tracker.tel_lea", "sensor.tel_lea_battery_level")))
        assertEquals("person.lea", Avatars.guess(" Léa "))
        assertEquals("person.marie_eve", Avatars.guess("Marie-Ève"))
        val clean = Avatars.clean(org.json.JSONObject().put("a", "upload").put("b", "person.x").put("c", "http://ailleurs"))
        assertEquals(setOf("a", "b"), clean.keys().asSequence().toSet())
    }

    @Test fun nightCityAndComicArt() {
        // Lune : nouvelle le 6 janvier 2000 à 18 h 14 UTC, pleine le 21 janvier 2000 vers 4 h 40 UTC.
        assertTrue(City.moonAge(947182440000L) < 0.001)
        val full = City.moonAge(948429600000L)
        assertTrue("$full", full in 0.47..0.53 && City.moonLit(full) > 0.98)
        assertEquals("BRRR !", City.weatherSound("cloudy", -5.0))
        assertEquals("PLIC PLOC !", City.weatherSound("rainy", 4.0))
        assertEquals(null, City.weatherSound("sunny", 18.0))
        val rooms = listOf(Room("a", "Salon", null).apply { entities.add(RoomEntity("light.a")); entities.add(RoomEntity("light.b")) })
        val st = mapOf("light.a" to st("light.a", "on"), "light.b" to st("light.b", "off"))
        assertEquals(1, City.lightsOn(rooms, st))
        // Illustrations des pièces : d'après le nom ; une pièce au prénom d'un enfant devient sa chambre.
        assertEquals(R.drawable.room_c_sofa, HomeText.roomArt("Salon"))
        assertEquals(R.drawable.room_c_bed, HomeText.roomArt("Parents"))
        assertEquals(R.drawable.room_c_guest, HomeText.roomArt("Chambre d'amis"))
        assertEquals(R.drawable.room_c_stairs, HomeText.roomArt("Sous-sol"))
        assertEquals(R.drawable.room_c_dining, HomeText.roomArt("Salle à manger"))
        assertEquals(R.drawable.room_c_bed_kids, HomeText.roomArt("Hugo", setOf("Léa", "Hugo")))
        assertEquals(R.drawable.room_c_home, HomeText.roomArt("Atelier"))
        assertEquals(R.drawable.wx_c_moon, HomeText.weatherArt("sunny", night = true))
    }

    @Test fun mixBlendsChannels() {
        assertEquals(0xFF000000.toInt(), Skin.mix(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0f))
        assertEquals(0xFFFFFFFF.toInt(), Skin.mix(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 1f))
        assertEquals(0xFF7F7F7F.toInt(), Skin.mix(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0.5f))
    }

    @Test fun holidayWishOnlyOnTheDay() {
        fun day(y: Int, m: Int, d: Int) = java.util.GregorianCalendar(y, m - 1, d, 9, 30)
        assertEquals(19, Themes.daysUntil("noel", day(2026, 12, 6), "CA"))
        assertEquals(0, Themes.daysUntil("noel", day(2026, 12, 25), "CA"))
        assertEquals(364, Themes.daysUntil("noel", day(2026, 12, 26), "CA"))
        assertEquals(1, Themes.daysUntil("jour_an", day(2026, 12, 31), "CA"))
        assertEquals(0, Themes.daysUntil("paques", day(2027, 3, 28), "CA"))
        assertEquals(0, Themes.daysUntil("action_grace", day(2026, 10, 12), "CA"))
        assertEquals(0, Themes.daysUntil("action_grace", day(2026, 11, 26), "US"))
        assertEquals(null, Themes.daysUntil("hanoukka", day(2026, 12, 6), "CA"))
        // Passage à l'heure d'été (8 mars 2026) : le compte reste juste.
        assertEquals(10, Themes.daysUntil("st_patrick", day(2026, 3, 7), "CA"))
        assertEquals("J-19 avant Noël", Themes.countdown("noel", 19))
        assertEquals("J-3 avant l'Halloween", Themes.countdown("halloween", 3))
    }
}
