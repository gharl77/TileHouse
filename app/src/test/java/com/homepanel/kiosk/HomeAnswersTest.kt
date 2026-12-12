package com.homepanel.kiosk

import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Ce que l'accueil garde et calcule : réponses des calendriers, jours, rappels, pointes, pluie et compteurs. */
class HomeAnswersTest {
    private val zone = TimeZone.getDefault()
    @Before fun setUp() { I18n.apply("fr"); TimeZone.setDefault(TimeZone.getTimeZone("America/Toronto")) }
    @After fun restore() { I18n.apply("fr"); TimeZone.setDefault(zone) }

    private fun at(s: String) = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).parse(s)!!.time

    @Test fun daysAreCountedOnTheCalendar() {
        // Dimanche 8 mars 2026 : 23 heures. La collecte du lundi n'est ni « aujourd'hui » le dimanche, ni « demain » le samedi.
        assertEquals(1, HomeExtras.dayIndex(at("2026-03-09 00:00"), at("2026-03-08 00:00"))); assertEquals(2, HomeExtras.dayIndex(at("2026-03-09 00:00"), at("2026-03-07 00:00")))
        // Dimanche 1er novembre 2026 : 25 heures.
        assertEquals(1, HomeExtras.dayIndex(at("2026-11-02 00:00"), at("2026-11-01 00:00"))); assertEquals(0, HomeExtras.dayIndex(at("2026-11-01 23:30"), at("2026-11-01 00:00")))
        assertEquals(0, HomeExtras.dayIndex(at("2026-12-11 23:59"), at("2026-12-11 08:00"))); assertEquals(1, HomeExtras.dayIndex(at("2026-12-12 00:01"), at("2026-12-11 23:59"))); assertEquals(-1, HomeExtras.dayIndex(at("2026-12-10 12:00"), at("2026-12-11 00:00")))
    }

    @Test fun aCalendarThatDoesNotAnswerKeepsItsLastAnswer() {
        val a = HomeExtras.LastAnswers()
        assertNull(a.keep("k", null))
        assertEquals("[1]", a.keep("k", "[1]")); assertEquals("[1]", a.keep("k", null)); assertEquals("[1]", a.keep("k", "502 Bad Gateway"))
        // Un calendrier vide a répondu : il se vide vraiment. Un autre n'est pas touché.
        assertEquals("[]", a.keep("k", "[]")); assertEquals("[]", a.keep("k", null)); assertNull(a.keep("autre", null))
    }

    @Test fun aDeletedCalendarStopsAskingSoon() {
        val a = HomeExtras.LastAnswers()
        repeat(HomeExtras.LastAnswers.QUICK) { assertTrue("$it", a.retry("k", null as String?)) }
        assertFalse(a.retry("k", null as String?)); assertTrue(a.retry("autre", null as String?))
        // Une bonne réponse remet le compte à zéro.
        assertFalse(a.retry("k", "[]")); assertTrue(a.retry("k", false)); assertFalse(a.retry("k", true))
    }

    @Test fun anOldForecastLosesItsPastDays() {
        val days = JSONArray("""[{"datetime":"2026-12-10T12:00:00+00:00","t":1},{"datetime":"2026-12-11T12:00:00+00:00","t":2},{"datetime":"2026-12-12T12:00:00+00:00","t":3}]""")
        val left = HomeExtras.fromToday(days, "2026-12-11")!!
        assertEquals(listOf(2, 3), (0 until left.length()).map { left.getJSONObject(it).getInt("t") }); assertNull(HomeExtras.fromToday(null, "2026-12-11"))
    }

    @Test fun rainIsWrittenInItsUnit() {
        assertEquals("2,5 mm", HomeExtras.rainText(2.5, "mm")); assertEquals("2,5 mm", HomeExtras.rainText(2.5, "")); assertEquals("0,04 in", HomeExtras.rainText(0.04, "in"))
        I18n.apply("en"); assertEquals("0.40 in", HomeExtras.rainText(0.4, "in"))
    }

    @Test fun aPeakIsAnnouncedOnce() {
        val h = 3_600_000L; val now = at("2026-12-11 15:30")
        val soon = HomeExtras.Peak(now + h / 2, now + 4 * h); val later = HomeExtras.Peak(now + 10 * h, now + 12 * h); val past = HomeExtras.Peak(now - h, now + h)
        val all = listOf(later, soon, past)
        assertEquals(listOf(soon.start), HomeExtras.duePeaks(all, now, h, 0L).map { it.start })
        // L'écran a été reconstruit : la pointe déjà annoncée ne revient pas ; la suivante, oui.
        assertTrue(HomeExtras.duePeaks(all, now, h, soon.start).isEmpty())
        assertEquals(listOf(later.start), HomeExtras.duePeaks(all, now + 9 * h + 1, h, soon.start).map { it.start })
        // Une horloge partie trop loin ne fait pas taire les rappels pour toujours.
        assertEquals(1, HomeExtras.duePeaks(all, now, h, now + 300 * 24 * h).size)
    }

    @Test fun aDailyMeterStartsAgainAtMidnight() {
        val midnight = 100L
        fun today(vararg p: Pair<Long, Double>) = Energy.recent(p.map { Energy.Point(it.first, it.second) }, midnight)!!
        val daily = today(50L to 15.0, 90L to 18.0, 110L to 0.5, 120L to 12.0, 130L to 20.0); assertEquals(20.0, daily.value, 1e-9); assertTrue(daily.sinceMidnight)
        // Un compteur net redescend un peu quand la maison produit : ce n'est pas une remise à zéro.
        assertEquals(1.0, today(90L to 3159.0, 110L to 3158.5, 120L to 3158.0, 130L to 3160.0).value, 1e-9)
        assertEquals(0.0, today(90L to 3159.0, 110L to 3158.5, 120L to 3158.0, 130L to 3157.0).value, 1e-9)
    }

    private fun ev(title: String, s: String, allDay: Boolean = false, recurring: Boolean = false) = CalendarCard.Event(title, Date(at(s)), allDay, 0, recurring = recurring)
    private fun rem(title: String, s: String, at: Long, allDay: Boolean = false) = Reminders.Reminder(Reminders.keyOf(title, at(s)), title, at, at(s), allDay)
    private val winStart get() = at("2026-12-11 00:00")
    private val winEnd get() = at("2026-12-16 00:00")
    private fun moved(r: Reminders.Reminder, vararg e: CalendarCard.Event) = Reminders.moved(listOf(r), e.toList(), winStart, winEnd).single()

    @Test fun aReminderFollowsItsEvent() {
        // « 1 h avant » suit l'heure.
        val hour = rem("Dentiste", "2026-12-12 14:00", at("2026-12-12 13:00"))
        val m = moved(hour, ev("Dentiste", "2026-12-13 16:00")); assertEquals(at("2026-12-13 15:00"), m.at); assertEquals(at("2026-12-13 16:00"), m.eventStart); assertEquals(Reminders.keyOf("Dentiste", m.eventStart), m.key)
        // « La veille à 19 h » suit le jour et garde son heure.
        val eve = rem("Dentiste", "2026-12-12 14:00", at("2026-12-11 19:00")); assertEquals(at("2026-12-13 19:00"), moved(eve, ev("Dentiste", "2026-12-14 09:00")).at)
        val day = rem("Congé", "2026-12-12 00:00", at("2026-12-11 19:00"), allDay = true); assertEquals(at("2026-12-12 19:00"), moved(day, ev("Congé", "2026-12-13 00:00", allDay = true)).at)
    }

    @Test fun aReminderStaysWhenItIsNotSure() {
        val r = rem("Dentiste", "2026-12-12 14:00", at("2026-12-12 13:00"))
        assertSame(r, moved(r)) // annulé, ou calendrier décoché
        assertSame(r, moved(r, ev("Dentiste", "2026-12-12 14:00"), ev("Dentiste", "2026-12-13 14:00"))) // toujours à son heure
        assertSame(r, moved(r, ev("Dentiste", "2026-12-13 14:00"), ev("Dentiste", "2026-12-14 14:00"))) // lequel ?
        assertSame(r, moved(r, ev("Dentiste", "2026-12-13 14:00", recurring = true))); assertSame(r, moved(r, ev("Dentiste", "2026-12-13 00:00", allDay = true))); assertSame(r, moved(r, ev("Garderie", "2026-12-13 14:00")))
        // Hors de la période lue : on n'en sait rien.
        val far = rem("Dentiste", "2026-12-20 14:00", at("2026-12-20 13:00")); assertSame(far, moved(far, ev("Dentiste", "2026-12-13 14:00")))
    }

    @Test fun aReminderSaysWhenItsEventIsGone() {
        val r = rem("Dentiste", "2026-12-12 14:00", at("2026-12-12 13:00"))
        val iso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", java.util.Locale.US)
        fun json(title: String, s: String) = """{"summary":"$title","start":{"dateTime":"${iso.format(Date(at(s)))}"},"end":{"dateTime":"${iso.format(Date(at(s) + 3_600_000L))}"}}"""
        fun check(vararg a: String?) = Reminders.check(r, a.toList(), winStart, winEnd)
        val other = "[" + json("Garderie", "2026-12-12 14:00") + "]"
        // Toujours là, dans un des calendriers : rien à signaler.
        assertFalse(check(other, "[" + json("Dentiste", "2026-12-12 14:00") + "]").gone)
        // Tous ont répondu et aucun ne l'a : on le dit, et le rappel sonne quand même.
        val gone = check(other, "[]"); assertTrue(gone.gone); assertSame(r, gone.reminder)
        // Un calendrier muet, une réponse abîmée ou aucun calendrier : on ne sait pas, donc on n'affirme rien.
        assertFalse(check(other, null).gone); assertFalse(check("[]", "502 Bad Gateway").gone); assertFalse(check("[{").gone); assertFalse(check().gone)
        // Déplacé juste avant l'heure : le rappel suit, il n'est pas dit annulé.
        val moved = check("[" + json("Dentiste", "2026-12-12 16:00") + "]"); assertFalse(moved.gone); assertEquals(at("2026-12-12 15:00"), moved.reminder.at)
        // Une journée entière.
        val day = rem("Congé", "2026-12-12 00:00", at("2026-12-11 19:00"), allDay = true)
        assertFalse(Reminders.check(day, listOf("""[{"summary":"Congé","start":{"date":"2026-12-12"},"end":{"date":"2026-12-13"}}]"""), winStart, winEnd).gone)
        assertTrue(Reminders.check(day, listOf("[]"), winStart, winEnd).gone)
    }
}
