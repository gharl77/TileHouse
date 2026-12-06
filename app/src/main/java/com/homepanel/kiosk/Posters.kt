package com.homepanel.kiosk

import android.content.Context
import android.net.Uri
import android.view.View
import android.widget.ImageView
import org.json.JSONArray
import org.json.JSONObject

/**
 * Affiche de ce qu'un lecteur joue. Pour la musique, la photo de l'artiste (Deezer). Sinon, dans l'ordre : l'image que donne Home Assistant, la vignette YouTube, puis une
 * recherche par titre sur Internet (TMDB si une clé est fournie, TVmaze, iTunes). La recherche se coupe dans les réglages.
 * Chaque titre n'est cherché qu'une fois ; une affiche introuvable est retenue aussi, pour ne pas redemander.
 */
object Posters {
    private val found = HashMap<String, String>()
    /** D'où vient l'affiche de chaque recherche (pour le relevé), et quand une recherche est restée sans affiche. */
    private val from = HashMap<String, String>()
    private val missed = HashMap<String, Long>()
    private const val RETRY_MS = 6L * 3_600_000L
    private val pending = HashMap<String, ArrayList<(String) -> Unit>>()
    // Le nom de l'application dit si c'est de l'audio ; son identifiant aussi, mais sans « radio » (ca.radio-canada.toutv est de la vidéo).
    private val AUDIO_APP = Regex("music|musique|radio|podcast|balado|spotify|tunein|sonos|airplay|assistant|deezer|tidal|audible")
    private val AUDIO_ID = Regex("music|podcast|spotify|tunein|sonos|deezer|tidal|audible|music_assistant")

    private val SERIES = Regex("^(.+?)(?:\\s+[-–—|]\\s+|\\s*:\\s+)(.+)$")
    private val MATCH = Regex("(?<!\\S)(?:contre|c\\.|vs\\.?|@)(?!\\S)", RegexOption.IGNORE_CASE)

    /** Ce qu'on sait du titre en cours, d'après les attributs du lecteur. */
    class What(val title: String, val series: String, val artist: String, val app: String, val contentId: String, val video: Boolean) {
        /** Ce qu'on tape dans un moteur : la série plutôt que l'épisode, l'artiste avec la chanson. */
        val term: String get() = when {
            youtube -> listOf(title, artist).filter { it.isNotEmpty() }.joinToString(" ")
            series.isNotEmpty() -> series
            video || artist.isEmpty() -> title
            else -> "$artist $title"
        }
        val youtube: Boolean get() = "youtube" in app.lowercase() || "youtu" in contentId.lowercase()

        /**
         * Ce qu'on essaie tour à tour : le titre tel quel, puis ce qui précède un tiret ou un deux-points, la série suivie d'un
         * épisode (« Les Rives - Épisode 4 », « Orbite : la panne »). Un match (« Coupe - Équipe A contre Équipe B ») n'a pas de
         * série : ce qui précède le tiret est une compétition, qu'on ne cherche pas seule.
         */
        val terms: List<String> get() {
            val m = SERIES.find(term)
            val head = if (m == null || MATCH.containsMatchIn(m.groupValues[2])) "" else m.groupValues[1].trim()
            return listOf(term, head).filter { it.length >= 2 }.distinct()
        }

        /** Chaîne de télé, quand l'application (Télé Fibe) donne son code comme identifiant de contenu. */
        val channel: String get() = Channels.name(contentId)
        /** La chaîne avec son numéro, pour l'affichage. */
        val channelLabel: String get() = Channels.label(contentId)
    }

    /** Clé d'une recherche d'affiche par titre : le genre (YouTube, vidéo, musique) et ce qu'on cherche. */
    fun searchKey(w: What): String = (if (w.youtube) "yt|" else if (w.video) "v|" else "m|") + w.term.lowercase()

    /** Oublie l'affiche trouvée pour [key] : la prochaine lecture la cherchera de nouveau (ou appliquera un refus). */
    fun forget(key: String) { restore(); found.remove(key); from.remove(key); missed.remove(key); if (kept.remove(key) != null) save() }

    // --- Affiches trouvées, gardées sur la tablette : après un redémarrage, pas de nouvelle recherche et l'image tout de suite.
    private const val KEEP_MS = 30L * 86_400_000L
    private const val KEEP_MAX = 300
    /** Version des règles de comparaison : les affiches de films et de séries gardées sous d'anciennes règles sont oubliées. */
    private const val RULES = 2
    private val kept = HashMap<String, JSONObject>()
    private var restored = false

    /**
     * Ce qu'on garde d'une liste d'affiches trouvées ([entries] : clé → {url, at}) : celles de moins de trente jours, les
     * plus récentes d'abord, [max] au plus. Une affiche vieillit pour qu'une meilleure image puisse la remplacer un jour.
     */
    fun fresh(entries: Map<String, JSONObject>, now: Long, max: Int = KEEP_MAX): Map<String, JSONObject> =
        entries.filter { it.value.optString("url").isNotEmpty() && now - it.value.optLong("at") < KEEP_MS }.entries.sortedByDescending { it.value.optLong("at") }.take(max).associate { it.key to it.value }

    private fun prefs() = App.instance.getSharedPreferences("posters", 0)
    private fun save() { prefs().edit().putInt("rules", RULES).putString("found", JSONObject().also { o -> for ((k, v) in kept) o.put(k, v) }.toString()).apply() }

    /** Relit une fois les affiches gardées. */
    private fun restore() {
        if (restored) return
        restored = true
        try {
            val o = JSONObject(prefs().getString("found", "{}") ?: "{}")
            val all = HashMap<String, JSONObject>()
            for (k in o.keys()) o.optJSONObject(k)?.let { all[k] = it }
            val sameRules = prefs().getInt("rules", 1) == RULES
            for ((k, v) in fresh(all, System.currentTimeMillis())) if (sameRules || !k.startsWith("v|")) { kept[k] = v; found[k] = v.optString("url"); from[k] = v.optString("source") }
        } catch (_: Exception) {}
    }

    /** Garde une affiche trouvée (jamais une recherche restée vide : elle sera retentée au prochain démarrage). */
    private fun keep(key: String, url: String, source: String) {
        if (url.isEmpty() || Channels.isLogo(url)) return
        kept[key] = JSONObject().put("url", url).put("at", System.currentTimeMillis()).put("source", source)
        if (kept.size > KEEP_MAX) { val f = fresh(kept, System.currentTimeMillis(), KEEP_MAX - 50); kept.clear(); kept.putAll(f) }
        save()
    }

    /** Le lecteur sait s'éteindre (fonction TURN_OFF de Home Assistant, bit 256). */
    fun canTurnOff(e: EntityState) = e.attrs.optInt("supported_features", 0) and 256 != 0

    /** Le lecteur propose des applications ou des sources à lancer (fonction SELECT_SOURCE, bit 2048, et une liste non vide). */
    fun canSelectSource(e: EntityState) = e.attrs.optInt("supported_features", 0) and 2048 != 0 && (e.attrs.optJSONArray("source_list")?.length() ?: 0) > 0

    fun what(e: EntityState): What {
        val a = e.attrs
        val type = a.str("media_content_type").lowercase()
        val app = a.str("app_name").ifEmpty { a.str("app_id") }.ifEmpty { a.str("source") }
        // Une Apple TV ne dit pas le type de contenu : une application qui n'est pas de la musique est prise pour de la vidéo.
        val video = type in setOf("video", "tvshow", "movie", "episode", "channel") || a.str("device_class") == "tv" ||
            type !in setOf("music", "podcast", "playlist") && a.str("app_id").isNotEmpty() && !AUDIO_APP.containsMatchIn(app.lowercase()) && !AUDIO_ID.containsMatchIn(a.str("app_id").lowercase())
        return What(a.str("media_title").trim(), a.str("media_series_title").trim(), a.str("media_artist").trim(), app, a.str("media_content_id"), video)
    }

    /** Identifiant d'une vidéo YouTube dans une adresse ou un identifiant de contenu (null s'il n'y en a pas). */
    fun youtubeId(contentId: String): String? {
        Regex("(?:v=|youtu\\.be/|/embed/|/shorts/|/vi/)([A-Za-z0-9_-]{11})").find(contentId)?.let { return it.groupValues[1] }
        return contentId.takeIf { Regex("^[A-Za-z0-9_-]{11}$").matches(it) && it.any { c -> c.isDigit() || c.isUpperCase() || c == '_' || c == '-' } }
    }

    /** Miniature en 16:9, sans bandes noires ; le chargeur d'images se rabat sur la petite version si la grande n'existe pas. */
    fun youtubeThumb(id: String) = "https://i.ytimg.com/vi/$id/hq720.jpg"

    // --- Réponses des services de recherche (une adresse d'image, ou vide)

    private val ACCENTS = Regex("[\\u0300-\\u036f]")
    private val YEAR = Regex("\\((?:19|20)\\d{2}\\)")
    private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val ARTICLES = setOf("le", "la", "les", "l", "the", "un", "une", "a", "an")
    private val JOINERS = setOf("et", "and")
    private val ROMAN = mapOf("ii" to "2", "iii" to "3", "iv" to "4", "vi" to "6", "vii" to "7", "viii" to "8", "ix" to "9")

    /**
     * Titre réduit à l'essentiel pour comparer : minuscules, sans accents, ponctuation, année entre parenthèses ni article en
     * tête ; « œ » vaut « oe », « & » vaut « et » (tous deux laissés de côté), « II » vaut « 2 ». Les lettres de tous les
     * alphabets sont gardées.
     */
    fun plainTitle(s: String): String {
        val bare = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(ACCENTS, "").replace("œ", "oe").replace("æ", "ae").replace("ß", "ss")
        val words = java.text.Normalizer.normalize(bare, java.text.Normalizer.Form.NFC).replace(YEAR, " ").replace(NOT_WORD, " ").trim()
            .split(' ').filter { it.isNotEmpty() && it !in JOINERS }.map { ROMAN[it] ?: it }
        return (if (words.size > 1 && words[0] in ARTICLES) words.drop(1) else words).joinToString(" ")
    }

    /**
     * Le résultat [found] est-il bien l'émission cherchée ([wanted]) ? Oui si les titres sont les mêmes, ou si l'un commence
     * par l'autre, qui fait au moins deux mots, sans être beaucoup plus long (« Grande traversée Pacifique » pour « Grande
     * traversée »). Ce qui dépasse ne doit pas être un numéro : une suite n'est pas le premier film. Les moteurs de recherche
     * renvoient toujours quelque chose d'approchant : sans cette vérification, on afficherait une autre émission.
     */
    fun sameTitle(wanted: String, found: String): Boolean {
        val w = plainTitle(wanted); val f = plainTitle(found)
        if (w.isEmpty() || f.isEmpty()) return false
        if (w == f) return true
        val (short, long) = if (w.length <= f.length) w to f else f to w
        // Un seul mot ne suffit pas pour reconnaître un titre plus long.
        if (!long.startsWith("$short ") || !short.contains(' ') || short.length < long.length * 0.6) return false
        return long.removePrefix(short).none { it.isDigit() }
    }

    /** TVmaze renvoie l'émission la plus proche du titre : on ne la garde que si c'est bien [query] (vide = sans vérification). */
    fun fromTvmaze(text: String?, query: String = ""): String = try {
        val o = JSONObject(text ?: "")
        if (query.isNotEmpty() && !sameTitle(query, o.optString("name"))) ""
        else o.optJSONObject("image")?.let { it.optString("original").ifEmpty { it.optString("medium") } }.orEmpty().replace("http://", "https://")
    } catch (_: Exception) { "" }

    /** iTunes : le premier résultat, seulement si son titre est bien [query] (vide = sans vérification). */
    fun fromItunes(text: String?, query: String = ""): String = try {
        val o = JSONObject(text ?: "").optJSONArray("results")?.optJSONObject(0)
        if (query.isNotEmpty() && (o == null || !sameTitle(query, o.optString("trackName")))) ""
        else o?.optString("artworkUrl100").orEmpty().replace("100x100bb", "600x600bb")
    } catch (_: Exception) { "" }

    /** Un film ou une série dans une réponse de recherche de TMDB : ses titres visibles (traduit et d'origine) et son image. */
    class Tmdb(val type: String, val id: Long, val titles: List<String>, val image: String, val popularity: Double, val local: Boolean)

    /** Films et séries d'une réponse search/multi qui ont une image, dans l'ordre de TMDB. Jamais une personne. */
    fun tmdbCandidates(text: String?): List<Tmdb> = try {
        val r = JSONObject(text ?: "").optJSONArray("results") ?: JSONArray()
        fun path(o: JSONObject, k: String) = o.optString(k).takeIf { !o.isNull(k) && it.isNotEmpty() }
        (0 until r.length()).mapNotNull { r.optJSONObject(it) }.filter { it.optString("media_type") != "person" }.mapNotNull { o ->
            // Le cadre est en largeur : on préfère l'image en largeur de TMDB, sinon l'affiche (rognée).
            val image = path(o, "backdrop_path")?.let { "https://image.tmdb.org/t/p/w780$it" } ?: path(o, "poster_path")?.let { "https://image.tmdb.org/t/p/w342$it" } ?: return@mapNotNull null
            val type = o.optString("media_type").ifEmpty { if (o.has("name")) "tv" else "movie" }
            val local = o.optString("original_language") == "fr" || (o.optJSONArray("origin_country")?.let { c -> (0 until c.length()).any { c.optString(it) == "CA" } } ?: false)
            Tmdb(type, o.optLong("id"), listOf("name", "title", "original_name", "original_title").map { o.optString(it) }.filter { it.isNotEmpty() }.distinct(), image, o.optDouble("popularity", 0.0), local)
        }
    } catch (_: Exception) { emptyList() }

    /**
     * Les candidats dont un titre visible est bien [query], le meilleur d'abord : le titre exact, puis une série quand on
     * regarde une chaîne de télé ([tv]), puis une production canadienne ou en français, puis la plus populaire.
     */
    fun tmdbMatches(all: List<Tmdb>, query: String, tv: Boolean): List<Tmdb> = all.filter { c -> c.titles.any { sameTitle(query, it) } }
        .sortedWith(compareByDescending<Tmdb> { c -> c.titles.any { plainTitle(it) == plainTitle(query) } }
            .thenByDescending { tv && it.type == "tv" }.thenByDescending { it.local }.thenByDescending { it.popularity })

    /**
     * Tous les titres d'une fiche de TMDB demandée avec « alternative_titles,translations » : le titre d'origine, le titre
     * traduit, les titres par pays (dont celui du Québec) et ceux de chaque traduction. C'est ce qui permet de reconnaître
     * un film doublé sous le titre que donne le télédistributeur.
     */
    fun tmdbTitles(detail: String?): List<String> = try {
        val o = JSONObject(detail ?: "")
        val out = ArrayList<String>()
        for (k in listOf("original_title", "original_name", "title", "name")) out.add(o.optString(k))
        o.optJSONObject("alternative_titles")?.let { a -> (a.optJSONArray("titles") ?: a.optJSONArray("results"))?.let { l -> for (i in 0 until l.length()) out.add(l.optJSONObject(i)?.optString("title").orEmpty()) } }
        o.optJSONObject("translations")?.optJSONArray("translations")?.let { l ->
            for (i in 0 until l.length()) l.optJSONObject(i)?.optJSONObject("data")?.let { d -> out.add(d.optString("title")); out.add(d.optString("name")) }
        }
        out.filter { it.isNotBlank() }.distinct()
    } catch (_: Exception) { emptyList() }

    /** Titre d'origine d'une fiche de TMDB. */
    fun tmdbOriginal(detail: String?): String = try { JSONObject(detail ?: "").let { it.optString("original_title").ifEmpty { it.optString("original_name") } } } catch (_: Exception) { "" }

    /** Réseaux qui diffusent une série, d'après sa fiche de TMDB. */
    fun tmdbNetworks(detail: String?): List<String> = try {
        JSONObject(detail ?: "").optJSONArray("networks")?.let { l -> (0 until l.length()).map { l.optJSONObject(it)?.optString("name").orEmpty() } }.orEmpty().filter { it.isNotEmpty() }
    } catch (_: Exception) { emptyList() }

    /** La chaîne regardée ([channel], « ICI Télé ») est-elle l'un de ces réseaux (« ICI Radio-Canada Télé ») ? Tous ses mots doivent s'y trouver. */
    fun onNetwork(channel: String, networks: List<String>): Boolean {
        val want = plainTitle(channel).split(' ').filter { it.isNotEmpty() }
        return want.isNotEmpty() && networks.any { n -> plainTitle(n).split(' ').containsAll(want) }
    }

    /**
     * Réponse de TMDB (search/multi). Avec [query], on ne garde que les films et les séries dont le titre visible est bien
     * celui cherché (voir [tmdbMatches]). Sans [query] : le premier résultat qui a une image.
     */
    fun fromTmdb(text: String?, query: String = "", tv: Boolean = false): String =
        tmdbCandidates(text).let { all -> if (query.isEmpty()) all.firstOrNull() else tmdbMatches(all, query, tv).firstOrNull() }?.image.orEmpty()

    /**
     * Recherche sur TMDB en plusieurs temps. [cb] reçoit l'image (vide si rien n'est sûr) et une précision pour le relevé.
     *  1. La recherche par titre ; un résultat dont le titre visible est le bon est pris tel quel.
     *  2. Aucun titre visible ne correspond (film ou série doublés, connus de TMDB sous un autre titre) : on lit la fiche
     *     complète des trois premiers résultats et on compare avec tous leurs titres, d'origine, traduits et par pays.
     *  3. Plusieurs séries portent ce titre et l'on regarde une chaîne de télé : celle que diffuse cette chaîne l'emporte.
     */
    private fun tmdbFind(term: String, channel: String, key: String, cb: (String, String) -> Unit) {
        val k = Uri.encode(key)
        fun detail(c: Tmdb, done: (String?) -> Unit) =
            Covers.text("https://api.themoviedb.org/3/${c.type}/${c.id}?language=fr-CA&append_to_response=alternative_titles,translations&api_key=$k", done)
        Covers.text("https://api.themoviedb.org/3/search/multi?query=${Uri.encode(term)}&include_adult=false&language=fr-CA&api_key=$k") { text ->
            val all = tmdbCandidates(text)
            val direct = tmdbMatches(all, term, channel.isNotEmpty())
            val series = direct.filter { it.type == "tv" }.take(3)
            when {
                direct.isEmpty() -> {
                    val tries = all.take(3)
                    fun next(i: Int) {
                        if (i >= tries.size) { cb("", ""); return }
                        detail(tries[i]) { d -> if (tmdbTitles(d).any { sameTitle(term, it) }) cb(tries[i].image, " · " + tr("titre original :") + " " + tmdbOriginal(d)) else next(i + 1) }
                    }
                    next(0)
                }
                channel.isNotEmpty() && series.size > 1 -> {
                    fun next(i: Int) {
                        if (i >= series.size) { cb(direct[0].image, ""); return }
                        detail(series[i]) { d -> if (onNetwork(channel, tmdbNetworks(d))) cb(series[i].image, " · " + tr("diffusé par") + " " + channel) else next(i + 1) }
                    }
                    next(0)
                }
                else -> cb(direct[0].image, "")
            }
        }
    }

    fun fromYoutube(text: String?): String = try {
        val item = JSONObject(text ?: "").optJSONArray("items")?.optJSONObject(0)
        // L'identifiant de la vidéo donne la miniature 16:9 ; celles que liste la réponse ont des bandes noires.
        item?.optJSONObject("id")?.optString("videoId")?.takeIf { it.length == 11 }?.let { youtubeThumb(it) } ?: item?.optJSONObject("snippet")?.optJSONObject("thumbnails")
            ?.let { t -> (t.optJSONObject("high") ?: t.optJSONObject("medium") ?: t.optJSONObject("default"))?.optString("url") }.orEmpty()
    } catch (_: Exception) { "" }

    /** Page de résultats de YouTube : la première vidéo trouvée (repli sans clé, quand le lecteur ne donne que le titre). */
    fun fromYoutubePage(html: String?): String =
        Regex("\"videoId\":\"([A-Za-z0-9_-]{11})\"|videoId\\\\x22:\\\\x22([A-Za-z0-9_-]{11})").find(html ?: "")
            ?.let { youtubeThumb(it.groupValues[1].ifEmpty { it.groupValues[2] }) }.orEmpty()

    /** Premier artiste d'un crédit (« A, B », « A feat. B », « A & B ») : on essaie le nom entier, puis celui-là. */
    fun artistNames(artist: String): List<String> =
        listOf(artist.trim(), artist.split(Regex("\\s*[,;/]\\s*|\\s+(?:feat\\.?|ft\\.?|featuring|avec|with|x|&|et|and)\\s+", RegexOption.IGNORE_CASE))[0].trim()).filter { it.length >= 2 }.distinct()

    /**
     * Photo de l'artiste dans une réponse de recherche de Deezer : le premier résultat qui porte bien le nom [name]
     * (la recherche est approximative) et qui a une vraie photo (Deezer renvoie une silhouette grise sinon).
     */
    fun fromDeezerArtist(text: String?, name: String): String = try {
        val want = Sports.norm(name)
        val r = JSONObject(text ?: "").optJSONArray("data") ?: JSONArray()
        (0 until r.length()).mapNotNull { r.optJSONObject(it) }.firstOrNull { Sports.norm(it.optString("name")) == want }
            ?.let { it.optString("picture_xl").ifEmpty { it.optString("picture_big") } }?.takeIf { "/artist//" !in it }.orEmpty()
    } catch (_: Exception) { "" }

    /** Essai de la clé TMDB sur un film connu : [cb] reçoit le code HTTP (200 = clé acceptée) et si une affiche est revenue. */
    fun testTmdb(cb: (Int, Boolean) -> Unit) {
        val k = App.instance.config.tmdbKey
        if (k.isEmpty()) { cb(-1, false); return }
        Covers.textCode("https://api.themoviedb.org/3/search/multi?query=Inception&language=fr-CA&api_key=${Uri.encode(k)}") { text, code -> cb(code, fromTmdb(text, "Inception").isNotEmpty()) }
    }

    /**
     * Adresse de l'affiche pour [e] ([cb] reçoit une chaîne vide s'il n'y en a pas). Répond tout de suite quand
     * Home Assistant donne l'image ou que l'affiche est déjà connue ; sinon après la recherche.
     */
    fun find(e: EntityState, cb: (String) -> Unit) {
        val w = what(e)
        val cfg = App.instance.config
        // Musique : la photo de l'artiste plutôt que la pochette ; sans photo trouvée, on retombe sur l'image habituelle.
        if (!w.video && !w.youtube && w.artist.length >= 2 && cfg.posterSearch && !cfg.demo) {
            val key = "a|" + w.artist.lowercase()
            found[key]?.let { if (it.isNotEmpty()) { cb(it); return } else { cover(e, w, cb); return } }
            pending[key]?.let { it.add { url -> if (url.isNotEmpty()) cb(url) else cover(e, w, cb) }; return }
            pending[key] = arrayListOf({ url -> if (url.isNotEmpty()) cb(url) else cover(e, w, cb) })
            val names = artistNames(w.artist)
            fun next(i: Int) {
                if (i >= names.size) { found[key] = ""; pending.remove(key)?.forEach { it("") }; return }
                Covers.text("https://api.deezer.com/search/artist?limit=5&q=" + Uri.encode(names[i])) { text ->
                    val url = fromDeezerArtist(text, names[i])
                    if (url.isEmpty()) next(i + 1)
                    else { if (found.size > 300) found.clear(); found[key] = url; PlayLog.record(e, w, tr("photo de l'artiste")); pending.remove(key)?.forEach { it(url) } }
                }
            }
            next(0)
            return
        }
        cover(e, w, cb)
    }

    /** L'image habituelle : celle de Home Assistant, la vignette YouTube, puis la recherche par titre. */
    private fun cover(e: EntityState, w: What, cb: (String) -> Unit) {
        val pic = e.attrs.str("entity_picture")
        if (pic.isNotEmpty()) { PlayLog.record(e, w, "Home Assistant"); cb(pic); return }
        if (w.youtube) youtubeId(w.contentId)?.let { PlayLog.record(e, w, "YouTube"); cb(youtubeThumb(it)); return }
        val cfg = App.instance.config
        if (!cfg.posterSearch || cfg.demo || w.term.length < 2) { PlayLog.record(e, w, "—"); cb(""); return }
        val key = searchKey(w)
        restore()
        // Affiche refusée à la main (relevé de la page web) : on ne cherche plus ce titre ; le logo de la chaîne, ou rien.
        if (key in cfg.posterRejected) { PlayLog.record(e, w, tr("affiche refusée")); cb(Channels.logo(w.contentId)); return }
        // Une recherche restée sans affiche est retentée après quelques heures : le service était peut-être injoignable.
        missed[key]?.let { if (System.currentTimeMillis() - it > RETRY_MS) { missed.remove(key); found.remove(key) } }
        found[key]?.let { PlayLog.record(e, w, from[key].orEmpty(), it); cb(it); return }
        pending[key]?.let { it.add(cb); return }
        pending[key] = arrayListOf(cb)
        val q = Uri.encode(w.term)
        // Étapes : nom de la source (pour le relevé), adresse, lecture de la réponse.
        val steps = ArrayList<Pair<String, ((String, String) -> Unit) -> Unit>>()
        fun simple(name: String, url: String, read: (String?) -> String) = steps.add(name to { cb2 -> Covers.text(url) { cb2(read(it), "") } })
        if (w.youtube) {
            // Sans l'identifiant de la vidéo, on cherche le titre et la chaîne sur YouTube.
            val k = cfg.youtubeKey
            if (k.isNotEmpty()) simple(tr("YouTube (clé)"), "https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&maxResults=1&q=$q&key=${Uri.encode(k)}", ::fromYoutube)
            // Sans clé (ou si elle échoue) : la page de recherche de YouTube, lue comme le ferait un navigateur.
            simple("YouTube", "https://www.youtube.com/results?search_query=$q", ::fromYoutubePage)
        } else if (w.video) {
            val k = cfg.tmdbKey
            // Le titre complet d'abord, puis la série seule quand le titre contient aussi l'épisode.
            for (term in w.terms) {
                val t = Uri.encode(term)
                if (k.isNotEmpty()) steps.add("TMDB" to { cb2 -> tmdbFind(term, w.channel, k, cb2) })
                simple("TVmaze", "https://api.tvmaze.com/singlesearch/shows?q=$t") { fromTvmaze(it, term) }
            }
            // Une chaîne de télé en direct ne passe pas par iTunes : il renverrait un film au titre voisin.
            if (w.channel.isEmpty()) simple("iTunes", "https://itunes.apple.com/search?term=$q&media=movie&limit=1") { fromItunes(it, w.term) }
        } else {
            simple("iTunes", "https://itunes.apple.com/search?term=$q&media=music&entity=song&limit=1") { fromItunes(it) }
            simple("iTunes", "https://itunes.apple.com/search?term=$q&media=podcast&limit=1") { fromItunes(it) }
        }
        fun done(url: String, source: String) {
            if (found.size > 300) { found.clear(); from.clear(); missed.clear() }
            found[key] = url; from[key] = source
            if (url.isEmpty() || Channels.isLogo(url)) missed[key] = System.currentTimeMillis()
            keep(key, url, source)
            PlayLog.record(e, w, source, url)
            pending.remove(key)?.forEach { it(url) }
        }
        fun next(i: Int) {
            if (i >= steps.size) {
                // Dernier recours pour la télé en direct : le logo de la chaîne.
                val logo = Channels.logo(w.contentId)
                if (logo.isNotEmpty()) done(logo, tr(if (Channels.isPlate(logo)) "nom de la chaîne" else "logo de la chaîne")) else done("", tr("aucune affiche"))
                return
            }
            steps[i].second { url, note -> if (url.isNotEmpty()) done(url, steps[i].first + note) else next(i + 1) }
        }
        // Un match : deux équipes d'une même ligue dans le titre. On le vérifie avant la recherche par titre, qui
        // renverrait volontiers l'affiche d'une émission sans rapport.
        if (w.video && !w.youtube) Sports.find(listOf(w.title, w.series, w.artist).joinToString(" ")) { pair -> if (pair.isNotEmpty()) done(pair, tr("logos d'équipes")) else next(0) }
        else next(0)
    }
}

/**
 * Chaînes de télé : Télé Fibe donne le code de la chaîne (« RDSHD ») comme identifiant de contenu. On en tire un nom
 * lisible et un logo, pris dans une collection publique de logos de chaînes canadiennes (tv-logo/tv-logos). Une chaîne
 * absente de cette collection est dessinée : son nom, sur une plaque.
 */
object Channels {
    private const val BASE = "https://raw.githubusercontent.com/tv-logo/tv-logos/main/countries/canada/"
    private const val PLATE = "channel:"

    /** Code sans « HD » → nom affiché. Complétée au fil de ce que montre le relevé. */
    private val NAMES = mapOf(
        "RDS" to "RDS", "RDS2" to "RDS 2", "RDSI" to "RDS Info", "RDSINFO" to "RDS Info",
        "TVA" to "TVA", "CFTM" to "TVA", "TVAQH" to "TVA", "TVAQ" to "TVA", "TVASP" to "TVA Sports", "TVAS" to "TVA Sports", "TVASH" to "TVA Sports", "TVASPORTS" to "TVA Sports",
        "SRC" to "ICI Télé", "CBFT" to "ICI Télé", "ICITELE" to "ICI Télé", "ICIQH" to "ICI Télé", "ICIQ" to "ICI Télé", "RDI" to "ICI RDI",
        "ARTV" to "ICI ARTV", "EXPLORA" to "ICI Explora", "TSN" to "TSN", "SN" to "Sportsnet", "NVQB" to "Noovo", "NOOVO" to "Noovo", "TEL" to "Télé-Québec",
        "MET" to "MétéoMédia", "MET-Q" to "MétéoMédia", "LCN" to "LCN", "CBC" to "CBC", "CBMT" to "CBC",
    )

    /** Nom de chaîne → fichier de la collection. Le nom saisi dans les réglages pour un code inconnu passe aussi par ici. */
    private val LOGOS: Map<String, String> by lazy {
        mapOf("RDS" to "rds", "RDS 2" to "rds-2", "RDS Info" to "rds-info", "TVA" to "tva", "TVA Sports" to "tva-sports", "TVA Sports 2" to "tva-sports-2", "TVA Sports 3" to "tva-sports-3",
            "ICI Télé" to "ici-tele", "ICI Radio-Canada" to "ici-tele", "ICI Radio-Canada Télé" to "ici-tele", "Radio-Canada" to "ici-tele", "SRC" to "ici-tele",
            "ICI RDI" to "ici-rdi", "RDI" to "ici-rdi", "ICI ARTV" to "ici-artv", "ARTV" to "ici-artv", "ICI Explora" to "ici-explora", "Explora" to "ici-explora",
            "LCN" to "lcn", "MétéoMédia" to "meteo-media", "Météo Média" to "meteo-media", "Canal D" to "canal-d", "Canal M" to "canal-m", "Z" to "z", "Ztélé" to "z", "Z Télé" to "z",
            "VRAK" to "vrak", "Casa" to "casa", "Évasion" to "evasion", "Historia" to "historia", "Séries+" to "series-plus", "Séries Plus" to "series-plus", "Addik" to "addik-tv", "addikTV" to "addik-tv",
            "Prise 2" to "prise-2", "Unis TV" to "unis-tv", "Unis" to "unis-tv", "Zeste" to "zeste", "Moi et cie" to "moi-et-cie", "Investigation" to "investigation", "Vie" to "vie", "Yoopa" to "yoopa",
            "Télétoon" to "teletoon", "Télémagino" to "telemagino", "La Chaîne Disney" to "disney-la-chaine", "Cinépop" to "cine-pop", "Super Écran 1" to "super-ecran-1", "Super Écran 2" to "super-ecran-2",
            "Super Écran 3" to "super-ecran-3", "Super Écran 4" to "super-ecran-4", "TV5" to "tv-5", "TFO" to "tfo", "AMI-télé" to "ami-tele",
            "CBC" to "cbc-television", "CBC News Network" to "cbc-news-network", "CTV" to "ctv", "CTV 2" to "ctv-2", "CTV News" to "ctv-news", "Global" to "global", "City" to "city-tv", "Citytv" to "city-tv",
            "TSN" to "tsn", "TSN 2" to "tsn-2", "TSN 3" to "tsn-3", "TSN 4" to "tsn-4", "TSN 5" to "tsn-5", "Sportsnet" to "sportsnet", "Sportsnet One" to "sportsnet-one", "Sportsnet 360" to "sportsnet-360",
            "CP24" to "cp24", "CPAC" to "cpac", "The Weather Network" to "the-weather-network", "APTN" to "aptn", "TVO" to "tvo", "YTV" to "ytv", "Treehouse" to "treehouse", "TLC" to "tlc", "HGTV" to "hgtv",
            "W Network" to "w-network", "Food Network" to "food-network", "Showcase" to "showcase", "Family" to "family", "Animal Planet" to "animal-planet", "BNN Bloomberg" to "bnn-bloomberg",
        ).entries.associate { Posters.plainTitle(it.key) to it.value }
    }

    /** Un code de chaîne : quelques lettres ou chiffres en majuscules, parfois un trait (pas une adresse, pas un identifiant YouTube). */
    fun code(contentId: String): String? = contentId.trim().takeIf { Regex("^[A-Z][A-Z0-9+-]{1,9}$").matches(it) }?.removeSuffix("HD")?.removeSuffix("4K")?.trimEnd('-')?.takeIf { it.length >= 2 }

    /** Noms et numéros saisis dans les réglages : {code: {name, number}}. Vide hors de l'application (tests). */
    var custom: () -> JSONObject = { try { JSONObject(App.instance.config.fibeChannels) } catch (_: Throwable) { JSONObject() } }

    fun name(contentId: String): String = code(contentId)?.let { c -> custom().optJSONObject(c)?.optString("name")?.takeIf { it.isNotBlank() } ?: NAMES[c] ?: c }.orEmpty()

    /** Numéro de la chaîne chez l'abonné (saisi dans les réglages : l'application ne le transmet pas). */
    fun number(contentId: String): String = code(contentId)?.let { custom().optJSONObject(it)?.optString("number")?.trim() }.orEmpty()

    /** « RDS · chaîne 1125 », ou le nom seul sans numéro connu. */
    fun label(contentId: String): String = listOf(name(contentId), number(contentId).takeIf { it.isNotEmpty() }?.let { tr("chaîne") + " " + it }.orEmpty()).filter { it.isNotEmpty() }.joinToString("  ·  ")

    /** Adresse du logo, suivie du nom de la chaîne (après « # ») ; à défaut de logo connu, une plaque à son nom. Vide si ce n'est pas une chaîne. */
    fun logo(contentId: String): String {
        val c = code(contentId) ?: return ""
        val name = name(contentId)
        val file = LOGOS[Posters.plainTitle(name)] ?: NAMES[c]?.let { LOGOS[Posters.plainTitle(it)] }
        return if (file == null) PLATE + name else BASE + file + "-ca.png#" + java.net.URLEncoder.encode(name, "UTF-8")
    }

    fun isLogo(url: String) = url.startsWith(BASE) || isPlate(url) || url.startsWith("teams:")
    /** Une plaque dessinée par la tablette. */
    fun isPlate(url: String) = url.startsWith(PLATE)
    /** Un logo tiré de la collection : il a besoin d'air autour de lui. */
    fun isFile(url: String) = url.startsWith(BASE)
    /** Nom à dessiner sur la plaque : celui d'une plaque, ou celui d'un logo qu'on n'a pas pu charger. */
    fun plateName(url: String): String = if (isPlate(url)) url.removePrefix(PLATE) else try { java.net.URLDecoder.decode(url.substringAfter('#', ""), "UTF-8") } catch (_: Exception) { "" }
}

/** Icône « télé » du bandeau : visible quand un lecteur joue, avec leur nombre s'il y en a plusieurs. La toucher montre les affiches. */
class NowPlayingChip(ctx: Context) : android.widget.FrameLayout(ctx) {
    private var onOpen: () -> Unit = {}
    private val badge = ctx.label(12f, Skin.badge(ctx).second, true).apply {
        gravity = android.view.Gravity.CENTER
        background = Skin.badge(ctx).first
        setPadding(ctx.dp(5), 0, ctx.dp(5), 0)
        minWidth = ctx.dp(20)
        visibility = View.GONE
    }

    init { cornerBadge(badge) }

    init {
        addView(ImageView(ctx).apply {
            setImageResource(R.drawable.ic_tv)
            tintHeaderIcon(this, !Skin.cover, "playing")
        }, LayoutParams(ctx.dp(if (Skin.cover) 25 else 30), ctx.dp(if (Skin.cover) 25 else 30), android.view.Gravity.CENTER))
        Skin.headerButton(ctx, !Skin.cover, "playing")?.let { background = it }
        addView(badge, LayoutParams(LayoutParams.WRAP_CONTENT, ctx.dp(20), android.view.Gravity.TOP or android.view.Gravity.END))
        contentDescription = tr("En lecture")
        visibility = View.GONE
        isClickable = true
        setOnClickListener { onOpen() }
    }

    fun set(count: Int, onOpen: () -> Unit) {
        this.onOpen = onOpen
        visibility = if (count > 0) View.VISIBLE else View.GONE
        badge.text = count.toString()
        badge.visibility = if (count > 1) View.VISIBLE else View.GONE
    }
}
