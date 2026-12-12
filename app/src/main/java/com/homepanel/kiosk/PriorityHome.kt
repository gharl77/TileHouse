package com.homepanel.kiosk

import android.graphics.Color
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Calendar

/**
 * Accueil « par priorité » (page de réglages : Accueil → Disposition de l'accueil) : au lieu d'un mur de pastilles toutes au
 * même niveau,
 *  - une zone « À voir maintenant » : au plus trois cartes, pour ce qui demande une action ou une vérification ;
 *  - des pastilles discrètes pour le reste (lumières allumées, stores, puissance…) ;
 *  - des cartes choisies et ordonnées pour chaque moment de la journée, certaines sous condition.
 * L'accueil classique reste le choix par défaut.
 */
object HomeFlow {
    const val MORNING = "morning"
    const val DAY = "day"
    const val EVENING = "evening"
    const val MAX_ATTENTION = 3
    /** Durée de l'aperçu d'un moment demandé depuis la page web. */
    const val PREVIEW_MS = 120_000L

    /** Les cartes de l'accueil, dans l'ordre où la page web les propose. */
    val CARDS = listOf("birthday", "notes", "weather", "agenda", "night", "favorites", "shortcuts", "previews", "cameras", "energy", "music", "news")
    /** Cartes ajoutées par l'utilisateur, autant qu'il en veut : une pièce, un appareil, une caméra (« room:salon », « entity:light.x »). */
    val ADDED = listOf("room:", "entity:", "camera:")
    fun isCard(id: String) = id in CARDS || ADDED.any { id.startsWith(it) && id.length > it.length }
    /** Version du réglage : avant la 2, « weather » voulait dire la météo et l'agenda ensemble ; depuis la 3, les moments sont une liste libre. */
    const val PLAN_VERSION = 3
    /** Les trois moments d'origine. */
    val MOMENTS = listOf(MORNING, DAY, EVENING)
    const val ALL_DAYS = "all"; const val WEEK = "week"; const val WEEKEND = "weekend"
    val DAYS = listOf(ALL_DAYS, WEEK, WEEKEND)
    const val MAX_MOMENTS = 12

    /**
     * Un moment de la journée : son nom (vide pour un moment d'origine, nommé par l'application), la minute où il commence,
     * ses jours ([DAYS]) et ses cartes, dans l'ordre (une carte absente est masquée).
     */
    class Moment(val id: String, val name: String, val start: Int, val days: String, val cards: List<String>) {
        fun on(weekend: Boolean) = days == ALL_DAYS || (days == WEEKEND) == weekend
    }


    /** Réglage de l'accueil par priorité : les moments, du plus tôt au plus tard. */
    class Plan(val moments: List<Moment>) {
        fun find(id: String) = moments.firstOrNull { it.id == id }
    }

    private val DEFAULT_FROM = mapOf(MORNING to 5, DAY to 10, EVENING to 19)
    private val DEFAULT_CARDS = mapOf(
        MORNING to listOf("birthday", "weather", "agenda", "notes", "previews", "favorites", "shortcuts", "cameras"),
        DAY to listOf("birthday", "notes", "weather", "agenda", "favorites", "shortcuts", "previews", "cameras"),
        EVENING to listOf("birthday", "night", "cameras", "notes", "favorites", "shortcuts", "weather", "agenda", "previews"))
    private fun plan(from: Map<String, Int>, cards: Map<String, List<String>>) = Plan(MOMENTS.map { Moment(it, "", from.getValue(it) * 60, ALL_DAYS, cards.getValue(it)) })
    val DEFAULT = plan(DEFAULT_FROM, DEFAULT_CARDS)

    private fun cardList(a: org.json.JSONArray?): List<String>? = a?.let { (0 until it.length()).map { i -> it.optString(i) }.filter { c -> isCard(c) }.distinct() }

    /**
     * Lit le réglage enregistré. Tolérant : un texte vide ou abîmé donne le réglage d'origine ; une carte inconnue ou en
     * double est ignorée. L'ancienne forme (matin, journée, soir, en heures) est encore lue : des heures qui ne se suivent
     * pas y reviennent à celles d'origine.
     */
    fun parsePlan(json: String): Plan {
        val o = try { org.json.JSONObject(json.ifBlank { "{}" }) } catch (_: Exception) { return DEFAULT }
        val list = o.optJSONArray("moments")
        if (list != null) {
            val seen = HashSet<String>()
            val moments = (0 until list.length()).mapNotNull { list.optJSONObject(it) }.mapNotNull { m ->
                val id = m.optString("id").filter { c -> c.isLetterOrDigit() || c == '_' || c == '-' }.take(24)
                if (id.isEmpty() || !seen.add(id)) return@mapNotNull null
                Moment(id, m.optString("name").trim().take(40), m.optInt("from", 0).coerceIn(0, 1439), m.optString("days").takeIf { it in DAYS } ?: ALL_DAYS,
                    cardList(m.optJSONArray("cards")) ?: emptyList())
            }.take(MAX_MOMENTS).sortedBy { it.start }
            return if (moments.isEmpty()) DEFAULT else Plan(moments)
        }
        val from = HashMap<String, Int>(); val cards = HashMap<String, List<String>>()
        val old = o.optInt("v", 1) < 2
        for (m in MOMENTS) {
            val part = o.optJSONObject(m)
            from[m] = part?.optInt("from", DEFAULT_FROM.getValue(m))?.coerceIn(0, 23) ?: DEFAULT_FROM.getValue(m)
            cards[m] = (cardList(part?.optJSONArray("cards")) ?: DEFAULT_CARDS.getValue(m))
                // Ancien réglage : l'agenda suivait la météo sans être nommé.
                .let { l -> if (old && part?.optJSONArray("cards") != null && "weather" in l && "agenda" !in l) l.flatMap { if (it == "weather") listOf(it, "agenda") else listOf(it) } else l }
        }
        val ordered = from.getValue(MORNING) < from.getValue(DAY) && from.getValue(DAY) < from.getValue(EVENING)
        return plan(if (ordered) from else DEFAULT_FROM, cards)
    }

    fun planJson(p: Plan): org.json.JSONObject = org.json.JSONObject().put("v", PLAN_VERSION).put("moments", org.json.JSONArray().also { a ->
        for (m in p.moments) a.put(org.json.JSONObject().put("id", m.id).put("name", m.name).put("from", m.start).put("days", m.days).put("cards", org.json.JSONArray(m.cards)))
    })

    /**
     * Le moment en cours à la minute [minutes] de la journée : le dernier commencé parmi ceux du jour ([weekend] : samedi ou
     * dimanche). Avant le premier de la journée, celui de la veille au soir continue ([weekendBefore] : la veille était-elle
     * un jour de fin de semaine ?). Un moment hors de ses jours est ignoré : le précédent continue.
     */
    fun moment(minutes: Int, weekend: Boolean, plan: Plan = DEFAULT, weekendBefore: Boolean = weekend): String {
        val today = plan.moments.filter { it.on(weekend) }
        today.lastOrNull { it.start <= minutes }?.let { return it.id }
        return (plan.moments.filter { it.on(weekendBefore) }.lastOrNull() ?: today.lastOrNull() ?: plan.moments.last()).id
    }

    /** Le moment en cours à l'instant [now]. */
    fun momentAt(now: java.util.Calendar, plan: Plan): String {
        fun weekend(c: java.util.Calendar) = c.get(java.util.Calendar.DAY_OF_WEEK).let { it == java.util.Calendar.SATURDAY || it == java.util.Calendar.SUNDAY }
        val before = (now.clone() as java.util.Calendar).apply { add(java.util.Calendar.DAY_OF_YEAR, -1) }
        return moment(now.get(java.util.Calendar.HOUR_OF_DAY) * 60 + now.get(java.util.Calendar.MINUTE), weekend(now), plan, weekend(before))
    }

    /** Cartes du moment, dans l'ordre ; [fixed] garde toujours celles de la journée (ou du premier moment, si « Journée » a été retiré). */
    fun order(moment: String, fixed: Boolean, plan: Plan = DEFAULT): List<String> =
        ((if (fixed) plan.find(DAY) ?: plan.moments.first() else plan.find(moment)) ?: plan.moments.first()).cards

    // --- Cartes sous condition : {"cameras":{"when":"motion"}} ; sans « when », la carte s'affiche toujours.
    /** Conditions offertes pour chaque carte, dans l'ordre de la page web. */
    fun conditions(card: String): List<String> = when {
        card == "cameras" || card.startsWith("camera:") -> listOf("motion", "bell")
        card == "agenda" -> listOf("events")
        card == "night" -> listOf("todo")
        card == "energy" -> listOf("peak", "power")
        card == "weather" -> listOf("alert")
        card.startsWith("room:") -> listOf("light", "presence")
        else -> emptyList()
    }

    /** La condition choisie pour [card], si elle est de celles qu'on lui offre ; "" = toujours. */
    fun condition(card: String, opts: Options): String = opts.str(card, "when").takeIf { it in conditions(card) }.orEmpty()

    /** Un événement (mouvement, sonnerie) compte encore [minutes] minutes après s'être produit en [at]. */
    fun recent(at: Long, now: Long, minutes: Int = 5) = at > 0 && now - at < minutes * 60_000L

    private fun plainText(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
    private val OUTSIDE = listOf("entree", "entry", "entrance", "hall", "foyer", "vestibule", "porch", "garage", "exterieur", "outside", "outdoor", "patio",
        "jardin", "garden", "cour", "yard", "balcon", "balcony", "terrasse", "terrace", "cabanon", "shed", "front", "back", "avant", "arriere")
    private val APPLIANCE = listOf("refrigerateur", "frigo", "fridge", "congelateur", "freezer", "four", "oven", "laveuse", "secheuse", "washer", "dryer",
        "lave-vaisselle", "dishwasher", "armoire", "cabinet", "placard", "closet", "garde-robe", "tiroir", "drawer", "micro")

    /**
     * Sans choix de l'utilisateur, une ouverture alerte-t-elle ? Une fenêtre, oui. Une porte, seulement si sa pièce ou son
     * nom dit qu'elle donne sur l'extérieur (entrée, garage, patio…) ; jamais celle d'un électroménager ou d'un placard.
     * Une porte de salle de bain ou de chambre ouverte n'est pas une alerte.
     */
    fun alertByDefault(kind: String, room: String, name: String): Boolean {
        val n = plainText(name); val r = plainText(room)
        if (APPLIANCE.any { it in n }) return false
        if (kind == "window") return true
        return OUTSIDE.any { w -> Regex("\\b" + w + "\\b").containsMatchIn("$r $n") }
    }

    /** L'ouverture [id] alerte-t-elle ? Le choix de l'utilisateur ([on], [off]) l'emporte sur la règle d'origine. */
    fun alerts(id: String, kind: String, room: String, name: String, on: Collection<String>, off: Collection<String>) =
        if (id in on) true else if (id in off) false else id.startsWith("cover.") || alertByDefault(kind, room, name)

    /**
     * Une porte ou une fenêtre ouverte mérite-t-elle une carte ? Oui si elle l'est depuis au moins [delayMinutes] ;
     * un moment de changement inconnu ([changed] = 0, en mode démo) compte comme ancien.
     */
    fun overdue(changed: Long, now: Long, delayMinutes: Int) = changed <= 0L || now - changed >= delayMinutes * 60_000L

    /** « depuis 40 min », « depuis 2 h » ; "" pour moins d'une minute ou un moment inconnu. */
    fun since(changed: Long, now: Long): String {
        val min = if (changed <= 0L) 0 else (now - changed) / 60_000L
        return when {
            min < 1 -> ""
            min < 60 -> tr("depuis") + " $min min"
            min < 48 * 60 -> tr("depuis") + " " + (min / 60) + " h"
            else -> tr("depuis") + " " + (min / 1440) + " " + tr("jours")
        }
    }

    // --- Ce qui mérite « À voir maintenant » : un niveau et un délai par type de pastille.
    const val RED = "red"; const val AMBER = "amber"; const val INFO = "info"; const val HIDDEN = "hidden"
    val LEVELS = listOf(RED, AMBER, INFO, HIDDEN)
    /** Types réglables, dans l'ordre de la page web. */
    val KINDS = listOf("smoke", "lock", "door", "window", "light", "cover", "battery", "offline", "wear", "peak", "wx", "collect", "energy")
    /** Types dont la pastille n'est pas une alerte en soi : présents, ils comptent quand même si on les monte en carte. */
    private val QUIET = setOf("cover", "collect", "energy")
    /** Types qu'un délai n'a pas de sens de retarder : la fumée ne se fait jamais attendre, une collecte et une puissance sont toujours là. */
    val NO_DELAY = setOf("smoke", "collect", "energy")

    /** La pastille [c] peut-elle devenir une carte ? Une alerte, ou un type calme que l'on a choisi de monter. */
    fun active(c: Present.Chip) = c.level >= 1 || c.kind in QUIET

    /** [level] : où le type s'affiche ; [delay] : minutes à attendre avant qu'il devienne une carte. */
    data class Rule(val level: String, val delay: Int)

    /** Règle d'origine : le comportement d'avant ce réglage. [openDelay] : le délai des portes et fenêtres. */
    fun defaultRule(kind: String, openDelay: Int = 5): Rule = when (kind) {
        "smoke" -> Rule(RED, 0)
        "door", "window" -> Rule(AMBER, openDelay)
        "light", "cover", "collect", "energy" -> Rule(INFO, 0)
        else -> Rule(AMBER, 0)
    }

    /** Règles en vigueur pour tous les [KINDS] : celles de l'utilisateur ([json]), sinon celles d'origine. Tolérant aux valeurs abîmées. */
    fun parseRules(json: String, openDelay: Int = 5): Map<String, Rule> {
        val o = try { org.json.JSONObject(json.ifBlank { "{}" }) } catch (_: Exception) { org.json.JSONObject() }
        return KINDS.associateWith { k ->
            val d = defaultRule(k, openDelay); val r = o.optJSONObject(k)
            if (r == null) d else Rule(r.optString("level").takeIf { it in LEVELS } ?: d.level, if (k in NO_DELAY) 0 else r.optInt("delay", d.delay).coerceIn(0, 1440))
        }
    }

    fun rulesJson(rules: Map<String, Rule>): org.json.JSONObject = org.json.JSONObject().also { o ->
        for (k in KINDS) rules[k]?.let { o.put(k, org.json.JSONObject().put("level", it.level).put("delay", it.delay)) }
    }

    /**
     * Action offerte directement sur une carte « À voir maintenant » : « lock » (verrouiller) ou « off » (éteindre), sinon null.
     * Jamais de déverrouillage ; rien non plus quand l'état normal du type est inversé ([flipped]) : la carte signale alors
     * des lumières éteintes, qu'on ne rallume pas d'office.
     */
    fun cardAction(kind: String, flipped: Boolean): String? = when { flipped -> null; kind == "lock" -> "lock"; kind == "light" -> "off"; else -> null }

    /** La pastille [c] dit-elle qu'un détecteur de fumée ou de fuite ne répond pas ? (En alerte, elle est au niveau 2.) */
    fun silentDetector(c: Present.Chip) = (c.kind == "smoke" || c.kind == "leak") && c.level == 1

    /** Une pastille montée en carte : [red] pour une alerte rouge. */
    class Card(val chip: Present.Chip, val red: Boolean)
    class Placed(val cards: List<Card>, val info: List<Present.Chip>)

    /**
     * Range chaque pastille : carte « À voir maintenant », pastille discrète, ou rien. [ready] dit si le type a attendu
     * son délai (minutes). Un type sans règle (pastille personnalisée, appareil suivi) garde son niveau propre.
     * Une pastille grave en soi (serrure bloquée, pointe en cours) reste rouge même réglée sur « ambre ».
     */
    fun place(chips: List<Present.Chip>, rules: Map<String, Rule>, ready: (Present.Chip, Int) -> Boolean): Placed {
        val cards = ArrayList<Card>(); val info = ArrayList<Present.Chip>()
        for (c in chips) {
            val r = rules[c.kind] ?: Rule(if (c.level >= 1) AMBER else INFO, 0)
            when {
                r.level == HIDDEN -> Unit
                // « Aucune fumée » n'apprend rien : la fumée ne compte que détectée, et c'est alors une alerte.
                c.kind == "smoke" && c.level < 1 -> Unit
                // Un détecteur qui ne répond plus se signale, mais sans la carte rouge de la fumée : ce n'est pas une alerte.
                silentDetector(c) -> info.add(c)
                r.level == INFO || !active(c) || !ready(c, r.delay) -> info.add(c)
                else -> cards.add(Card(c, r.level == RED || c.level >= 2))
            }
        }
        fun rank(k: String) = RANK.indexOf(k).let { i -> if (i < 0) RANK.size else i }
        return Placed(cards.sortedWith(compareByDescending<Card> { it.red }.thenBy { rank(it.chip.kind) }), info)
    }

    // --- Options des cartes : {"agenda":{"days":2},"room:salon":{"hide":["cover"]}}
    class Options(json: String) {
        private val o = try { org.json.JSONObject(json.ifBlank { "{}" }) } catch (_: Exception) { org.json.JSONObject() }
        fun int(card: String, key: String, def: Int) = o.optJSONObject(card)?.optInt(key, def) ?: def
        fun bool(card: String, key: String, def: Boolean) = o.optJSONObject(card)?.optBoolean(key, def) ?: def
        fun str(card: String, key: String): String = o.optJSONObject(card)?.optString(key).orEmpty()
        fun list(card: String, key: String): List<String> = o.optJSONObject(card)?.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
    }

    /** Un titre de la carte « Actualités » : [source] est le nom du flux d'où il vient. */
    class Headline(val source: String, val title: String, val summary: String, val date: Long, val image: String? = null)

    /**
     * Les [count] titres les plus récents, tous flux confondus. Sans date, un titre garde sa place dans son flux
     * et passe après les titres datés. Un même titre repris par deux flux n'apparaît qu'une fois.
     */
    fun headlines(feeds: List<Pair<String, List<Headline>>>, count: Int): List<Headline> =
        feeds.flatMap { it.second }.distinctBy { it.title.trim().lowercase() }.sortedByDescending { it.date }.take(count.coerceIn(1, 20))

    /** Disposition des nouvelles : nombre de colonnes et taille des images (dp). */
    data class NewsLook(val columns: Int, val imageW: Int, val imageH: Int)

    /** Pour une carte dont le contenu fait [width] dp : deux colonnes s'il y a la place, et des images plus petites dans une tuile étroite. */
    fun newsLook(width: Int): NewsLook {
        val columns = if (width >= 760) 2 else 1
        val tile = (width - 12 * (columns - 1)) / columns
        return if (tile >= 440) NewsLook(columns, 164, 110) else NewsLook(columns, 112, 84)
    }

    /** Largeur d'une carte : « half » la moitié, « third » le tiers, sinon toute la largeur. */
    fun width(size: String): Float = when (size) { "half" -> 0.5f; "third" -> 1f / 3f; else -> 1f }

    /**
     * Range les cartes en rangées d'après leur largeur ([widths], de 0 à 1) : une carte pleine largeur est seule ;
     * les autres se suivent sur une rangée tant qu'il reste de la place. Retourne les rangs des cartes de chaque rangée.
     */
    fun rows(widths: List<Float>): List<List<Int>> {
        val out = ArrayList<MutableList<Int>>(); var used = 2f
        widths.forEachIndexed { i, w ->
            if (w >= 1f || used + w > 1.001f) { out.add(arrayListOf(i)); used = w } else { out.last().add(i); used += w }
        }
        return out
    }

    /**
     * Parts de largeur des cartes d'une rangée : la dernière s'étire pour combler ce qui reste (un tiers suivi d'une
     * moitié ne laisse pas de vide). Une rangée déjà pleine ne change pas.
     */
    fun fill(widths: List<Float>): List<Float> {
        val rest = 1f - widths.sum()
        return if (widths.isEmpty() || rest <= 0.001f) widths else widths.dropLast(1) + (widths.last() + rest)
    }

    /**
     * Ce qui va bien, pour la ligne « Tout est en ordre » : seulement des faits vérifiés, et seulement pour ce que la maison
     * possède ([kinds] : ses types d'appareils). Une serrure ou un capteur muet empêche d'affirmer quoi que ce soit de son type.
     */
    fun allClear(kinds: Set<String>, n: HomeCare.Night): List<String> = listOfNotNull(
        if ("lock" in kinds && n.locked) tr("Serrures verrouillées") else null,
        if (("door" in kinds || "window" in kinds) && n.closed) tr("Portes et fenêtres fermées") else null,
        if ("light" in kinds && n.lights.isEmpty()) tr("Lumières éteintes") else null)

    /** Groupes d'appareils d'une carte de pièce, que l'on peut masquer un à un. */
    val ROOM_GROUPS = listOf("light", "switch", "climate", "cover", "lock", "other")
    fun roomGroup(domain: String) = when (domain) {
        "light" -> "light"; "switch", "input_boolean" -> "switch"; "climate", "fan", "humidifier" -> "climate"; "cover" -> "cover"; "lock" -> "lock"; else -> "other"
    }

    /** Les événements des [days] prochains jours (1 = aujourd'hui seulement ; 0 = tous), d'après leur début. */
    fun <T> within(events: List<T>, days: Int, now: Long, start: (T) -> Long): List<T> {
        if (days <= 0) return events
        val end = java.util.Calendar.getInstance().apply { timeInMillis = now; set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0); add(java.util.Calendar.DAY_OF_YEAR, days) }.timeInMillis
        return events.filter { start(it) < end }
    }

    /** Ordre d'importance des pastilles de même niveau : la sécurité d'abord. */
    private val RANK = listOf("smoke", "leak", "lock", "door", "window", "peak", "wx", "battery", "offline", "wear", "custom")

    /** « Salon, Cuisine, Bureau et 3 autres pièces ». */
    fun rooms(names: List<String>): String = when {
        names.size <= 3 -> names.joinToString(", ")
        else -> names.take(3).joinToString(", ") + " " + tr("et") + " " + Present.plural(names.size - 3, tr("1 autre pièce"), tr("autres pièces"))
    }
}

/** Ce que la maison permet : pourquoi une carte n'aurait rien à montrer, ou une condition ne serait jamais remplie. */
object HomeCards {
    private val PRESENCE = setOf("motion", "occupancy", "presence")
    fun isPresence(e: EntityState?) = e != null && e.domain == "binary_sensor" && e.attrs.str("device_class") in PRESENCE
    private fun senses(rooms: List<Room>, states: Map<String, EntityState>) = rooms.any { r -> r.entities.any { isPresence(states[it.id]) } }

    /** Les pièces où se trouvent les caméras de la carte [card]. */
    fun cameraRooms(cfg: ConfigStore, card: String): List<Room> =
        (if (card == "cameras") cfg.homeCameras else listOf(card.removePrefix("camera:"))).let { cams -> cfg.rooms.filter { r -> cams.any { r.find(it) != null } } }

    /** Le capteur de puissance qui sert de référence (le premier choisi), ou null. */
    fun power(cfg: ConfigStore, states: Map<String, EntityState>): EntityState? =
        cfg.energySensors.asSequence().mapNotNull { states[it] }.firstOrNull { it.attrs.str("device_class") == "power" }

    /** Ce qui manque pour que la condition [cond] de la carte [card] puisse être remplie ; "" si rien ne manque. */
    fun missing(cfg: ConfigStore, states: Map<String, EntityState>, card: String, cond: String, bell: Boolean): String {
        val room = cfg.rooms.firstOrNull { it.id == card.removePrefix("room:") }
        return when (cond) {
            "motion" -> cameraRooms(cfg, card).let { r -> if (r.isEmpty()) tr("aucune caméra choisie") else if (senses(r, states)) "" else tr("aucun capteur de mouvement dans la pièce de la caméra") }
            "bell" -> if (bell) "" else tr("aucune sonnette")
            "events" -> if (cfg.calendars.isEmpty()) tr("aucun calendrier choisi") else ""
            "peak" -> if (cfg.peakCalendar.isEmpty()) tr("aucun calendrier de pointes") else ""
            "power" -> if (power(cfg, states) == null) tr("aucun capteur de puissance") else ""
            "alert" -> if (cfg.weatherAlerts.isEmpty()) tr("aucun capteur d'alerte météo") else ""
            "light" -> if (room != null && room.entities.none { Present.domain(it.id) == "light" }) tr("aucune lumière dans cette pièce") else ""
            "presence" -> if (room != null && !senses(listOf(room), states)) tr("aucun capteur de mouvement ou de présence dans cette pièce") else ""
            else -> ""
        }
    }

    /** Section de « Sections affichées » dont dépend une carte. */
    private val SECTION = mapOf("birthday" to "birthdays", "notes" to "notes", "weather" to "weather", "agenda" to "agenda", "favorites" to "favorites",
        "shortcuts" to "shortcuts", "previews" to "previews", "cameras" to "cameras", "energy" to "energy")

    /** Pourquoi la carte [card] n'aurait rien à montrer en ce moment ; "" si elle a de quoi. */
    fun empty(cfg: ConfigStore, card: String): String = when {
        SECTION[card]?.let { !cfg.shows(it) } == true -> tr("masquée dans Sections affichées")
        card in setOf("favorites", "previews", "cameras") && !cfg.sideNav -> tr("seulement avec les pièces à gauche de l'écran")
        card == "weather" && cfg.weatherEntity.isEmpty() -> tr("aucune entité météo")
        card == "agenda" && cfg.calendars.isEmpty() -> tr("aucun calendrier choisi")
        card == "favorites" && cfg.homeFavorites.isEmpty() -> tr("aucun favori choisi")
        card == "cameras" && cfg.homeCameras.isEmpty() -> tr("aucune caméra choisie")
        card == "shortcuts" && Shortcuts.forHome(cfg).isEmpty() -> tr("aucun raccourci sur l'accueil")
        card == "energy" && cfg.energySensors.isEmpty() -> tr("aucun capteur d'électricité")
        card == "news" && (0 until cfg.morningSources.length()).none { i -> cfg.morningSources.optJSONObject(i)?.let { HomeExtras.isFeed(it) } == true } -> tr("aucun flux de nouvelles")
        else -> ""
    }
}

/** L'accueil par priorité est-il celui qui s'affiche ? */
internal val MainActivity.priorityHome get() = cfg.homeStyle == "priority"

internal fun MainActivity.showPriorityHome() {
    clearContent()
    backBtn.visibility = View.GONE
    subtitleView.visibility = View.VISIBLE
    addCover()
    // Zone « À voir maintenant » et pastilles discrètes : remplies par updateHomeHeader, à chaque changement d'état.
    attentionBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also { content.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }
    infoLine = FlowLayout(this).apply { maxRows = 2 }.also { content.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12); bottomMargin = dp(8) }) }
    updateHomeHeader()

    val plan = HomeFlow.parsePlan(cfg.homePlan)
    // Aperçu demandé depuis la page web : un moment choisi, pendant deux minutes, quelle que soit l'heure.
    val previewing = previewMoment.isNotEmpty() && SystemClock.uptimeMillis() < previewUntil
    shownMoment = if (previewing && plan.find(previewMoment) != null) previewMoment else HomeFlow.momentAt(Calendar.getInstance(), plan)
    if (previewing) content.addView(label(14f, Skin.onPrimary, true, tr("Aperçu") + " · " + momentName(plan.find(shownMoment))).apply {
        background = roundRect(Skin.accent, dpf(16)); setPadding(dp(14), dp(6), dp(14), dp(6))
    }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { bottomMargin = dp(4) })
    val opts = HomeFlow.Options(cfg.homeCardOptions)
    val order = HomeFlow.order(shownMoment, cfg.homeFixedOrder && !previewing, plan)
    // Chaque carte devient une « unité » : sa clé (pour sa taille) et ce qui la dessine.
    val units = ArrayList<Pair<String, () -> Unit>>()
    var i = 0
    while (i < order.size) {
        val part = order[i]; val next = order.getOrNull(i + 1)
        // Pleine largeur et sans condition : seules ces cartes-là peuvent former la paire météo et agenda d'autrefois.
        fun full(k: String) = HomeFlow.width(opts.str(k, "size")) >= 1f && HomeFlow.condition(k, opts).isEmpty()
        // Les cartes ajoutées qui se suivent partagent une grille : trois appareils de suite font une rangée de tuiles.
        fun run(prefix: String): List<String> = order.drop(i).takeWhile { it.startsWith(prefix) }.map { it.removePrefix(prefix) }
        when {
            // Météo et agenda voisins dans la liste, tous deux en pleine largeur : côte à côte, comme avant.
            ((part == "weather" && next == "agenda") || (part == "agenda" && next == "weather")) && full("weather") && full("agenda") -> { units.add("" to { addWeatherAgenda(true, true, opts) }); i++ }
            part == "weather" -> units.add(part to { addWeatherAgenda(true, false, opts) })
            part == "agenda" -> units.add(part to { addWeatherAgenda(false, true, opts) })
            part == "birthday" -> units.add(part to { addBirthdayBanner() })
            part == "notes" -> units.add(part to { addFamilyNotes() })
            part == "night" -> units.add(part to { addNightCard(opts) })
            // Favoris, aperçus et caméras de l'accueil appartiennent à la navigation latérale, comme dans l'accueil classique.
            part == "favorites" -> if (cfg.sideNav) units.add(part to { addHomeFavorites() })
            part == "shortcuts" -> units.add(part to { addShortcuts(Shortcuts.forHome(cfg), dp(14)) })
            part == "previews" -> if (cfg.sideNav) units.add(part to { addHomePreviews() })
            part == "cameras" -> if (cfg.sideNav) units.add(part to { addHomeCameras() })
            part == "energy" -> units.add(part to { addEnergyCard(opts) })
            part == "music" -> units.add(part to { addMusicCard(opts) })
            part == "news" -> units.add(part to { addNewsCard(opts) })
            part.startsWith("room:") -> units.add(part to { addRoomCard(part.removePrefix("room:"), opts.list(part, "hide").toSet()) })
            part.startsWith("entity:") -> run("entity:").let { ids -> units.add(part to { addEntityCards(ids) }); i += ids.size - 1 }
            part.startsWith("camera:") -> run("camera:").let { ids -> units.add(part to { addCameraCards(ids) }); i += ids.size - 1 }
        }
        i++
    }
    // Taille des cartes : les cartes en demi-largeur ou en tiers qui se suivent partagent une rangée.
    val widths = units.map { HomeFlow.width(opts.str(it.first, "size")) }
    // Cartes sous condition : chacune vit dans un cadre que l'on montre ou masque selon l'état de la maison.
    val conds = units.map { HomeFlow.condition(it.first, opts) }
    val main = content
    for (row in HomeFlow.rows(widths)) {
        if (row.size == 1) {
            val idx = row[0]
            if (conds[idx].isEmpty()) { units[idx].second(); continue }
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            main.addView(box, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            content = box
            try { units[idx].second() } finally { content = main }
            priorityLayout.add { showCard(box, cardShown(units[idx].first, conds[idx])) }
            continue
        }
        // Pas de largeur totale imposée : une colonne masquée (rien ne joue) laisse sa place à ses voisines.
        val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        main.addView(line, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val shares = HomeFlow.fill(row.map { widths[it] })
        val cols = ArrayList<LinearLayout>()
        row.forEachIndexed { k, idx ->
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            cols.add(col)
            line.addView(col, LinearLayout.LayoutParams(0, MATCH_PARENT, shares[k]))
            // La carte se dessine dans sa colonne plutôt que dans la page.
            content = col
            try { units[idx].second() } finally { content = main }
            // Même marge en haut pour toutes les colonnes : les cartes d'une rangée partent de la même ligne.
            (col.getChildAt(0)?.layoutParams as? LinearLayout.LayoutParams)?.topMargin = dp(10)
            // Une carte seule dans sa colonne prend la hauteur de la rangée : les voisines s'alignent.
            if (col.childCount == 1) col.getChildAt(0).let { v -> (v.layoutParams as LinearLayout.LayoutParams).apply { height = 0; weight = 1f }; v.requestLayout() }
        }
        // Une colonne vide (pas d'anniversaire, rien ne joue) ou dont la condition n'est pas remplie disparaît : ses voisines
        // prennent sa place, et la première visible touche le bord.
        priorityLayout.add {
            row.forEachIndexed { k, idx -> showCard(cols[k], cardShown(units[idx].first, conds[idx]) && (0 until cols[k].childCount).any { cols[k].getChildAt(it).visibility != View.GONE }) }
            var first = true
            for (c in cols) if (c.visibility != View.GONE) {
                val gap = if (first) 0 else dp(12); first = false
                val lp = c.layoutParams as LinearLayout.LayoutParams
                if (lp.marginStart != gap) { lp.marginStart = gap; c.layoutParams = lp }
            }
        }
    }
    refreshPriorityCards()
    updateRail()
    if (!cfg.sideNav) addFloorSections()
    if (System.currentTimeMillis() - homeDataAt > 10 * 60_000L) loadHomeData()
}

/**
 * Remplit la zone « À voir maintenant » et les pastilles discrètes à partir des pastilles de la maison.
 * [make] fabrique la pastille d'origine : son toucher (ouvrir la liste, le détail…) est repris tel quel.
 */
internal fun MainActivity.updatePriorityHeader(chips: List<Present.Chip>, make: (Present.Chip, () -> Unit) -> View) {
    val box = attentionBox ?: return
    // Une porte ou une fenêtre ouverte depuis peu (le réfrigérateur qu'on vient d'ouvrir) reste de l'information :
    // elle ne devient une carte qu'après le délai choisi, et la carte ne compte que celles qui l'ont dépassé.
    val nowMs = System.currentTimeMillis()
    val night = HomeCare.night(homeRoom(), app.ha.states)
    val roomName = HashMap<String, String>()
    for (r in cfg.rooms) for (e in r.entities) roomName.putIfAbsent(e.id, r.name)
    val alertOn = cfg.alertOn.toSet(); val alertOff = cfg.alertOff.toSet()
    // Seules les ouvertures qui alertent (portes donnant sur l'extérieur, fenêtres, ou celles choisies) font une carte.
    val rules = HomeFlow.parseRules(cfg.attentionRules, cfg.attentionDelay)
    fun late(kind: String) = night.openings.filter {
        val e = app.ha.states[it.id]
        Present.chipKind(it.id, e) == kind && HomeFlow.alerts(it.id, kind, roomName[it.id].orEmpty(), it.name ?: e?.name.orEmpty(), alertOn, alertOff) &&
            HomeFlow.overdue(e?.changed ?: 0L, nowMs, rules.getValue(kind).delay)
    }
    val lateDoors = late("door"); val lateWindows = late("window")
    // Types dont l'état normal est « allumé / ouvert » (réglage commun à toutes les pastilles) : leur pastille signale
    // ce qui est éteint ou fermé ; on garde ces appareils pour le détail des cartes et leur délai.
    val inverted = cfg.normalOn.filter { it in Present.NORMAL_KINDS }
    val resting = inverted.associateWith { kind ->
        homeRoom().entities.filter { Present.chipKind(it.id, app.ha.states[it.id]) == kind && Present.atRest(kind, app.ha.states[it.id]) }
    }
    // Depuis quand chaque type d'alerte est présent : sert au délai des types qui n'ont pas d'appareil daté (piles, hors ligne…).
    val present = chips.filter { HomeFlow.active(it) }.map { it.kind }.toSet()
    prioritySeen.keys.retainAll(present); for (k in present) if (k !in prioritySeen) prioritySeen[k] = nowMs
    fun waited(list: List<RoomEntity>, delay: Int) = list.any { HomeFlow.overdue(app.ha.states[it.id]?.changed ?: 0L, nowMs, delay) }
    val placed = HomeFlow.place(chips, rules) { c, delay ->
        when {
            c.kind in inverted -> delay == 0 || waited(resting.getValue(c.kind), delay)
            c.kind == "door" -> lateDoors.isNotEmpty()
            c.kind == "window" -> lateWindows.isNotEmpty()
            delay == 0 -> true
            c.kind == "lock" && night.locks.isNotEmpty() -> waited(night.locks, delay)
            c.kind == "light" && night.lights.isNotEmpty() -> waited(night.lights, delay)
            c.kind == "lock" && night.mute.isNotEmpty() -> waited(night.mute, delay)
            else -> nowMs - (prioritySeen[c.kind] ?: nowMs) >= delay * 60_000L
        }
    }
    val attention = placed.cards; val info = placed.info
    // Sans Home Assistant, ou avant les premiers états, on ne sait rien ; un détecteur muet peut être masqué par les réglages.
    val known = app.ha.reachable && app.ha.states.isNotEmpty(); val deaf = chips.any { HomeFlow.silentDetector(it) }
    fun since(list: List<RoomEntity>) = list.mapNotNull { app.ha.states[it.id]?.changed }.filter { it > 0 }.minOrNull()?.let { HomeFlow.since(it, nowMs) }.orEmpty()
    // Rien n'a changé à l'écran : on ne reconstruit pas (cette fonction est rappelée chaque minute pour les durées).
    val key = attention.joinToString("|") { it.chip.text + it.red } + "#" + info.joinToString("|") { it.text } + "#" + lateDoors.size + since(lateDoors) + "/" + lateWindows.size + since(lateWindows) + "/" + since(night.locks) + "/" + inverted.joinToString { k -> k + resting.getValue(k).joinToString(",") { it.id } } + "/" +
        listOf(lateDoors, lateWindows, night.locks, night.mute, night.settling, night.blind, night.openings, night.lights).joinToString(";") { l -> l.joinToString(",") { it.id } } + app.ha.reachable + known + deaf
    if (key == priorityKey && box.childCount > 0) { refreshPriorityCards(); return }
    priorityKey = key
    box.removeAllViews()
    if (attention.isEmpty()) {
        val kinds = homeRoom().entities.mapNotNull { Present.chipKind(it.id, app.ha.states[it.id]) }.toSet()
        // « Tout est en ordre » ne se dit que si c'est vrai : une serrure déverrouillée ou muette, une porte qui alerte et reste
        // ouverte peuvent être rangées ailleurs par les réglages, sans que tout soit en ordre pour autant. Même chose si le capteur
        // de cette porte, ou un détecteur de fumée ou de fuite, ne répond pas.
        val openAlerts = (night.openings + night.blind).any { val e = app.ha.states[it.id]; HomeFlow.alerts(it.id, Present.chipKind(it.id, e).orEmpty(), roomName[it.id].orEmpty(), it.name ?: e?.name.orEmpty(), alertOn, alertOff) }
        val sure = known && night.locked && !openAlerts && !deaf
        val tint = if (sure) HomeCare.GREEN else Skin.fg(0xB3)
        box.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = roundRect(if (sure) 0x2434C759 else Skin.fg(0x12), dpf(18)); setPadding(dp(16), dp(10), dp(16), dp(10))
            addView(label(15f, tint, true, if (sure) "✓" else "–").apply { setPadding(0, 0, dp(10), 0) })
            addView(label(15f, tint, text = tr(if (!app.ha.reachable) "Home Assistant ne répond pas" else if (sure) "Tout est en ordre" else "Rien à voir maintenant")))
            // Avec ce qui a été vérifié : « Serrures verrouillées · Portes et fenêtres fermées ».
            val facts = if (known) HomeFlow.allClear(kinds, night) else emptyList()
            if (facts.isNotEmpty()) addView(label(14f, Skin.fg(0xB3), text = facts.joinToString("  ·  ")).apply { setPadding(dp(14), 0, 0, 0); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4) })
    } else {
        box.addView(label(12.5f, Skin.mute, true, tr("À voir maintenant").uppercase(I18n.locale)).apply {
            letterSpacing = 0.08f; setPadding(dp(4), dp(4), 0, dp(8))
            // Bande dessinée : le lettrage doré des titres de section.
            Skin.titleFace?.let { typeface = it; textSize = 19f * Skin.textScale; letterSpacing = 0.06f; if (Skin.sectionColor != 0) setTextColor(Skin.sectionColor) }
        })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val shown = attention.take(HomeFlow.MAX_ATTENTION)
        val roomOf = HashMap<String, Room>()
        for (r in cfg.rooms) for (e in r.entities) roomOf.putIfAbsent(e.id, r)
        fun names(list: List<RoomEntity>) = list.take(2).joinToString(", ") { re ->
            listOf(Present.displayName(re, app.ha.states[re.id], roomOf[re.id]?.name ?: ""), roomOf[re.id]?.name.orEmpty()).filter { it.isNotEmpty() }.distinct().joinToString(" · ")
        } + if (list.size > 2) " +" + (list.size - 2) else ""
        shown.forEachIndexed { i, card ->
            val c = card.chip; val red = card.red
            val tint = if (red) HomeCare.RED else 0xFFFFB300.toInt()
            // Sous le titre : de quoi il s'agit, et ce que la tablette peut ou non y faire.
            val flipped = c.kind in inverted
            val detail = when { flipped -> names(resting.getValue(c.kind)); c.kind == "door" -> names(lateDoors); c.kind == "window" -> names(lateWindows); c.kind == "lock" -> names(night.locks.ifEmpty { night.mute }); else -> "" }
            // Le titre ne compte que les ouvertures qui ont dépassé le délai, et dit depuis quand la plus ancienne est ouverte.
            val heading = when (if (flipped) "" else c.kind) {
                "door" -> Present.plural(lateDoors.size, tr("Porte ouverte"), tr("portes ouvertes"))
                "window" -> Present.plural(lateWindows.size, tr("Fenêtre ouverte"), tr("fenêtres ouvertes"))
                else -> c.text
            }
            val elapsed = when (if (flipped) "" else c.kind) { "door" -> since(lateDoors); "window" -> since(lateWindows); "lock" -> since(night.locks.ifEmpty { night.mute }); else -> "" }
            // Une carte sans précision dit au moins qu'on peut la toucher pour en savoir plus. « À la main » seulement si rien
            // de la carte ne se ferme d'ici : une porte de garage motorisée, si.
            val byHand = (if (c.kind == "door") lateDoors else lateWindows).none { Present.isGate(app.ha.states[it.id]) }
            val hint = when (if (flipped) "" else c.kind) { "door", "window" -> listOf(tr(if (byHand) "À fermer à la main" else "Toucher pour voir le détail"), elapsed).filter { it.isNotEmpty() }.joinToString(" · "); "lock" -> listOf(if (night.locks.isEmpty()) night.mute.firstOrNull()?.let { HomeCare.lastKnown(app.ha.states[it.id]) }.orEmpty() else "", elapsed).filter { it.isNotEmpty() }.joinToString(" · "); else -> if (detail.isEmpty()) tr("Toucher pour voir le détail") else "" }
            // Ce que la tablette peut régler d'un toucher, sans ouvrir la liste : verrouiller, ou éteindre les lumières.
            val fix = when (HomeFlow.cardAction(c.kind, flipped)) { "lock" -> night.locks; "off" -> night.lights; else -> emptyList() }
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(84)
                // Bande dessinée : une case or (ou rouge clair pour une alerte) cernée d'encre, comme les pastilles.
                background = if (Skin.hasBanner) Skin.chip(this@updatePriorityHeader, if (red) 2 else 1).first
                    else android.graphics.drawable.GradientDrawable().apply { cornerRadius = dpf(18); setColor((tint and 0x00FFFFFF) or 0x24000000); setStroke(dp(1.5f), tint) }
                setPadding(dp(16), dp(12), dp(if (fix.isEmpty()) 16 else 12), dp(12)); isClickable = true
                addView(LinearLayout(this@updatePriorityHeader).apply {
                    orientation = LinearLayout.VERTICAL
                    val onCard = if (Skin.hasBanner) Skin.chip(this@updatePriorityHeader, 1).second else 0
                    addView(label(17f, if (onCard != 0) onCard else Skin.ink, true, heading).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
                    if (detail.isNotEmpty()) addView(label(14f, if (onCard != 0) (onCard and 0x00FFFFFF) or 0xD9000000.toInt() else Skin.mix(tint, Skin.ink, 0.6f), text = detail).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(0, dp(2), 0, 0) })
                    if (hint.isNotEmpty()) addView(label(13f, if (onCard != 0) (onCard and 0x00FFFFFF) or 0xA6000000.toInt() else Skin.mute, text = hint).apply { setPadding(0, dp(2), 0, 0) })
                }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                if (fix.isNotEmpty()) addView(label(15f, if (Skin.hasBanner) Skin.badge(this@updatePriorityHeader).second else Color.BLACK, true, tr(if (c.kind == "lock") "Verrouiller" else if (fix.size > 1) "Tout éteindre" else "Éteindre")).apply {
                    // Bande dessinée : sur une case or, le bouton est à l'encre, lettré d'or.
                    gravity = Gravity.CENTER; background = if (Skin.hasBanner) Skin.badge(this@updatePriorityHeader).first else roundRect(tint, dpf(20)); setPadding(dp(16), dp(10), dp(16), dp(10)); isClickable = true
                    setOnClickListener {
                        if (haOffline()) return@setOnClickListener
                        // La liste du moment où l'on touche : une lampe a pu s'allumer depuis le dessin de la carte.
                        val n = HomeCare.night(homeRoom(), app.ha.states)
                        for (re in if (c.kind == "lock") n.locks else n.lights) Present.bulkOff(app.ha, re.id, app.ha.states[re.id])
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    }
                }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(10) })
                // Même effet qu'un toucher sur la pastille : la liste, le détail ou la fenêtre de l'alerte.
                setOnClickListener { make(c) {}.performClick() }
            }
            // Toutes de la hauteur de la plus haute (les places vides aussi : sinon la rangée prendrait leur hauteur).
            row.addView(card, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { if (i > 0) marginStart = dp(12) })
        }
        // Moins de trois cartes : elles gardent une largeur de carte, pas toute la rangée.
        repeat(HomeFlow.MAX_ATTENTION - shown.size) { row.addView(View(this), LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { marginStart = dp(12) }) }
        box.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        if (attention.size > shown.size) box.addView(label(14f, Skin.fg(0xCC), true, "+ " + Present.plural(attention.size - shown.size, tr("1 autre"), tr("autres"))).apply {
            setPadding(dp(4), dp(8), dp(4), 0); isClickable = true
            setOnClickListener { showAllChips(attention.map { it.chip }, make) }
        })
    }
    infoLine?.let { line ->
        // L'information courante, en pastilles calmes : une pastille par sujet, chacune avec sa couleur et son toucher.
        line.removeAllViews()
        for (c in info) line.addView(infoPill(c) { make(c) {}.performClick() })
        val more = infoPill(Present.Chip(0, "+9", 0, "more")) { showAllChips(info, make) }
        line.moreView = more; line.onOverflow = { n -> ((more as ViewGroup).getChildAt(more.childCount - 1) as TextView).text = "+$n" }
        line.addView(more); line.resetOverflow()
        line.visibility = if (info.isEmpty()) View.GONE else View.VISIBLE
    }
    refreshPriorityCards()
}

/** Remet à jour les cartes de l'accueil par priorité : leur contenu d'abord, puis ce qu'on montre ou masque. */
internal fun MainActivity.refreshPriorityCards() {
    for (r in priorityRefresh.toList()) r()
    for (l in priorityLayout.toList()) l()
}

/** Carte « Pour la nuit » (le soir) : ce qui reste allumé, avec le raccourci du coucher et « Tout éteindre ». */
internal fun MainActivity.addNightCard(opts: HomeFlow.Options = HomeFlow.Options(cfg.homeCardOptions)) {
    val card = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = Skin.card(this@addNightCard, dpf(22)); setPadding(dp(22), dp(16), dp(22), dp(18))
    }
    card.addView(label(12.5f, Skin.mute, true, tr("Pour la nuit").uppercase(I18n.locale)).apply { letterSpacing = 0.08f })
    val title = label(20f, Skin.ink, true).apply { setPadding(0, dp(8), 0, dp(2)) }
    val detail = label(15f, Skin.mute)
    card.addView(title); card.addView(detail)
    val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    // Le raccourci du coucher : le premier raccourci suivi de la vérification (« Bonne nuit »), même s'il est rangé dans une pièce.
    val nightId = cfg.shortcuts.firstOrNull { cfg.checksAfter(it, app.ha.states[it]?.name.orEmpty()) }
    if (nightId != null && cfg.shows("shortcuts") && opts.bool("night", "scene", true)) buttons.addView(label(17f, Skin.onPrimary, true, app.ha.states[nightId]?.name ?: tr("Bonne nuit")).apply {
        gravity = Gravity.CENTER; setPadding(dp(26), dp(13), dp(26), dp(13)); background = roundRect(Skin.accent, dpf(24)); isClickable = true
        setOnClickListener { runShortcut(nightId, this) }
    })
    val allOff = label(17f, Skin.ink, true, tr("Tout éteindre")).apply {
        gravity = Gravity.CENTER; setPadding(dp(26), dp(13), dp(26), dp(13)); background = roundRect(Skin.fg(0x1F), dpf(24)); isClickable = true
    }
    buttons.addView(allOff, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { if (buttons.childCount > 0) marginStart = dp(12) })
    card.addView(buttons, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(14) })
    content.addView(card, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) })

    val roomOf = HashMap<String, Room>()
    for (r in cfg.rooms) for (e in r.entities) roomOf.putIfAbsent(e.id, r)
    // Rappelé à chaque changement dans la maison : un texte identique n'est pas réécrit, il referait toute la mise en page.
    fun TextView.say(t: String) { if (text.toString() != t) text = t }
    val refresh = {
        val night = HomeCare.night(homeRoom(), app.ha.states)
        val lights = night.lights
        title.say(if (!app.ha.reachable) tr("Home Assistant ne répond pas") else if (lights.isEmpty()) tr("Tout est éteint") else Present.plural(lights.size, tr("1 lumière encore allumée"), tr("lumières encore allumées")))
        // Option : rappeler aussi les serrures restées déverrouillées, sous les pièces encore allumées.
        val locks = if (opts.bool("night", "locks", false) && night.locks.isNotEmpty()) Present.plural(night.locks.size, tr("1 serrure déverrouillée"), tr("serrures déverrouillées")) else ""
        val mute = if (opts.bool("night", "locks", false) && night.mute.isNotEmpty()) Present.plural(night.mute.size, tr("Serrure sans réponse"), tr("serrures sans réponse")) else ""
        detail.say(listOf(HomeFlow.rooms(lights.mapNotNull { roomOf[it.id]?.name }.distinct()), locks, mute).filter { it.isNotEmpty() }.joinToString("\n"))
        detail.visibility = if (detail.text.isEmpty()) View.GONE else View.VISIBLE
        allOff.visibility = if (lights.isEmpty() || !opts.bool("night", "allOff", true)) View.GONE else View.VISIBLE
        allOff.setOnClickListener {
            if (!haOffline()) { for (re in HomeCare.night(homeRoom(), app.ha.states).lights) Present.bulkOff(app.ha, re.id, app.ha.states[re.id]); allOff.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }
        }
        buttons.visibility = if (buttons.childCount == 1 && allOff.visibility == View.GONE) View.GONE else View.VISIBLE
    }
    refresh()
    priorityRefresh.add(refresh)
}

/** Le moment de la journée a changé : l'accueil se réordonne, mais pas sous le doigt ni devant une fenêtre ouverte. */
internal fun MainActivity.followMoment() {
    if (!priorityHome || roomIndex != MainActivity.HOME) return
    // Fin de l'aperçu d'un moment : l'accueil revient à l'heure réelle.
    if (previewMoment.isNotEmpty() && SystemClock.uptimeMillis() >= previewUntil && dialog?.isShowing != true) { previewMoment = ""; showHome() }
    // Chaque minute : les durées (« depuis 40 min ») avancent, et une ouverture peut dépasser le délai.
    if (SystemClock.uptimeMillis() - priorityTickAt >= 60_000) { priorityTickAt = SystemClock.uptimeMillis(); updateHomeHeader() }
    if (cfg.homeFixedOrder || previewMoment.isNotEmpty()) return
    val now = HomeFlow.momentAt(Calendar.getInstance(), HomeFlow.parsePlan(cfg.homePlan))
    if (now != shownMoment && dialog?.isShowing != true && SystemClock.uptimeMillis() - lastTouch > 60_000) showHome()
}

/** Cadre commun des cartes de l'accueil par priorité : un petit titre en capitales, puis le contenu. */
private fun MainActivity.homeCard(title: String, onTap: (() -> Unit)? = null): LinearLayout {
    val card = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = Skin.card(this@homeCard, dpf(22)); setPadding(dp(22), dp(16), dp(22), dp(18))
        if (onTap != null) { isClickable = true; setOnClickListener { onTap() } }
    }
    card.addView(cardTitle(title) { textSize = 12.5f * Skin.textScale; setTextColor(Skin.mute); text = title.uppercase(I18n.locale); letterSpacing = 0.08f })
    content.addView(card, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) })
    return card
}

/** Carte « Électricité » : la puissance du moment et la consommation du jour des capteurs choisis ; un toucher ouvre le détail. */
internal fun MainActivity.addEnergyCard(opts: HomeFlow.Options) {
    if (cfg.energySensors.isEmpty() || !cfg.shows("energy")) return
    val card = homeCard(tr("Électricité")) { showEnergy() }
    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    card.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
    val live = opts.bool("energy", "live", true); val today = opts.bool("energy", "today", true)
    var shown: List<Triple<String, String, String>>? = null
    val refresh = {
        val first = cfg.energySensors.firstOrNull()
        val list = cfg.energySensors.take(4).mapNotNull { id ->
            val e = app.ha.states[id] ?: return@mapNotNull null
            val meter = Energy.cumulative(e)
            if (if (meter) !today else !live) return@mapNotNull null
            // Un compteur cumulatif : sa consommation récente quand elle est connue (premier capteur), sinon son total.
            val recent = energyToday?.takeIf { meter && id == first && it.value > 0 }
            val value = recent?.let { Energy.format(it.value, e.attrs.str("unit_of_measurement")) } ?: Energy.value(e)
            val note = when { recent == null -> ""; recent.sinceMidnight -> tr("aujourd'hui"); recent.yesterday -> tr("hier"); else -> tr("dernier relevé") }
            Triple(value, e.name, note)
        }
        // Rappelé à chaque changement dans la maison, même sans rapport : les chiffres ne sont redessinés que s'ils ont bougé.
        if (list != shown) {
            shown = list
            row.removeAllViews()
            for ((value, name, note) in list) row.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(label(26f, Skin.ink, true, value).apply { maxLines = 1 })
                addView(label(13.5f, Skin.mute, text = listOf(name, note).filter { it.isNotEmpty() }.joinToString(" · ")).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (row.childCount > 0) marginStart = dp(16) })
        }
        showCard(card, list.isNotEmpty())
    }
    refresh(); priorityRefresh.add(refresh)
}

/** Carte « En lecture » : ce que jouent les lecteurs des pièces ; un toucher montre les affiches. */
internal fun MainActivity.addMusicCard(opts: HomeFlow.Options) {
    val only = opts.bool("music", "onlyPlaying", true)
    fun playing() = playersInRooms().map { it.first }.filter { it.state == "playing" }.sortedByDescending { playStart[it.id] ?: 0L }
    val card = homeCard(tr("En lecture")) { playing().takeIf { it.isNotEmpty() }?.let { showPlayingPosters(it) } }
    val title = label(20f, Skin.ink, true).apply { setPadding(0, dp(8), 0, dp(2)); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
    val detail = label(15f, Skin.mute).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
    card.addView(title); card.addView(detail)
    val refresh = {
        val list = playing(); val e = list.firstOrNull()
        showCard(card, e != null || !only)
        title.text = e?.attrs?.str("media_title")?.ifEmpty { e.name } ?: tr("Rien ne joue")
        detail.text = if (e == null) "" else listOf(e.attrs.str("media_artist"), e.name.takeIf { it != title.text }.orEmpty(),
            if (list.size > 1) "+ " + Present.plural(list.size - 1, tr("1 autre"), tr("autres")) else "").filter { it.isNotEmpty() }.joinToString(" · ")
        detail.visibility = if (detail.text.isEmpty()) View.GONE else View.VISIBLE
    }
    refresh(); priorityRefresh.add(refresh)
}

/** Carte d'une pièce : son nom (un toucher ouvre la pièce) et ses appareils en tuiles, sans les groupes masqués ([hide]). */
internal fun MainActivity.addRoomCard(roomId: String, hide: Set<String>) {
    val index = cfg.rooms.indexOfFirst { it.id == roomId }.takeIf { it >= 0 } ?: return
    val room = cfg.rooms[index]
    val list = room.entities.filter {
        Present.domain(it.id) != "camera" && !Present.isHeaderSensor(it.id, app.ha.states[it.id]) && !hasPlayerCard(it.id) &&
            HomeFlow.roomGroup(Present.domain(it.id)) !in hide
    }
    if (list.isEmpty()) return
    content.addView(sectionLabel(room.name + "  ›").apply { setPadding(dp(2), dp(16), 0, dp(10)); isClickable = true; setOnClickListener { openRoom(index) } })
    val grid = TileGrid(this)
    for (re in list) grid.addView(deviceTile(re, HOME_SHELF))
    content.addView(grid, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
}

/** Appareils ajoutés un à un : ceux qui se suivent dans la liste forment une rangée de tuiles. */
internal fun MainActivity.addEntityCards(ids: List<String>) {
    val list = ids.mapNotNull { id -> cfg.rooms.firstNotNullOfOrNull { it.find(id) } }.distinctBy { it.id }
    if (list.isEmpty()) return
    val grid = TileGrid(this)
    for (re in list) grid.addView(deviceTile(re, HOME_SHELF))
    content.addView(grid, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })
}

/** Caméras ajoutées une à une, en grandes vignettes. */
internal fun MainActivity.addCameraCards(ids: List<String>) {
    val list = ids.mapNotNull { id -> cfg.rooms.firstNotNullOfOrNull { it.find(id) } }.distinctBy { it.id }
    if (list.isEmpty()) return
    val grid = CameraGrid(this)
    for (re in list) {
        val v = CameraTileView(this)
        v.name = Present.displayName(re, app.ha.states[re.id], "")
        v.caption = meanwhile(re.id)
        v.setOnClickListener { openLive(re, HOME_SHELF) }
        grid.addView(v)
        cameraTiles.add(re.id, v)
    }
    content.addView(grid, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })
    handler.post(snapshotTick)
}

/**
 * Carte « Actualités » : les titres les plus récents des flux de « Ce matin » (sauf ceux décochés dans les options),
 * sur deux colonnes, chacun avec son image. Toucher une nouvelle ouvre son résumé ; « Plus de nouvelles » ouvre « Ce matin ».
 */
internal fun MainActivity.addNewsCard(opts: HomeFlow.Options) {
    val hidden = opts.list("news", "hide").toSet()
    val sources = (0 until cfg.morningSources.length()).mapNotNull { cfg.morningSources.optJSONObject(it) }
        .filter { HomeExtras.isFeed(it) && it.optString("url").isNotEmpty() && it.optString("url") !in hidden }
    if (sources.isEmpty()) return
    val count = opts.int("news", "count", 4)
    val card = homeCard(tr("Actualités"))
    val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    card.addView(rows, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4) })
    // Sous les nouvelles, un bouton discret vers toutes les autres.
    card.addView(label(15f, Skin.ink, true, tr("Plus de nouvelles") + "  ›").apply {
        gravity = Gravity.CENTER; background = roundRect(Skin.fg(0x1A), dpf(22)); setPadding(dp(22), dp(11), dp(22), dp(11)); isClickable = true
        setOnClickListener { openMorning(newsOnly = true) }
    }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(14); gravity = Gravity.CENTER_HORIZONTAL })

    // Une ou deux colonnes, et la taille des images, selon la largeur de la carte (une demi-largeur n'a la place que d'une).
    var look = HomeFlow.newsLook(if (HomeFlow.width(opts.str("news", "size")) >= 1f) 1000 else 500)
    /** L'âge affiché de chaque nouvelle, remis à jour sans redessiner la carte. */
    val ages = ArrayList<Pair<TextView, Long>>()
    fun tile(h: HomeFlow.Headline): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        background = roundRect(Skin.fg(0x12), dpf(18)); setPadding(dp(10), dp(10), dp(16), dp(10))
        // L'image, ou à défaut un pavé à l'initiale du flux : toutes les tuiles gardent la même forme.
        val frame = android.widget.FrameLayout(this@addNewsCard).apply { background = roundRect(Skin.fg(0x1A), dpf(13)); clipToOutline = true }
        frame.addView(label(34f, Skin.fg(0x4D), true, h.source.trim().take(1).uppercase(I18n.locale).ifEmpty { "•" }).apply { gravity = Gravity.CENTER },
            android.widget.FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        if (h.image != null) {
            val img = ImageView(this@addNewsCard).apply { scaleType = ImageView.ScaleType.CENTER_CROP; visibility = View.INVISIBLE }
            frame.addView(img, android.widget.FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            Feeds.image(h.image, dp(340)) { b -> if (b != null) { img.setImageBitmap(b); img.visibility = View.VISIBLE } }
        }
        addView(frame, LinearLayout.LayoutParams(dp(look.imageW), dp(look.imageH)).apply { marginEnd = dp(16) })
        val col = LinearLayout(this@addNewsCard).apply { orientation = LinearLayout.VERTICAL }
        if (h.source.isNotEmpty()) col.addView(label(12f, Skin.accent, true, h.source.uppercase(I18n.locale)).apply { letterSpacing = 0.07f; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        col.addView(label(17f, Skin.ink, true, h.title).apply { maxLines = 3; ellipsize = android.text.TextUtils.TruncateAt.END; setLineSpacing(0f, 1.08f); setPadding(0, dp(3), 0, 0) })
        if (h.date > 0) col.addView(label(13f, Skin.mute, text = relativeTime(h.date)).apply { setPadding(0, dp(5), 0, 0); ages.add(this to h.date) })
        addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (h.summary.isNotEmpty()) {
            isClickable = true
            setOnClickListener { showReader(h.title, h.summary + "\n\n" + listOf(h.source, if (h.date > 0) relativeTime(h.date) else "").filter { it.isNotEmpty() }.joinToString(" · ")) }
        }
    }

    var shownKey = "?"
    fun fill() {
        val feeds = sources.map { s ->
            val name = s.optString("title")
            name to Feeds.cached(s.optString("url"))?.items.orEmpty().map { HomeFlow.Headline(name, it.title, it.summary, it.date, it.image) }
        }
        val list = HomeFlow.headlines(feeds, count)
        // Rien à montrer : les flux n'ont pas encore répondu, ou aucun n'a donné de nouvelle.
        val note = if (list.isNotEmpty()) "" else tr(if (sources.any { Feeds.cached(it.optString("url")) == null }) "Chargement…" else "Les nouvelles ne se chargent pas pour le moment.")
        val key = "${look.columns}/${look.imageW}/$note/" + list.joinToString("|") { it.title + it.image.orEmpty() }
        if (key == shownKey) { for ((v, at) in ages) v.text = relativeTime(at); return }
        shownKey = key
        rows.removeAllViews(); ages.clear()
        if (list.isEmpty()) { rows.addView(label(15f, Skin.mute, text = note).apply { setPadding(0, dp(6), 0, 0) }); return }
        for (line in list.chunked(look.columns)) {
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            line.forEachIndexed { k, h -> r.addView(tile(h), LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { if (k > 0) marginStart = dp(12) }) }
            if (line.size < look.columns) r.addView(View(this), LinearLayout.LayoutParams(0, 0, 1f).apply { marginStart = dp(12) })
            rows.addView(r, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) })
        }
    }
    rows.addOnLayoutChangeListener { _, l, _, r, _, _, _, _, _ ->
        val now = HomeFlow.newsLook(((r - l) / resources.displayMetrics.density).toInt())
        if (r > l && now != look) { look = now; rows.post { if (card.parent != null) fill() } }
    }
    // Flux relus au besoin (gardés 20 min) ; la carte se remplit à leur arrivée, si elle est encore à l'écran.
    val asked = HashSet<String>()
    val refresh = {
        for (s in sources) {
            val url = s.optString("url"); val c = Feeds.cached(url)
            if ((c == null || System.currentTimeMillis() - c.at > 20 * 60_000L) && asked.add(url)) Feeds.load(url) { asked.remove(url); if (card.isAttachedToWindow) fill() }
        }
        fill()
    }
    refresh(); priorityRefresh.add(refresh)
}

/** Couleur du pictogramme d'une pastille d'information, selon son sujet. */
private fun infoTint(c: Present.Chip): Int = c.color ?: c.iconTint ?: when (c.kind) {
    "light" -> 0xFFFFC233.toInt()
    "cover" -> 0xFF64B5F6.toInt()
    "energy", "peak" -> 0xFF34C759.toInt()
    "lock", "door", "window" -> 0xFFFFA726.toInt()
    "smoke", "leak" -> if (c.level >= 2) HomeCare.RED else if (c.level == 1) 0xFFFFA726.toInt() else 0xFF34C759.toInt()
    "collect" -> 0xFF4DB6AC.toInt()
    "battery", "offline", "wear" -> 0xFFFF8A65.toInt()
    "wx" -> 0xFF4FC3F7.toInt()
    else -> Skin.accent
}

/**
 * Pastille discrète : un pictogramme dans un rond teinté, puis le texte. Plus calme qu'une carte
 * « À voir maintenant » (pas de bordure, fond à peine visible), mais lisible d'un coup d'œil.
 */
private fun MainActivity.infoPill(c: Present.Chip, onTap: () -> Unit): View = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
    background = if (Skin.hasBanner) Skin.chip(this@infoPill, 0).first else roundRect(Skin.fg(0x14), dpf(20)); isClickable = true
    val tint = infoTint(c)
    val icon = if (c.icon != 0) getDrawable(c.icon)?.mutate() else null
    setPadding(dp(if (icon != null) 6 else 14), dp(6), dp(15), dp(6))
    if (icon != null) addView(ImageView(this@infoPill).apply {
        setImageDrawable(icon); imageTintList = android.content.res.ColorStateList.valueOf(tint)
        background = oval((tint and 0x00FFFFFF) or 0x33000000); setPadding(dp(6), dp(6), dp(6), dp(6))
    }, LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(9) })
    addView(label(15f, Skin.fg(0xE6), text = c.text).apply { typeface = Skin.medium; maxLines = 1; minHeight = dp(30); gravity = Gravity.CENTER_VERTICAL })
    setOnClickListener { onTap() }
}

/** Aperçu d'un moment de la journée, demandé depuis la page web : l'accueil le montre deux minutes, puis revient à l'heure réelle. */
internal fun MainActivity.previewHome(moment: String): Boolean {
    if (!priorityHome || HomeFlow.parsePlan(cfg.homePlan).find(moment) == null || isFinishing) return false
    onMotion()
    previewMoment = moment; previewUntil = SystemClock.uptimeMillis() + HomeFlow.PREVIEW_MS
    dialog?.dismiss()
    if (roomIndex == MainActivity.HOME) showHome() else goHome()
    scroll.scrollTo(0, 0)
    return true
}

/** Nom affiché d'un moment : celui de l'utilisateur, sinon celui des trois moments d'origine. */
internal fun momentName(m: HomeFlow.Moment?): String = m?.name?.takeIf { it.isNotEmpty() } ?: tr(when (m?.id) { HomeFlow.MORNING -> "Matin"; HomeFlow.EVENING -> "Soir"; else -> "Journée" })

/**
 * Montre ou masque une carte (ou son cadre). La première fois, tout de suite ; ensuite jamais sous le doigt : une carte qui
 * apparaît déplace celles du dessous, on attend trois secondes sans toucher.
 */
internal fun MainActivity.showCard(box: View, shown: Boolean) {
    val want = if (shown) View.VISIBLE else View.GONE
    if (box.tag != null && box.visibility == want) return
    if (box.tag != null && SystemClock.uptimeMillis() - lastTouch < 3_000) {
        handler.removeCallbacks(priorityLater); handler.postDelayed(priorityLater, 3_200)
        return
    }
    box.tag = true
    box.visibility = want
    // Les vignettes d'une carte qui paraît n'ont pas été chargées pendant qu'elle était masquée.
    if (shown && cameraTiles.isNotEmpty()) handler.post { refreshSnapshots() }
}

/** La condition [cond] de la carte [card] est-elle remplie en ce moment ? Sans condition : toujours. */
internal fun MainActivity.cardShown(card: String, cond: String): Boolean {
    if (cond.isEmpty()) return true
    val st = app.ha.states; val now = System.currentTimeMillis()
    // Un capteur compte quand il est actif, et encore cinq minutes après.
    fun sensed(rooms: List<Room>) = rooms.any { r -> r.entities.any { re ->
        st[re.id]?.let { e -> HomeCards.isPresence(e) && (e.state == "on" || e.state == "off" && HomeFlow.recent(e.changed, now)) } == true } }
    val room = cfg.rooms.firstOrNull { it.id == card.removePrefix("room:") }
    return when (cond) {
        // Les capteurs de mouvement des pièces où se trouvent les caméras de la carte.
        "motion" -> sensed(HomeCards.cameraRooms(cfg, card))
        "bell" -> HomeFlow.recent(app.lastRingAt, now)
        "events" -> events?.let { HomeFlow.within(it, 1, now) { ev -> ev.start.time }.isNotEmpty() } ?: false
        "todo" -> HomeCare.night(homeRoom(), st).let { it.fixable || it.mute.isNotEmpty() }
        "peak" -> Dial.inPeak(peaks.map { it.start to it.end }, now)
        "power" -> HomeCards.power(cfg, st)?.let { Dial.kilowatts(it.state.toDoubleOrNull(), it.attrs.str("unit_of_measurement")) }?.let { it > (cfg.peakPowerLimit.takeIf { l -> l > 0 } ?: 50) / 10.0 } ?: false
        "alert" -> HomeExtras.weatherChips(cfg.weatherAlerts, st).any { it.level >= 1 }
        "light" -> room?.entities?.any { Present.domain(it.id) == "light" && st[it.id]?.state == "on" } ?: false
        "presence" -> room?.let { sensed(listOf(it)) } ?: false
        else -> true
    }
}
