package com.homepanel.kiosk

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.Html
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date

/**
 * Informations de l'accueil : pointes d'électricité, alertes météo, pastilles personnalisées,
 * raccourcis et « Ce matin » (sources choisies dans la page web, ouvertes par une icône du bandeau).
 */
object HomeExtras {
    private val hm get() = SimpleDateFormat("HH:mm", I18n.locale)

    /**
     * Jours de calendrier entre [from] et [t] : 0 le même jour, 1 le lendemain. Arrondi, parce qu'un jour de changement d'heure
     * dure 23 ou 25 heures : divisées telles quelles, les ordures du lundi passaient pour celles du dimanche.
     */
    fun dayIndex(t: Long, from: Long): Int {
        fun day(x: Long) = java.util.Calendar.getInstance().apply { timeInMillis = x; set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis
        return Math.round((day(t) - day(from)) / 86_400_000.0).toInt()
    }

    /**
     * Dernières bonnes réponses des calendriers. Quand Home Assistant redémarre, les siens tardent à répondre : l'agenda, les
     * pointes et les collectes se vidaient pour un quart d'heure. On garde le texte reçu plutôt que ce qu'on en a tiré : relu
     * le lendemain, « demain » devient bien « aujourd'hui ».
     */
    class LastAnswers {
        private val good = HashMap<String, String>()
        private val fails = HashMap<String, Int>()

        private fun valid(text: String?) = text != null && text.trimStart().startsWith("[")

        /** Ce qu'il faut lire pour [key] : la réponse [text], sinon la dernière bonne (null s'il n'y en a jamais eu). */
        fun keep(key: String, text: String?): String? { if (text != null && valid(text)) good[key] = text; return good[key] }

        /**
         * Faut-il redemander [key] bientôt ? Oui si elle n'a pas répondu ([ok] faux), mais pas plus de [QUICK] fois de suite : un
         * calendrier supprimé ne répondra plus jamais, et chaque relève redemande tout le reste.
         */
        fun retry(key: String, ok: Boolean): Boolean {
            if (ok) { fails.remove(key); return false }
            val n = (fails[key] ?: 0) + 1
            fails[key] = n
            return n <= QUICK
        }
        fun retry(key: String, text: String?): Boolean = retry(key, valid(text))

        companion object { const val QUICK = 5 }
    }

    /** Prévisions quotidiennes gardées d'une relève précédente, sans les jours passés. [today] : « 2026-12-11 ». */
    fun fromToday(daily: JSONArray?, today: String): JSONArray? = daily?.let { a ->
        JSONArray().also { out -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { if (it.optString("datetime").take(10) >= today) out.put(it) } }
    }

    /** Quantité de pluie ou de neige, dans l'unité de la source (« 2,5 mm », « 0,04 in ») : un pouce vaut 25 mm, une seule décimale l'écrirait « 0 ». */
    fun rainText(amount: Double, unit: String): String =
        (if (unit == "in") String.format(I18n.locale, "%.2f", amount) else Present.num(amount)) + " " + unit.ifEmpty { "mm" }

    // ------------------------------------------------------------ pointes d'électricité

    /** Pointe (début, fin) en millisecondes. */
    class Peak(val start: Long, val end: Long)

    /** « Pointe en cours · fin 20:00 », « Pointe aujourd'hui 16:00–20:00 », « Pointe demain 06:00–10:00 ». */
    fun peakChips(peaks: List<Peak>): List<Present.Chip> {
        val now = System.currentTimeMillis()
        val today = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis
        val next = peaks.filter { it.end > now }.minByOrNull { it.start } ?: return emptyList()
        val fmt = hm
        return listOf(when {
            next.start <= now -> Present.Chip(R.drawable.ic_bolt, tr("Pointe en cours") + " · " + tr("fin") + " " + fmt.format(Date(next.end)), 2, "peak")
            next.start < today + 86_400_000L -> Present.Chip(R.drawable.ic_bolt, tr("Pointe aujourd'hui") + " " + fmt.format(Date(next.start)) + "–" + fmt.format(Date(next.end)), 1, "peak")
            next.start < today + 2 * 86_400_000L -> Present.Chip(R.drawable.ic_bolt, tr("Pointe demain") + " " + fmt.format(Date(next.start)) + "–" + fmt.format(Date(next.end)), 1, "peak")
            else -> return emptyList()
        })
    }

    /**
     * Pointes à annoncer maintenant : celles qui commencent dans moins de [lead] ms, la plus proche d'abord. [last] : début de la
     * dernière annoncée, gardé sur la tablette (une heure plus lointaine que [lead] vient d'une horloge déréglée : on l'ignore).
     */
    fun duePeaks(peaks: List<Peak>, now: Long, lead: Long, last: Long): List<Peak> =
        peaks.filter { it.start > now && it.start - now <= lead && (it.start > last || last > now + lead) }.sortedBy { it.start }

    // ------------------------------------------------------------ alertes météo

    /** Niveau d'une alerte d'après le nom du capteur (Environnement Canada : warnings, watches, advisory, statements). */
    private fun alertKind(id: String): Triple<String, Int, String> = when {
        "warning" in id || "alerte" in id -> Triple(tr("Alerte météo"), 2, "⚠️")
        "watch" in id || "veille" in id -> Triple(tr("Veille météo"), 1, "⚠️")
        "advisory" in id || "avis" in id -> Triple(tr("Avis météo"), 1, "ℹ️")
        else -> Triple(tr("Bulletin météo"), 0, "ℹ️")
    }

    fun weatherChips(ids: List<String>, states: Map<String, EntityState>): List<Present.Chip> = ids.mapNotNull { id ->
        val n = states[id]?.state?.toDoubleOrNull()?.toInt() ?: return@mapNotNull null
        if (n <= 0) return@mapNotNull null
        val (label, level, emoji) = alertKind(id)
        Present.Chip(0, "$emoji $label" + if (n > 1) " ($n)" else "", level, "wx")
    }

    /** Texte des alertes en vigueur (attributs du capteur), pour la fenêtre de détail. */
    fun weatherDetails(ids: List<String>, states: Map<String, EntityState>): String {
        val sb = StringBuilder()
        for (id in ids) {
            val e = states[id] ?: continue
            val n = e.state.toDoubleOrNull()?.toInt() ?: 0
            if (n <= 0) continue
            sb.append("<b>").append(Html.escapeHtml(alertKind(id).first)).append("</b><br>")
            val a = e.attrs
            for (k in a.keys()) {
                if (k in setOf("attribution", "friendly_name", "icon", "unit_of_measurement", "state_class")) continue
                val v = a.opt(k)?.toString().orEmpty()
                if (v.isNotBlank()) sb.append("• ").append(Html.escapeHtml(v)).append("<br>")
            }
            sb.append("<br>")
        }
        return sb.toString()
    }

    // ------------------------------------------------------------ pastilles personnalisées

    /** Règles {entity, states:[…], text, color} : la pastille s'affiche quand l'entité est dans un de ces états. */
    /** Couleurs proposées pour une pastille personnalisée, en plus de neutre, orange et rouge. */
    val CHIP_COLORS = mapOf("yellow" to 0xFFFFD60A.toInt(), "green" to 0xFF34C759.toInt(), "teal" to 0xFF30B0C7.toInt(),
        "blue" to 0xFF0A84FF.toInt(), "purple" to 0xFFAF52DE.toInt(), "pink" to 0xFFFF375F.toInt())

    /** Texte lisible sur un fond de couleur : sombre sur une couleur claire, blanc sinon. */
    fun textOn(color: Int): Int {
        val lum = (0.299 * ((color shr 16) and 0xFF) + 0.587 * ((color shr 8) and 0xFF) + 0.114 * (color and 0xFF)) / 255.0
        return if (lum > 0.62) 0xFF1C1C1E.toInt() else 0xFFFFFFFF.toInt()
    }

    fun customChips(rules: JSONArray, states: Map<String, EntityState>): List<Present.Chip> {
        val out = ArrayList<Present.Chip>()
        for (i in 0 until rules.length()) {
            val r = rules.optJSONObject(i) ?: continue
            val e = states[r.optString("entity")] ?: continue
            val wanted = r.optJSONArray("states")?.let { a -> (0 until a.length()).map { a.optString(it).trim().lowercase() } } ?: emptyList()
            if (e.state.trim().lowercase() !in wanted) continue
            // Rouge et orange restent des niveaux d'alerte (ils passent devant) ; les autres couleurs sont décoratives.
            val name = r.optString("color")
            val level = when (name) { "red" -> 2; "orange" -> 1; else -> 0 }
            out.add(Present.Chip(0, r.optString("text").ifEmpty { e.name }, level, "custom", color = CHIP_COLORS[name]))
        }
        return out
    }

    // ------------------------------------------------------------ Ce matin

    /** Texte d'une source « entité » : son état, ou un de ses attributs texte (les nouvelles viennent des flux, voir [Feeds]). */
    fun sourceText(src: org.json.JSONObject, states: Map<String, EntityState>): String? {
        val e = states[src.optString("entity")] ?: return null
        val attr = src.optString("attribute")
        if (attr.isEmpty()) return e.state.takeIf { it != "unknown" && it != "unavailable" }
        return (e.attrs.opt(attr) as? String)?.takeIf { it.isNotBlank() }
    }

    /** Markdown simple (titres, gras, liens, puces) vers du texte mis en forme. Les liens restent du texte (kiosque). */
    fun markdown(md: String): CharSequence {
        val html = md.lines().joinToString("<br>") { line0 ->
            var line = Html.escapeHtml(line0).toString()
            line = line.replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
            line = line.replace(Regex("\\*\\*([^*]+)\\*\\*"), "<b>$1</b>")
            when {
                line.startsWith("### ") || line.startsWith("## ") -> "<b>" + line.trimStart('#', ' ') + "</b>"
                line.startsWith("- ") || line.startsWith("* ") -> "• " + line.substring(2)
                else -> line
            }
        }
        @Suppress("DEPRECATION")
        return Html.fromHtml(html)
    }

    /** Icône « Ce matin » du bandeau (comme la cloche) : visible pendant la plage horaire, point bleu tant que le contenu n'a pas été lu. */
    class MorningButton(ctx: Context) : android.widget.FrameLayout(ctx) {
        private val dot = View(ctx).apply { background = oval(0xFF0A84FF.toInt()); visibility = View.GONE }

        init {
            addView(android.widget.ImageView(ctx).apply {
                setImageResource(R.drawable.ic_morning)
                tintHeaderIcon(this, false, "morning")
            }, LayoutParams(ctx.dp(30), ctx.dp(30), Gravity.CENTER))
            addView(dot, LayoutParams(ctx.dp(11), ctx.dp(11), Gravity.TOP or Gravity.END))
            setPadding(ctx.dp(5), ctx.dp(4), ctx.dp(5), ctx.dp(4))
            isClickable = true
            background = Skin.headerButton(ctx, false, "morning") ?: android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Skin.fg(0x33)), null, oval(Skin.ink))
            contentDescription = tr("Ce matin")
            visibility = View.GONE
        }

        fun set(visible: Boolean, unread: Boolean) {
            visibility = if (visible) View.VISIBLE else View.GONE
            dot.visibility = if (unread) View.VISIBLE else View.GONE
        }
    }

    /** Source « flux de nouvelles » : {type:"rss", title, url, count}. Sinon : texte d'une entité {entity, attribute, title}. */
    fun isFeed(s: org.json.JSONObject) = s.optString("type") == "rss"

    /** Empreinte du contenu (textes + titres des flux déjà lus), pour savoir s'il a changé depuis la dernière lecture. */
    fun morningHash(sources: JSONArray, states: Map<String, EntityState>): Int =
        (0 until sources.length()).mapNotNull { i ->
            val s = sources.optJSONObject(i) ?: return@mapNotNull null
            if (isFeed(s)) Feeds.cached(s.optString("url"))?.items?.take(s.optInt("count", 8))?.joinToString("|") { it.title }
            else sourceText(s, states)
        }.joinToString("\n").hashCode()

    fun hasMorning(sources: JSONArray, states: Map<String, EntityState>): Boolean =
        (0 until sources.length()).any { i -> sources.optJSONObject(i)?.let { if (isFeed(it)) it.optString("url").isNotEmpty() else sourceText(it, states) != null } == true }

    // ------------------------------------------------------------ raccourcis

    /** Bouton de raccourci : icône + nom (script, scène, bouton). */
    fun shortcut(ctx: Context, id: String, e: EntityState?, onTap: (TextView) -> Unit): TextView = ctx.label(16f, Skin.ink).apply {
        text = e?.name ?: id.substringAfter('.').replace('_', ' ')
        typeface = Skin.medium
        gravity = Gravity.CENTER_VERTICAL
        maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        ctx.getDrawable(Present.icon(id, e))?.mutate()?.let { d ->
            val s = ctx.dp(20); d.setBounds(0, 0, s, s); d.setTint(Skin.ink); setCompoundDrawables(d, null, null, null)
        }
        compoundDrawablePadding = ctx.dp(10)
        setPadding(ctx.dp(18), ctx.dp(14), ctx.dp(22), ctx.dp(14))
        background = Skin.card(ctx, ctx.dpf(18))
        if (Skin.gauges) {
            // Tableau de bord : un gros bouton carré, étiquette en majuscules sur deux lignes au plus.
            text = text.toString().uppercase(I18n.locale); typeface = Skin.bold; textSize = 14f; letterSpacing = 0.06f
            gravity = Gravity.CENTER; maxLines = 2; setCompoundDrawables(null, null, null, null)
            width = ctx.dp(132); height = ctx.dp(74); setPadding(ctx.dp(10), ctx.dp(6), ctx.dp(10), ctx.dp(6))
            background = Skin.chip(ctx, 0).first; setTextColor(Skin.ink)
        }
        isClickable = true
        setOnClickListener { onTap(this) }
    }
}
