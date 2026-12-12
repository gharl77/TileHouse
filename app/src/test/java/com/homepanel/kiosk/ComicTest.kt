package com.homepanel.kiosk

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Calendar
import java.util.GregorianCalendar

/** Bande dessinée : titre de l'épisode, prochain épisode, flash, bruits, arrivées et buts. */
class ComicTest {
    @Before fun french() = I18n.apply("fr")
    @After fun restore() = I18n.apply("fr")

    private fun st(id: String, state: String, vararg attrs: Pair<String, Any>) =
        EntityState(id, state, JSONObject().apply { for ((k, v) in attrs) put(k, v) })
    private val min = 60_000L

    @Test fun episodeTitleFollowsTheDay() {
        fun t(away: Boolean = false, live: Boolean = false, cond: String = "sunny", temp: Double? = 12.0, hour: Int = 14, night: Boolean = false) =
            Comic.episode("Les Érables", away, live, cond, temp, hour, night)
        assertEquals("Les Érables sans héros", t(away = true, live = true, cond = "snowy"))
        assertEquals("Les Érables devant le match !", t(live = true, cond = "snowy"))
        assertEquals("Les Érables sous la neige !", t(cond = "snowy", temp = -20.0))
        assertEquals("Les Érables contre le grand froid !", t(temp = -15.0))
        assertEquals("Les Érables et la canicule !", t(temp = 30.0))
        assertEquals("Les Érables en pleine action !", t())
        assertEquals("Les Érables et la nuit tombante !", t(hour = 20, night = true))
        assertEquals("Les Érables en pleine soirée !", t(hour = 20))
        assertEquals("Les Érables jusqu'au bout de la nuit…", t(hour = 2))
        // Chaque heure et chaque temps ont leur version anglaise.
        val conds = listOf("", "lightning", "pouring", "snowy", "hail", "exceptional", "windy", "fog", "rainy")
        fun all() = (0..23).flatMap { h -> listOf(t(hour = h, night = true), t(hour = h)) } + conds.map { t(cond = it) } + listOf(t(away = true), t(live = true), t(temp = -20.0), t(temp = 35.0))
        val fr = all(); I18n.apply("en"); val en = all()
        for ((a, b) in fr.zip(en)) assertNotEquals(a, b)
    }

    @Test fun weatherInFahrenheit() {
        assertEquals(-20.0, Comic.celsius(st("weather.erables", "sunny", "temperature" to -4.0, "temperature_unit" to "°F"))!!, 0.01)
        assertEquals(12.0, Comic.celsius(st("weather.erables", "sunny", "temperature" to 12.0))!!, 0.01)
        assertNull(Comic.celsius(null))
    }

    @Test fun emptyHouseOnlyWhenEveryoneAnswers() {
        assertTrue(Comic.away(listOf(st("person.lea", "not_home"), st("person.hugo", "Bureau"))))
        assertFalse(Comic.away(listOf(st("person.lea", "not_home"), st("person.hugo", "home"))))
        assertFalse(Comic.away(listOf(st("person.lea", "not_home"), st("person.hugo", "unavailable"))))
        assertFalse(Comic.away(emptyList()))
        assertTrue(Comic.armed(listOf(st("alarm_control_panel.maison", "armed_away"))))
        assertFalse(Comic.armed(listOf(st("alarm_control_panel.maison", "disarmed"))))
    }

    @Test fun nextEpisodeIsTheFirstToCome() {
        val now = GregorianCalendar(2026, Calendar.DECEMBER, 11, 18, 0).timeInMillis
        fun at(day: Int, h: Int, m: Int = 0) = GregorianCalendar(2026, Calendar.DECEMBER, day, h, m).timeInMillis
        val list = listOf(Comic.Next("Déjà commencé", at(11, 0), true), Comic.Next("Cours de piano", at(12, 9, 30)), Comic.Next("Recyclage", at(12, 0), true), Comic.Next("Trop loin", at(25, 9)))
        val n = Comic.next(list, now)!!
        assertEquals("Recyclage", n.what); assertEquals("demain", Comic.whenText(n, now))
        assertEquals("demain à 09:30", Comic.whenText(list[1], now))
        assertEquals("aujourd'hui à 19:00", Comic.whenText(Comic.Next("Match", at(11, 19)), now))
        assertEquals("lundi à 08:00", Comic.whenText(Comic.Next("Dentiste", at(14, 8)), now))
        assertNull(Comic.next(list.take(1), now))
    }

    @Test fun flashForForgottenDoorsAndParcels() {
        val now = 1_000_000_000L
        assertNull(Comic.forgotten(now - 9 * min, now)); assertNull(Comic.forgotten(0L, now))
        assertEquals(25, Comic.forgotten(now - 27 * min, now))
        assertEquals("Porte avant ouverte depuis 25 min", Comic.doorText("Porte avant", 25)); assertEquals("Porte avant ouverte depuis 2 h", Comic.doorText("Porte avant", 130))
        fun notice(age: Long, title: String, icon: String = "") = StoredNotice(age, now - age * min, JSONObject().put("title", title).put("icon", icon).toString())
        assertEquals("Colis livré", Comic.parcel(listOf(notice(5, "On sonne à la porte", "🔔"), notice(30, "Colis livré")), now)?.notice?.title)
        assertEquals("Livraison", Comic.parcel(listOf(notice(5, "Livraison", "📦")), now)?.notice?.title)
        assertNull(Comic.parcel(listOf(notice(13 * 60, "Colis livré")), now))
        assertTrue(Choices.fridge("binary_sensor.porte_frigo", "Porte du réfrigérateur")); assertFalse(Choices.fridge("binary_sensor.porte_avant", "Porte avant"))
    }

    @Test fun soundsOfTouchAndChange() {
        assertEquals("TADAM !", Comic.tapSound("light", "off")); assertEquals("CLIC !", Comic.tapSound("light", "on")); assertNull(Comic.tapSound("lock", "locked"))
        assertEquals("CLIC-CLAC !", Comic.changeSound("lock", "", "unlocked", "locked"))
        assertNull(Comic.changeSound("lock", "", "unavailable", "locked"))
        assertEquals("VRRRR !", Comic.changeSound("cover", "blind", "open", "closing")); assertNull(Comic.changeSound("cover", "blind", "closing", "closed"))
        assertEquals("VRRRR !", Comic.changeSound("cover", "blind", "open", "closed"))
        assertEquals("BLAM !", Comic.changeSound("binary_sensor", "door", "on", "off")); assertNull(Comic.changeSound("binary_sensor", "door", "off", "on"))
        assertEquals("FLOUP !", Comic.changeSound("binary_sensor", "window", "off", "on")); assertNull(Comic.changeSound("binary_sensor", "motion", "off", "on"))
        assertTrue(Comic.newsworthy("light", "off", "on")); assertFalse(Comic.newsworthy("sensor", "20", "21")); assertFalse(Comic.newsworthy("light", "unavailable", "on"))
        // Chaque bruit a sa version anglaise.
        val words = listOf("light", "switch", "fan", "cover", "scene", "button").flatMap { listOf(Comic.tapSound(it, "on"), Comic.tapSound(it, "off")) } + listOf("CLIC-CLAC !", "VRRRR !", "OUF !", "BLAM !", "FLOUP !", "CLONK !", "BUT !", "VICTOIRE !")
        for (w in words) assertTrue(w, w in I18n.EN)
    }

    @Test fun arrivalsNeedARealAbsence() {
        val a = Comic.Arrivals()
        assertFalse("premier état reçu", a.arrived("person.lea", true, 0))
        assertFalse(a.arrived("person.lea", false, 1 * min))
        assertFalse("capteur qui clignote", a.arrived("person.lea", true, 2 * min))
        assertFalse(a.arrived("person.lea", false, 10 * min))
        assertTrue(a.arrived("person.lea", true, 40 * min))
        assertFalse("déjà là", a.arrived("person.lea", true, 41 * min))
        assertEquals("Léa arrive !", Comic.arrivalText(listOf("Léa"))); assertEquals("Léa, Hugo et Sam arrivent !", Comic.arrivalText(listOf("Léa", "Hugo", "Sam")))
    }

    @Test fun goalsAndVictory() {
        val g = Comic.Goals()
        fun game(state: String, us: String, them: String = "2", sport: String = "hockey") = st("sensor.equipe", state, "sport" to sport, "team_abbr" to "ORI", "opponent_abbr" to "CAS", "team_score" to us, "opponent_score" to them)
        assertNull("premier état reçu", g.check(game("IN", "2")))
        assertNull("but de l'adversaire", g.check(game("IN", "2", "3")))
        assertEquals("BUT !", g.check(game("IN", "3"))); assertNull(g.check(game("IN", "3")))
        assertEquals("VICTOIRE !", g.check(game("POST", "3"))); assertNull(g.check(game("POST", "3")))
        assertNull("un but refusé", Comic.Goals().apply { check(game("IN", "3")) }.check(game("IN", "2")))
        assertNull("au basketball, pas de but", Comic.Goals().apply { check(game("IN", "50", sport = "basketball")) }.check(game("IN", "52", sport = "basketball")))
        assertTrue(Scores.game(game("POST", "3"))!!.won); assertFalse(Scores.game(game("POST", "1"))!!.won); assertFalse(Scores.game(game("IN", "3"))!!.won)
    }

    @Test fun uneAbsenceNoteeAuDepartCompte() {
        // L'écran se reconstruit alors que Léa est partie depuis dix minutes : son retour s'annonce quand même.
        val a = Comic.Arrivals()
        assertFalse(a.arrived("person.lea", false, 1_000_000L - 10 * 60_000L))
        assertTrue(a.arrived("person.lea", true, 1_000_000L))
    }

    @Test fun coverPriceIsACostOfTheHouse() {
        fun cost(v: String, unit: String = "CAD") = st("sensor.cout", v, "unit_of_measurement" to unit)
        assertEquals("sans capteur", "0,00 $", Cover.price(null)); assertEquals("muet", "0,00 $", Cover.price(cost("unavailable"))); assertEquals("0,00 $", Cover.price(cost("NaN")))
        assertEquals("4,35 $", Cover.price(cost("4.35"))); assertEquals("12,50 €", Cover.price(cost("12.5", "EUR"))); assertEquals("3,00 €", Cover.price(cost("3", "€")))
        assertEquals("$", Cover.currency("cad")); assertNull(Cover.currency("kWh")); assertNull("un tarif n'est pas un coût", Cover.currency("CAD/kWh"))
        I18n.apply("en")
        assertEquals("$0.00", Cover.price(null)); assertEquals("$4.35", Cover.price(cost("4.35"))); assertEquals("-$1.20", Cover.price(cost("-1.2"))); assertEquals("8.10 CHF", Cover.price(cost("8.1", "CHF")))
    }
}
