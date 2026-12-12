package com.homepanel.kiosk

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Rappels d'événements de l'agenda : « préviens-moi 15 minutes avant ». Gardés sur la tablette (ils survivent à un
 * redémarrage de l'app) ; à l'heure dite, une notification arrive dans le centre de notifications, avec un son.
 */
object Reminders {
    class Reminder(val key: String, val title: String, val at: Long, val eventStart: Long, val allDay: Boolean)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    /** Identifie un événement : son titre et son début (l'agenda de Home Assistant ne donne pas toujours d'identifiant). */
    fun keyOf(title: String, start: Long) = "$start|$title"

    fun all(ctx: Context): List<Reminder> = parse(prefs(ctx).getString("list", "[]") ?: "[]")

    fun parse(text: String): List<Reminder> {
        val arr = try { JSONArray(text) } catch (_: Exception) { return emptyList() }
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val at = o.optLong("at"); if (at <= 0) return@mapNotNull null
            Reminder(o.optString("key"), o.optString("title"), at, o.optLong("start"), o.optBoolean("allDay"))
        }
    }

    private fun save(ctx: Context, list: List<Reminder>) {
        val arr = JSONArray()
        for (r in list) arr.put(JSONObject().put("key", r.key).put("title", r.title).put("at", r.at).put("start", r.eventStart).put("allDay", r.allDay))
        prefs(ctx).edit().putString("list", arr.toString()).apply()
    }

    fun find(ctx: Context, key: String) = all(ctx).firstOrNull { it.key == key }

    /** Un seul rappel par événement : le nouveau remplace l'ancien. */
    fun set(ctx: Context, r: Reminder) = save(ctx, all(ctx).filter { it.key != r.key } + r)

    fun cancel(ctx: Context, key: String) = save(ctx, all(ctx).filter { it.key != key })

    /**
     * Rappels arrivés à échéance à [now] ; ils sont retirés de la liste. Un rappel dont l'événement est déjà
     * commencé depuis plus d'une heure (tablette éteinte entre-temps) est jeté sans être annoncé.
     */
    fun takeDue(ctx: Context, now: Long): List<Reminder> {
        val list = all(ctx)
        val due = list.filter { it.at <= now }
        if (due.isEmpty()) return emptyList()
        save(ctx, list - due.toSet())
        return due.filter { fresh(it, now) }
    }

    /**
     * Suit un événement déplacé dans l'agenda : sans ceci, son rappel sonnait à l'ancienne heure. [events] : tout ce que les
     * calendriers ont pour la période [from]–[to]. Un rappel n'est déplacé que si son événement a disparu de son heure et qu'un seul
     * autre porte le même titre ; un événement qui se répète est laissé tranquille (lequel serait le bon ?), et aucun rappel n'est
     * jamais effacé : un calendrier a pu être décoché.
     */
    fun moved(list: List<Reminder>, events: List<CalendarCard.Event>, from: Long, to: Long): List<Reminder> {
        val keys = events.mapTo(HashSet()) { keyOf(it.title, it.start.time) }
        return list.map { r ->
            if (r.key in keys || r.eventStart < from || r.eventStart >= to) return@map r
            val ev = events.filter { it.title == r.title }.distinctBy { it.start.time }.singleOrNull()?.takeIf { it.allDay == r.allDay && !it.recurring } ?: return@map r
            val start = ev.start.time; val key = keyOf(ev.title, start)
            if (list.any { it.key == key }) return@map r
            val lead = r.eventStart - r.at
            // « 15 min » ou « 1 h avant » suit l'heure ; « la veille à 19 h » suit le jour et garde son heure.
            val at = if (!r.allDay && lead <= 3_600_000L) start - lead
                else java.util.Calendar.getInstance().apply { timeInMillis = r.at; add(java.util.Calendar.DAY_OF_YEAR, HomeExtras.dayIndex(start, r.eventStart)) }.timeInMillis
            Reminder(key, r.title, at, start, r.allDay)
        }
    }

    /** Un rappel au moment de sonner, suivi si son événement a été déplacé ; [gone] : l'événement n'est plus à l'agenda. */
    class Check(val reminder: Reminder, val gone: Boolean)

    /**
     * Relit l'agenda juste avant d'annoncer [r]. [answers] : ce que répond chaque calendrier pour la période [from]–[to]. Un seul qui ne
     * répond pas, ou aucun calendrier choisi, et on ne sait rien : le rappel sonne comme d'habitude. Un événement disparu sonne aussi,
     * en le disant : mieux vaut un rappel de trop qu'un rendez-vous manqué.
     */
    fun check(r: Reminder, answers: List<String?>, from: Long, to: Long): Check {
        val events = ArrayList<CalendarCard.Event>()
        for (text in answers) {
            try { JSONArray(text ?: return Check(r, false)) } catch (_: Exception) { return Check(r, false) }
            parseEvents(text, 0, events)
        }
        if (answers.isEmpty() || events.any { keyOf(it.title, it.start.time) == r.key }) return Check(r, false)
        val after = moved(listOf(r), events, from, to).single()
        return Check(after, after.key == r.key)
    }

    /** Applique [moved] aux rappels gardés sur la tablette. */
    fun follow(ctx: Context, events: List<CalendarCard.Event>, from: Long, to: Long) {
        val list = all(ctx)
        if (list.isEmpty()) return
        val after = moved(list, events, from, to)
        if (after.map { it.key } != list.map { it.key }) save(ctx, after)
    }

    fun fresh(r: Reminder, now: Long) = if (r.allDay) now < r.eventStart + 86_400_000L else now < r.eventStart + 3_600_000L
}
