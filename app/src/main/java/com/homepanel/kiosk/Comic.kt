package com.homepanel.kiosk

import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date

/**
 * Bande dessinée : ce qui raconte la journée (titre de l'épisode, prochain épisode, « Flash spécial ! ») et les bruits
 * (toucher, changement d'état, arrivées, buts). Les règles sont ici, sans écran, pour être testées ; l'affichage suit.
 * Tous les effets sont courts : rien ne bouge en continu.
 */
object Comic {
    // ------------------------------------------------------------ titre de l'épisode

    /**
     * « LES ÉRABLES sous la neige ! » : le nom de la maison et ce que vit la maison en ce moment. Dans l'ordre : personne à
     * la maison, un match en cours, le temps qu'il fait, l'heure. Sans verbe, pour aller avec n'importe quel nom.
     */
    fun episode(house: String, away: Boolean, live: Boolean, condition: String, tempC: Double?, hour: Int, night: Boolean): String {
        val what = when {
            away -> "sans héros"
            live -> "devant le match !"
            condition in setOf("lightning", "lightning-rainy") -> "et l'orage !"
            condition == "pouring" -> "et le déluge !"
            condition in setOf("snowy", "snowy-rainy") -> "sous la neige !"
            condition == "hail" -> "et la grêle !"
            condition == "exceptional" -> "dans la tempête !"
            tempC != null && tempC <= -15 -> "contre le grand froid !"
            tempC != null && tempC >= 30 -> "et la canicule !"
            condition in setOf("windy", "windy-variant") -> "face au vent !"
            condition == "fog" -> "dans le brouillard !"
            condition == "rainy" -> "sous la pluie !"
            hour in 5..8 -> "au réveil !"
            hour in 9..10 -> "en pleine forme !"
            hour in 11..12 -> "à l'heure du lunch !"
            hour in 13..16 -> "en pleine action !"
            hour in 17..18 -> "à table !"
            hour in 19..21 -> if (night) "et la nuit tombante !" else "en pleine soirée !"
            else -> "jusqu'au bout de la nuit…"
        }
        return house + " " + tr(what)
    }

    /** Température de la météo en °C (elle peut être donnée en °F), ou null. */
    fun celsius(weather: EntityState?): Double? {
        val t = weather?.attrs?.dbl("temperature") ?: return null
        return if (weather.attrs.str("temperature_unit") == "°F") (t - 32) / 1.8 else t
    }

    /** Personne à la maison : toutes les présences choisies répondent, et toutes disent « absent ». */
    fun away(people: List<EntityState>): Boolean = people.isNotEmpty() && people.none { it.silent || HomeText.isHome(it) }

    /** Alarme armée : seulement alors la couverture dit « Surveillance activée ». */
    fun armed(states: Collection<EntityState>): Boolean = states.any { it.domain == "alarm_control_panel" && it.state.startsWith("armed") }

    // ------------------------------------------------------------ prochain épisode

    class Next(val what: String, val at: Long, val allDay: Boolean = false)

    /** Ce qui vient en premier : ni ce qui est déjà commencé, ni ce qui est à plus d'une semaine. */
    fun next(list: List<Next>, now: Long): Next? = list.filter { it.what.isNotBlank() && it.at > now && it.at - now < 7 * 86_400_000L }.minByOrNull { it.at }

    /** « aujourd'hui à 19:00 », « demain », « lundi à 8:30 ». */
    fun whenText(n: Next, now: Long): String {
        fun day(t: Long) = Calendar.getInstance().apply { timeInMillis = t; set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        val days = Math.round((day(n.at) - day(now)) / 86_400_000.0).toInt()
        val d = when (days) { 0 -> tr("aujourd'hui"); 1 -> tr("demain"); else -> SimpleDateFormat("EEEE", I18n.locale).format(Date(n.at)) }
        return if (n.allDay) d else d + (if (I18n.english) " at " else " à ") + SimpleDateFormat("HH:mm", I18n.locale).format(Date(n.at))
    }

    // ------------------------------------------------------------ « Flash spécial ! »

    /** Une porte compte comme oubliée après ce délai. */
    const val DOOR_MIN = 10
    /** Un colis annoncé il y a plus longtemps n'est plus une nouvelle. */
    private const val PARCEL_MS = 12 * 3_600_000L
    private val PARCEL = Regex("\\b(colis|package|parcel)\\b", RegexOption.IGNORE_CASE)

    /** Depuis combien de minutes la porte est ouverte (par tranches de 5), ou null si elle n'est pas oubliée. */
    fun forgotten(changed: Long, now: Long): Int? = if (changed <= 0L) null else ((now - changed) / 60_000L).toInt().takeIf { it >= DOOR_MIN }?.let { it / 5 * 5 }

    /** « Porte avant ouverte depuis 25 min ». */
    fun doorText(name: String, minutes: Int): String =
        name + " " + tr("ouverte depuis") + " " + if (minutes < 60) "$minutes min" else "${minutes / 60} h"

    /** La dernière notification non lue qui parle d'un colis, ou null. */
    fun parcel(unread: List<StoredNotice>, now: Long): StoredNotice? =
        unread.filter { now - it.time in 0..PARCEL_MS && ("📦" in it.raw || PARCEL.containsMatchIn(it.notice.title)) && it.notice.title.isNotBlank() }.maxByOrNull { it.time }

    // ------------------------------------------------------------ bruits

    /** Bruit d'une tuile touchée, selon l'appareil et ce qu'il va faire ; null : elle se tait (une serrure parle quand elle a bougé). */
    fun tapSound(domain: String, state: String?): String? = when (domain) {
        "light" -> if (state == "on") "CLIC !" else "TADAM !"
        "switch", "input_boolean", "automation" -> "TCHAK !"
        "fan" -> "FFFUIT !"
        "cover" -> "VRRRT !"
        "scene", "script" -> "ZOU !"
        "button", "input_button" -> "BIP !"
        else -> null
    }

    /** Bruit d'un appareil qui vient de passer de [before] à [now] ; null si rien à entendre, ou si l'un des deux est inconnu. */
    fun changeSound(domain: String, deviceClass: String, before: String, now: String): String? {
        if (before == now || isSilent(before) || isSilent(now)) return null
        return when (domain) {
            "lock" -> when (now) { "locked" -> "CLIC-CLAC !"; "unlocked" -> "CLIC !"; else -> null }
            "cover" -> when {
                now == "opening" || now == "closing" -> "VRRRR !"
                before == "opening" || before == "closing" -> null // déjà entendu au départ
                else -> "VRRRR !"
            }
            "vacuum" -> if (now == "docked") "OUF !" else null
            "binary_sensor" -> when (deviceClass) {
                "window" -> if (now == "on") "FLOUP !" else "CLONK !"
                "door", "garage_door", "opening", "gate" -> if (now == "off") "BLAM !" else null // l'ouverture a son CLAC ! géant
                else -> null
            }
            else -> null
        }
    }

    /** Appareils dont un changement mérite l'étoile « Nouveau ! » : ceux qu'on commande, pas les mesures qui bougent sans cesse. */
    fun newsworthy(domain: String, before: String, now: String): Boolean =
        before != now && !isSilent(before) && !isSilent(now) && domain in setOf("light", "switch", "input_boolean", "fan", "lock", "cover", "vacuum", "alarm_control_panel")

    /** Durée de l'étoile « Nouveau ! ». */
    const val NEW_MS = 5 * 60_000L

    /** « Léa arrive ! », « Léa et Hugo arrivent ! ». */
    fun arrivalText(names: List<String>): String = when {
        names.size <= 1 -> names.firstOrNull().orEmpty() + " " + tr("arrive !")
        else -> names.dropLast(1).joinToString(", ") + " " + tr("et") + " " + names.last() + " " + tr("arrivent !")
    }

    /**
     * Suit les allées et venues. Une arrivée ne compte que si l'absence a duré [minAway] : un capteur qui clignote
     * ou un redémarrage de Home Assistant n'annonce personne.
     */
    class Arrivals(private val minAway: Long = 5 * 60_000L) {
        private val home = HashMap<String, Boolean>()
        private val since = HashMap<String, Long>()
        /** Vrai si [id] vient d'arriver à l'instant [now]. */
        fun arrived(id: String, isHome: Boolean, now: Long): Boolean {
            val before = home.put(id, isHome)
            if (before == isHome) return false
            val left = since[id]
            if (!isHome) since[id] = now
            return isHome && before == false && left != null && now - left >= minAway
        }
    }

    /** Suit le pointage de l'équipe suivie : « BUT ! » quand elle marque, « VICTOIRE ! » quand elle gagne. */
    class Goals {
        private val last = HashMap<String, Pair<String, Int>>()
        fun check(e: EntityState): String? {
            if (e.silent) return null
            val score = e.attrs.str("team_score").toDoubleOrNull()?.toInt() ?: 0
            val before = last.put(e.id, e.state to score) ?: return null
            return when {
                e.state == "POST" && before.first == "IN" && Scores.won(e) -> "VICTOIRE !"
                e.state == "IN" && before.first == "IN" && score > before.second && Scores.goals(e) -> "BUT !"
                else -> null
            }
        }
    }
}

// ------------------------------------------------------------ affichage

/** Étoile dorée un court instant sur [anchor] (une tuile, ou les pastilles de l'en-tête) ; une seule à la fois. */
internal fun MainActivity.popSound(anchor: View, word: String) {
    if (!Skin.cover || dimmed) return
    val seen = android.graphics.Rect()
    if (!anchor.isAttachedToWindow || !anchor.getGlobalVisibleRect(seen) || seen.height() < anchor.height / 2) return
    val root = window.decorView as? FrameLayout ?: return
    root.findViewWithTag<View>("bd-pop")?.let { root.removeView(it) }
    val v = bangers(21f, 0xFF16181D.toInt(), tr(word)).apply {
        tag = "bd-pop"; background = Skin.burst(this@popSound); setPadding(dp(30), dp(18), dp(30), dp(18)); rotation = 6f; maxLines = 1
    }
    v.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
    val loc = IntArray(2); anchor.getLocationInWindow(loc)
    // Sur la droite de la tuile, à cheval sur son bord du haut : le nom reste lisible.
    val x = (loc[0] + anchor.width - v.measuredWidth + dp(14)).coerceIn(dp(4), maxOf(dp(4), root.width - v.measuredWidth - dp(4)))
    val y = (loc[1] - v.measuredHeight / 2).coerceAtLeast(dp(4))
    root.addView(v, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = x; topMargin = y })
    v.scaleX = 0.3f; v.scaleY = 0.3f; v.alpha = 0f
    v.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(160).setInterpolator(android.view.animation.OvershootInterpolator(2f)).withEndAction {
        v.animate().alpha(0f).setStartDelay(750).setDuration(220).withEndAction { root.removeView(v) }
    }
}

/** Une tuile a été touchée : son bruit, d'après l'état d'avant. */
internal fun MainActivity.onTileTouched(t: View, id: String, before: String?) {
    if (Skin.cover) Comic.tapSound(Present.domain(id), before)?.let { popSound(t, it) }
}

/** L'appareil [id] est passé de [before] à [now] : son bruit là où on le voit, et l'étoile « Nouveau ! » sur sa tuile. */
internal fun MainActivity.onDeviceChanged(e: EntityState, before: String) {
    val now = SystemClock.elapsedRealtime()
    val ours = now - (touchedAt[e.id] ?: -120_000L) < 60_000L
    if (!ours && Comic.newsworthy(e.domain, before, e.state)) newAt[e.id] = now
    if (!Skin.cover || dimmed) return
    val word = Comic.changeSound(e.domain, e.attrs.str("device_class"), before, e.state) ?: return
    // Un store qu'on vient de toucher a déjà fait son bruit.
    if (ours && e.domain == "cover") return
    if (now - (onoShown[word] ?: -60_000L) < 10_000L) return
    val tile = tiles[e.id].map { it.first }.firstOrNull { it.isAttachedToWindow }
    val here = roomIndex == MainActivity.HOME || cfg.rooms.getOrNull(roomIndex)?.find(e.id) != null
    val anchor = tile ?: chipsView.takeIf { here && it.isShown && it.height > 0 } ?: return
    onoShown[word] = now
    popSound(anchor, word)
}

/** Vrai tant que la tuile de [id] porte l'étoile « Nouveau ! ». */
internal fun MainActivity.isNew(id: String): Boolean = Skin.cover && newAt[id]?.let { SystemClock.elapsedRealtime() - it < Comic.NEW_MS } == true

/** Retire les étoiles échues (appelé toutes les dix secondes). */
internal fun MainActivity.expireNew() {
    val now = SystemClock.elapsedRealtime()
    val old = newAt.filterValues { now - it >= Comic.NEW_MS }.keys
    if (old.isEmpty()) return
    newAt.keys.removeAll(old)
    for (id in old) for ((t, _) in tiles[id]) t.fresh = false
}

/**
 * Note l'état de départ des appareils, des personnes et des matchs. Sans cela, quand l'écran se reconstruit alors que
 * Home Assistant est déjà chargé (style, langue, réglages), le premier changement de chacun passerait inaperçu.
 * [except] : ce qui vient de changer, et que l'appelant va traiter lui-même.
 */
internal fun MainActivity.watchHouse(except: Set<String> = emptySet()) {
    val st = app.ha.states; val up = SystemClock.elapsedRealtime(); val now = System.currentTimeMillis()
    val watched = wholeHouse().entities.map { it.id }.toSet()
    onoWatched = watched
    for (id in watched) if (id !in except) st[id]?.let { onoLast.putIfAbsent(id, it.state) }
    for (id in cfg.persons) if (id !in except) st[id]?.let { e ->
        if (!e.silent) arrivals.arrived(id, HomeText.isHome(e), if (e.changed > 0L) up - (now - e.changed).coerceAtLeast(0L) else up)
    }
    for (id in cfg.sportSensors) if (id !in except) st[id]?.let { goals.check(it) }
}

/** Arrivées et buts. Écran en veille : la nouvelle attend le réveil, cinq minutes au plus. */
internal fun MainActivity.checkStory(ids: Set<String>) {
    val st = app.ha.states; val now = SystemClock.elapsedRealtime()
    for (id in cfg.persons) if (id in ids) {
        val e = st[id] ?: continue
        if (!e.silent && arrivals.arrived(id, HomeText.isHome(e), now)) story += StoryBeat(HomeText.personName(e), true, now)
    }
    for (id in cfg.sportSensors) if (id in ids) st[id]?.let { goals.check(it) }?.let { story += StoryBeat(it, false, now) }
    tellStory()
}

internal class StoryBeat(val text: String, val arrival: Boolean, val at: Long)

internal fun MainActivity.tellStory() {
    val now = SystemClock.elapsedRealtime()
    story.removeAll { now - it.at > 5 * 60_000L }
    if (story.isEmpty() || dimmed) return
    if (!Skin.cover) { story.clear(); return }
    val names = story.filter { it.arrival }.map { it.text }.distinct()
    val word = story.lastOrNull { !it.arrival }?.text
    story.clear()
    if (names.isNotEmpty()) bigSound(tr("VROUM !"), Comic.arrivalText(names)) else if (word != null) bigSound(tr(word))
}

/** Le mot d'une onomatopée géante, avec [sub] en plus petit dessous. */
internal fun soundText(word: String, sub: String): CharSequence =
    if (sub.isEmpty()) word else SpannableString(word + "\n" + sub).apply { setSpan(RelativeSizeSpan(0.6f), word.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }

/** Alertes ajoutées au « Flash spécial ! » : une porte oubliée ouverte, un colis annoncé. */
internal fun MainActivity.flashExtras(): List<Present.Chip> {
    val now = System.currentTimeMillis(); val st = app.ha.states
    val out = ArrayList<Present.Chip>()
    val roomName = HashMap<String, String>()
    for (r in cfg.rooms) for (e in r.entities) roomName.putIfAbsent(e.id, r.name)
    val hidden = cfg.summaryHidden.toSet(); val on = cfg.alertOn.toSet(); val off = cfg.alertOff.toSet()
    // Les mêmes portes que les pastilles (sans les appareils écartés, ni les portes dites « normalement ouvertes »), plus le réfrigérateur.
    val counted = if ("door" in cfg.normalOn) emptySet() else Choices.counted(wholeHouse().entities, st, hidden, cfg.summaryShown.toSet()).map { it.id }.toSet()
    for (re in wholeHouse().entities) {
        val e = st[re.id] ?: continue
        if (e.state != "on" && e.state != "open" || re.id in hidden || Present.chipKind(re.id, e) != "door") continue
        val min = Comic.forgotten(e.changed, now) ?: continue
        val room = roomName[re.id].orEmpty(); val name = Present.displayName(re, e, room)
        // Les portes qui donnent dehors, comme les cartes « À voir maintenant », et celle du réfrigérateur.
        if (re.id in counted && HomeFlow.alerts(re.id, "door", room, name, on, off) || Choices.fridge(re.id, name)) out += Present.Chip(0, Comic.doorText(name, min), 2, "late", entity = re.id)
    }
    Comic.parcel(app.notices.unread, now)?.let { out += Present.Chip(0, (if ("📦" in it.notice.title) "" else "📦 ") + it.notice.title, 2, "parcel") }
    return out
}

/** « Dans le prochain épisode : … » : le premier événement à venir parmi l'agenda, les collectes, les matchs et les pointes. */
internal fun MainActivity.nextEpisode(): String {
    val now = System.currentTimeMillis()
    val list = ArrayList<Comic.Next>()
    if (cfg.shows("agenda")) events.orEmpty().mapTo(list) { Comic.Next(it.title, it.start.time, it.allDay) }
    val tomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    collectTomorrow.mapTo(list) { Comic.Next(it, tomorrow, true) }
    peaks.mapTo(list) { Comic.Next(tr("Pointe d'électricité"), it.start) }
    activeGames().filter { it.state == "PRE" }.mapTo(list) { Comic.Next(tr("Match") + " " + it.away.abbr + " – " + it.home.abbr, it.startsAt) }
    val n = Comic.next(list, now) ?: return ""
    return tr("Dans le prochain épisode :") + " " + n.what + " — " + Comic.whenText(n, now) + (if (I18n.english) "!" else " !")
}

internal fun MainActivity.updateNextEpisode() {
    val v = nextView ?: return
    val t = nextEpisode()
    if (v.text.toString() != t) v.text = t
    v.visibility = if (t.isEmpty()) View.GONE else View.VISIBLE
}

/** Tampon rouge penché (« Surveillance activée »). */
internal fun MainActivity.stamp(text: String): View = bangers(15f * Skin.textScale, 0xFFE0574A.toInt(), text).apply {
    background = android.graphics.drawable.GradientDrawable().apply { setStroke(dp(3), 0xFFE0574A.toInt()); cornerRadius = dpf(5) }
    setPadding(dp(10), dp(5), dp(12), dp(7)); rotation = -4f; maxLines = 1; gravity = Gravity.CENTER
}
