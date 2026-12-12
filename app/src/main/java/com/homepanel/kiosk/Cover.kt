package com.homepanel.kiosk

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar

/**
 * Couverture de l'accueil en bande dessinée, comme le tableau de bord « Comic Book » de Home Assistant : le nom de la maison
 * dans un cartouche doré (neige et bonnet à Noël), le ruban de l'édition à côté, le numéro du jour et le prix entre deux
 * filets, une bulle de bienvenue, les avatars de la famille et, pour les alertes, un « Flash spécial ! ».
 */
object Cover {
    /** Titre de la couverture : le nom donné à la maison dans Home Assistant (Paramètres › Système › Général). */
    fun house(name: String?): String = name?.trim()?.takeIf { it.isNotEmpty() } ?: tr("Maison")

    /** « N° 340 · DIMANCHE 6 DÉCEMBRE 2026 » : le numéro de l'édition est le jour de l'année. */
    fun issue(c: Calendar): String {
        val date = SimpleDateFormat(if (I18n.english) "EEEE, MMMM d, yyyy" else "EEEE d MMMM yyyy", I18n.locale).format(c.time)
        return tr("N°") + " " + c.get(Calendar.DAY_OF_YEAR) + " · " + date.uppercase(I18n.locale)
    }

    private val CURRENCIES = mapOf("CAD" to "$", "USD" to "$", "AUD" to "$", "NZD" to "$", "MXN" to "$", "EUR" to "€", "GBP" to "£", "JPY" to "¥", "CHF" to "CHF", "SEK" to "kr", "NOK" to "kr", "DKK" to "kr", "PLN" to "zł")

    /** Symbole d'une monnaie écrite par un capteur (« CAD », « € »…), ou null si [unit] n'en est pas une. */
    fun currency(unit: String): String? = unit.trim().let { CURRENCIES[it.uppercase()] ?: it.takeIf { s -> s in CURRENCIES.values } }

    /** « 4,35 $ » ou « $4.35 » : le coût que donne [e]. Sans capteur, ou s'il ne répond pas, la couverture est gratuite. */
    fun price(e: EntityState?): String {
        val v = e?.state?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return tr("0,00 $")
        val unit = e.attrs.str("unit_of_measurement").trim()
        val symbol = currency(unit) ?: unit.ifEmpty { "$" }
        val n = String.format(I18n.locale, "%.2f", v)
        return if (I18n.english && symbol.length == 1) (if (v < 0) "-" else "") + symbol + n.removePrefix("-") else "$n $symbol"
    }

    /** Initiale d'un avatar sans photo : la première lettre du prénom. */
    fun initial(name: String): String = name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "?"

    /** Ruban de l'édition : « 🎄 ÉDITION DE NOËL », ou rien sans thème. */
    fun edition(theme: Themes.Theme?): String = if (theme == null) "" else theme.emoji + " " + Themes.edition(theme).uppercase(I18n.locale)

    /** Couleurs du ruban (fond, encre) : celles du tableau de bord de Home Assistant pour les fêtes. */
    fun ribbonColors(key: String?): Pair<Int, Int> {
        val dark = 0xFF16181D.toInt(); val white = 0xFFFFFFFF.toInt()
        val c = RIBBONS[key] ?: 0xFFC8102E
        return c.toInt() to (if (key in DARK_TEXT) dark else white)
    }
    private val RIBBONS = mapOf(
        "noel" to 0xFFC8102E, "jour_an" to 0xFF1B2A6B, "st_valentin" to 0xFFE0407A, "paques" to 0xFFB8E6A1, "fete_meres" to 0xFFD0508C,
        "fete_peres" to 0xFF2F5A9E, "st_jean" to 0xFF003DA5, "canada" to 0xFFD52B1E, "action_grace" to 0xFFA0522D, "halloween" to 0xFFFF7518,
        "independance_us" to 0xFFB22234, "hanoukka" to 0xFF1F4FA8, "an_lunaire" to 0xFFD4202C, "st_patrick" to 0xFF169B62,
        "printemps" to 0xFF3F9B4F, "ete" to 0xFFF2A516, "automne" to 0xFFC0602B, "hiver" to 0xFF2F6DB5,
    )
    private val DARK_TEXT = setOf("paques", "halloween", "ete")

    /** Neige et bonnet sur le titre : seulement pour Noël, comme dans Home Assistant. */
    fun festive(themeKey: String?) = themeKey == "noel"

    /** Ce que dit la bulle d'un avatar touché. [where] : la pièce d'un capteur de présence (ESPresense…), sinon vide. */
    fun whereabouts(name: String, home: Boolean, where: String): String = when {
        !home -> name + " " + tr("n'est pas là")
        where.isNotEmpty() -> name + " " + tr("est là !") + " (" + where + ")"
        else -> name + " " + tr("est là !")
    }

    /** La pièce donnée par un capteur de présence : son état quand ce n'est ni « home » ni « on ». */
    fun room(state: String): String {
        val s = state.trim()
        return if (s.lowercase() in setOf("home", "on", "true", "maison", "1")) "" else s.replace('_', ' ')
    }

    /** Autocollant d'une rangée : tampon rouge ([stamp]) ou bulle blanche (rouge si [alert]). */
    data class Sticker(val text: String, val stamp: Boolean, val alert: Boolean = false)

    private val OPENINGS = setOf("door", "window", "garage_door", "opening", "gate")

    /**
     * Cartouche du haut d'une pièce, comme dans le tableau de bord : « Pendant ce temps… quelqu'un est là · 2 lumières
     * allumées » (présence et lumières de la pièce) ; null si la pièce n'a ni l'une ni les autres. Un appareil qui ne répond pas
     * ne permet pas de dire « personne en vue » ni « tout est éteint » : il ne compte pas.
     */
    fun roomLine(ids: List<String>, st: Map<String, EntityState>): String? {
        val parts = ArrayList<String>()
        val occ = ids.mapNotNull { st[it] }.filter { it.domain == "binary_sensor" && !it.silent && it.attrs.optString("device_class") in setOf("motion", "occupancy", "presence") }
        if (occ.isNotEmpty()) parts += if (occ.any { it.state == "on" }) tr("quelqu'un est là") else tr("personne en vue")
        val lights = ids.mapNotNull { st[it] }.filter { it.domain == "light" && !it.silent }
        val on = lights.count { it.state == "on" }
        if (lights.isNotEmpty()) parts += when (on) { 0 -> tr("tout est éteint"); 1 -> "1 " + tr("lumière allumée"); else -> "$on " + tr("lumières allumées") }
        return if (parts.isEmpty()) null else tr("Pendant ce temps…") + " " + parts.joinToString(" · ")
    }

    /** Tampon « Ouvert ! » des portes, fenêtres et serrures ouvertes ; bulle de l'aspirateur selon ce qu'il fait. */
    fun sticker(e: EntityState?): Sticker? {
        if (e == null) return null
        val dc = e.attrs.str("device_class")
        return when (e.domain) {
            "lock" -> if (e.state == "unlocked" || e.state == "open" || e.state == "opening") Sticker(tr("Ouvert !"), true) else null
            "binary_sensor" -> if (dc in OPENINGS && e.state == "on") Sticker(tr("Ouvert !"), true) else null
            "cover" -> if (dc in setOf("garage", "door", "gate") && (e.state == "open" || e.state == "opening")) Sticker(tr("Ouvert !"), true) else null
            "vacuum" -> when (e.state) {
                "docked" -> Sticker(tr("Zzz…"), false)
                "cleaning" -> Sticker(tr("Ménage !"), false)
                "returning" -> Sticker(tr("Je rentre !"), false)
                "paused" -> Sticker(tr("Pause…"), false)
                "error" -> Sticker(tr("À l'aide !"), false, alert = true)
                "idle" -> Sticker(tr("Hmm ?"), false)
                else -> null
            }
            else -> null
        }
    }

    /** Onomatopées du toucher sur le titre. */
    val KAPOW = listOf("KAPOW !", "BAM !", "ZBLAF !", "SPLATCH !", "BOING !", "WIZZZ !", "TCHAC !", "BADABOUM !")
}

/** Cartouche doré du titre : contour d'encre, ombre franche ; à Noël, flocons blancs et bonnet en haut à gauche. */
class TitleBoxDrawable(private val fill: Int, private val ink: Int, private val strokePx: Float, private val shadowPx: Float,
                       private val festive: Boolean, private val d: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND }
    private val r = RectF()
    private val hat = Path()
    private val snowBig = dotsPaint(0xFFFFFFFF.toInt(), 16 * d, 1.5f * d)
    private val snowSmall = dotsPaint(0xFFFFFFFF.toInt(), 16 * d, 1.1f * d).also { it.shader.setLocalMatrix(Matrix().apply { setTranslate(8 * d, 8 * d) }) }
    override fun draw(c: Canvas) {
        val b = bounds
        paint.style = Paint.Style.FILL; paint.color = ink
        c.drawRect(b.left + shadowPx, b.top + shadowPx, b.right.toFloat(), b.bottom.toFloat(), paint)
        r.set(b.left.toFloat(), b.top.toFloat(), b.right - shadowPx, b.bottom - shadowPx)
        paint.color = fill; c.drawRect(r, paint)
        if (festive) {
            c.drawRect(r, snowBig); c.drawRect(r, snowSmall)
            // Bonnet de Noël (dessin de 44 × 36 du tableau de bord), posé dans le coin.
            val s = 0.62f * d; val ox = r.left + 2 * d; val oy = r.top
            c.save(); c.translate(ox, oy); c.scale(s, s)
            paint.strokeWidth = 2.5f / 0.62f * 0.8f
            hat.rewind(); hat.moveTo(5f, 27f); hat.cubicTo(9f, 10f, 22f, 2f, 36f, 9f); hat.cubicTo(31f, 13f, 31f, 19f, 33f, 23f); hat.close()
            fillStroke(c, 0xFFC8102E.toInt()) { c.drawPath(hat, paint) }
            fillStroke(c, 0xFFFFFFFF.toInt()) { c.drawRoundRect(2f, 24f, 30f, 33f, 4.5f, 4.5f, paint) }
            fillStroke(c, 0xFFFFFFFF.toInt()) { c.drawCircle(36f, 23f, 5f, paint) }
            c.restore()
        }
        paint.style = Paint.Style.STROKE; paint.strokeWidth = strokePx; paint.color = ink
        c.drawRect(r.left + strokePx / 2, r.top + strokePx / 2, r.right - strokePx / 2, r.bottom - strokePx / 2, paint)
    }
    private inline fun fillStroke(c: Canvas, color: Int, shape: () -> Unit) {
        paint.style = Paint.Style.FILL; paint.color = color; shape()
        paint.style = Paint.Style.STROKE; paint.color = ink; shape()
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

/** Deux filets, en haut et en bas : la ligne du numéro de la couverture. */
class RulesDrawable(private val color: Int, private val px: Float) : Drawable() {
    private val paint = Paint().apply { this.color = this@RulesDrawable.color }
    override fun draw(c: Canvas) {
        val b = bounds
        c.drawRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.top + px, paint)
        c.drawRect(b.left.toFloat(), b.bottom - px, b.right.toFloat(), b.bottom.toFloat(), paint)
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

/** Bulle de bande dessinée : coins arrondis, contour d'encre et une pointe en bas à gauche. */
class BubbleDrawable(private val fill: Int, private val ink: Int, private val strokePx: Float, private val radiusPx: Float, private val tailPx: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    private val tail = Path()
    private val r = RectF()
    override fun draw(c: Canvas) {
        val b = bounds; val h = strokePx / 2f
        r.set(b.left + h, b.top + h, b.right - h, b.bottom - tailPx - h)
        path.rewind()
        path.addRoundRect(r, radiusPx, radiusPx, Path.Direction.CW)
        if (tailPx > 0f) {
            val x0 = r.left + minOf(radiusPx, r.width() / 3) + tailPx * 0.4f
            tail.rewind(); tail.moveTo(x0, r.bottom - h * 2); tail.lineTo(x0 - tailPx * 0.5f, b.bottom - h); tail.lineTo(x0 + tailPx * 0.9f, r.bottom - h * 2); tail.close()
            path.op(tail, Path.Op.UNION)
        }
        paint.style = Paint.Style.FILL; paint.color = fill; c.drawPath(path, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = strokePx; paint.color = ink; c.drawPath(path, paint)
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

/** Avatar rond cerné d'encre : la photo (grisée et pâle si la personne est sortie) ou l'initiale ; une étoile si elle est là. */
private class AvatarView(ctx: Context, private val letter: String, private val home: Boolean) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = ctx.resources.displayMetrics.density
    private val star = BurstDrawable(Skin.accent, INK, 1.8f * d)
    private val grey = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f); postConcat(ColorMatrix().apply { setScale(0.85f, 0.85f, 0.85f, 1f) }) })
    private val shaderMatrix = Matrix()
    private var shader: BitmapShader? = null
    var photo: Bitmap? = null
        set(v) { field = v; shader = v?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }; invalidate() }

    override fun onDraw(c: Canvas) {
        val sh = 2.5f * d; val star0 = 13 * d
        val s = minOf(width - star0 / 2, height - star0 / 2).toFloat()
        val rad = (s - sh) / 2f - 1.5f * d
        val cx = rad + 1.5f * d; val cy = star0 / 2 + rad + 1.5f * d
        val faded = !home
        paint.reset(); paint.isAntiAlias = true
        paint.color = INK; if (faded) paint.alpha = 0x73
        c.drawCircle(cx + sh, cy + sh, rad, paint)
        val bmp = photo; val shader = shader
        if (bmp != null && shader != null) {
            val scale = 2 * rad / minOf(bmp.width, bmp.height)
            shaderMatrix.setScale(scale, scale)
            shaderMatrix.postTranslate(cx - bmp.width * scale / 2, cy - bmp.height * scale / 2)
            shader.setLocalMatrix(shaderMatrix)
            paint.shader = shader
            if (faded) { paint.colorFilter = grey; paint.alpha = 0x73 }
            c.drawCircle(cx, cy, rad, paint)
            paint.shader = null; paint.colorFilter = null
        } else {
            paint.color = if (home) Skin.accent else GREY; if (faded) paint.alpha = 0x73
            c.drawCircle(cx, cy, rad, paint)
            paint.color = INK; if (faded) paint.alpha = 0x73
            paint.textAlign = Paint.Align.CENTER; paint.typeface = Skin.titleFace ?: Skin.bold; paint.textSize = rad * 1.15f
            c.drawText(letter, cx, cy - (paint.descent() + paint.ascent()) / 2f, paint)
        }
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 3f * d; paint.color = INK; if (faded) paint.alpha = 0x73
        c.drawCircle(cx, cy, rad, paint)
        paint.style = Paint.Style.FILL
        if (home) { val z = (star0 * 2).toInt(); val x = (cx + rad * 0.72f - z / 2).toInt(); val y = (cy - rad * 0.72f - z / 2).toInt(); star.setBounds(x, y, x + z, y + z); star.draw(c) }
    }
    companion object { const val INK = 0xFF0B0D14.toInt(); const val GREY = 0xFF8C93AB.toInt() }
}

internal fun Context.bangers(size: Float, color: Int, text: String): TextView = label(size, color, true, text).apply {
    Skin.titleFace?.let { typeface = it; letterSpacing = 0.05f }
    isAllCaps = Skin.titleCaps; includeFontPadding = false
}

/** Petite bulle blanche en lettrage de bande dessinée (« Sorti ! », « Ma batterie ! »). */
private fun Context.miniBubble(text: String, ink: Int, tilt: Float): TextView = bangers(12f, ink, text).apply {
    background = BubbleDrawable(0xFFFFFFFF.toInt(), AvatarView.INK, dpf(2f), dpf(12f), 0f)
    setPadding(dp(7), dp(2), dp(7), dp(3)); rotation = tilt; maxLines = 1
}

/** Titre de l'accueil : le nom de la maison sur la couverture, sinon la salutation. */
internal fun MainActivity.homeTitle(): String =
    if (Skin.cover) Cover.house(if (cfg.demo) Demo.HOUSE else app.ha.locationName) else Themes.greeting(cfg, Calendar.getInstance().get(Calendar.HOUR_OF_DAY))

/** En-tête de la couverture : ruban à côté du titre, ligne du numéro et prix ; cartouche du titre (neige à Noël sur l'accueil). */
internal fun MainActivity.updateMasthead() {
    val home = roomIndex == MainActivity.HOME
    val theme = Themes.get(cfg.activeTheme)
    val festive = home && Cover.festive(theme?.key)
    val boxKey = "$festive|${Skin.key}"
    if (titleView.tag != boxKey) { Skin.titleBox(this, festive)?.let { titleView.background = it }; titleView.tag = boxKey }
    val ribbon = ribbonView ?: return
    val ed = if (home) Cover.edition(theme) else ""
    ribbon.visibility = if (ed.isEmpty()) View.GONE else View.VISIBLE
    if (ed.isNotEmpty() && ribbon.text != ed) {
        val (bg, ink) = Cover.ribbonColors(theme?.key)
        ribbon.text = ed; ribbon.setTextColor(ink); ribbon.background = Skin.ribbon(this, bg)
    }
    issueRow?.let { row ->
        row.visibility = if (home) View.VISIBLE else View.GONE
        (row.getChildAt(0) as? TextView)?.text = Cover.issue(Calendar.getInstance())
        (row.getChildAt(1) as? TextView)?.let { showPrice(it, Cover.price(app.ha.states[cfg.coverPrice].takeIf { cfg.coverPrice.isNotEmpty() })) }
    }
}

/** Ligne du numéro sous le titre : « N° 340 · DIMANCHE 6 DÉCEMBRE 2026 » entre deux filets, et le prix dans une étoile. */
internal fun MainActivity.buildIssueRow(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
    background = RulesDrawable(Skin.ink, dpf(2f)); setPadding(dp(4), dp(3), 0, dp(3))
    clipChildren = false; clipToPadding = false
    addView(label(14f, Skin.ink, false).apply { letterSpacing = 0.08f; isAllCaps = true; maxLines = 1; Skin.regular?.let { typeface = it } })
    // Le prix de la couverture, comme sur un vrai magazine : un coût de la maison, ou « 0,00 $ ».
    addView(bangers(15f, 0xFF16181D.toInt(), "").apply {
        background = Skin.burst(this@buildIssueRow); rotation = 8f; isAllCaps = false; showPrice(this, Cover.price(null))
    }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(10); topMargin = -dp(14); bottomMargin = -dp(14) })
}

/** Écrit le prix dans son étoile, élargie pour un long montant (le plein de l'étoile fait 60 % de sa largeur). */
private fun MainActivity.showPrice(v: TextView, text: String) {
    if (v.text.toString() == text) return
    v.text = text
    val side = maxOf(dp(20), (v.paint.measureText(text) * 0.36f).toInt())
    v.setPadding(side, dp(15), side, dp(15))
}

/** Cartouche d'une caméra en bande dessinée : « Pendant ce temps… Salon » (la pièce de la caméra), sinon null. */
internal fun MainActivity.meanwhile(cameraId: String): String? {
    if (!Skin.cover) return null
    val room = cfg.rooms.firstOrNull { it.find(cameraId) != null }?.name ?: return tr("Pendant ce temps…")
    return tr("Pendant ce temps…") + " " + room
}

/** Toucher le titre de la couverture : une onomatopée éclate un instant par-dessus. */
internal fun MainActivity.kapow() {
    val root = window.decorView as? FrameLayout ?: return
    val word = tr(Cover.KAPOW[(Calendar.getInstance().get(Calendar.MINUTE) + Calendar.getInstance().get(Calendar.HOUR_OF_DAY) + kapowCount++) % Cover.KAPOW.size])
    val loc = IntArray(2); titleView.getLocationInWindow(loc)
    val v = bangers(30f, 0xFF16181D.toInt(), word).apply {
        background = Skin.burst(this@kapow); setPadding(dp(38), dp(22), dp(38), dp(22)); rotation = 8f
    }
    root.addView(v, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = loc[0] + titleView.width / 3; topMargin = loc[1] - dp(6) })
    v.scaleX = 0.2f; v.scaleY = 0.2f; v.alpha = 0f
    v.animate().scaleX(1.15f).scaleY(1.15f).alpha(1f).setDuration(200).withEndAction {
        v.animate().scaleX(1f).scaleY(1f).setDuration(120).withEndAction {
            v.animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setStartDelay(700).setDuration(380).withEndAction { root.removeView(v) }
        }
    }
}

/** Place la bulle et les avatars en haut de l'accueil, puis le « Flash spécial ! » (rempli par les pastilles). */
internal fun MainActivity.addCover() {
    coverBox = null; coverAlert = null; coverKey = ""; coverAlertKey = ""
    if (!Skin.cover) return
    coverBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false }
        .also { content.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(10) }) }
    if (!priorityHome) coverAlert = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; clipChildren = false }
        .also { content.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }
    updateCover()
}

/** Bulle de bienvenue et avatars ; redessinés seulement quand l'un d'eux change. */
internal fun MainActivity.updateCover() {
    if (Skin.cover) updateMasthead()
    val box = coverBox ?: return
    val now = Calendar.getInstance()
    val st = app.ha.states
    if (!cfg.demo) app.ha.setCoverEntities(Avatars.wanted(cfg.persons, cfg.personPhotos, st))
    val people = cfg.persons.mapNotNull { id -> st[id]?.let { Avatars.Person.of(id, it, cfg, st) } }
    // Une présence injoignable ne veut pas dire que la personne est sortie.
    val mute = cfg.persons.filter { st[it]?.state == "unavailable" }.toSet()
    val greeting = Themes.greeting(cfg, now.get(Calendar.HOUR_OF_DAY))
    // Le titre de l'épisode, à côté du cartouche ; personne à la maison : la maison garde le fort.
    val away = Comic.away(cfg.persons.mapNotNull { st[it] })
    val armed = away && Comic.armed(st.values)
    val weather = st[cfg.weatherEntity].takeIf { cfg.weatherEntity.isNotEmpty() }
    val episode = Comic.episode(homeTitle(), away, activeGames().any { it.live }, weather?.state.orEmpty(), Comic.celsius(weather), now.get(Calendar.HOUR_OF_DAY), HomeText.nightNow())
    refreshFlash()
    updateNextEpisode()
    val key = greeting + "|" + episode + "|" + armed + "|" + people.joinToString { it.key } + "|" + mute.joinToString() + "|" + I18n.locale
    if (key == coverKey) return
    coverKey = key
    box.removeAllViews()

    // Cartouche narratif jaune, penché, comme « Pendant ce temps… » ; la main qui salue seulement hors des fêtes.
    val wave = Themes.get(cfg.activeTheme)?.wish == null && !greeting.endsWith("👋")
    val top = FlowLayout(this).apply { clipChildren = false; clipToPadding = false }
    top.addView(bangers(24f * Skin.textScale, AvatarView.INK, if (away) tr("La maison garde le fort…") else if (wave) "$greeting 👋" else greeting).apply {
        background = InkDrawable(0xFFFFD23F.toInt(), AvatarView.INK, dpf(2.5f), dpf(3f), dpf(4f))
        setPadding(dp(16), dp(7), dp(16 + 4), dp(7 + 4))
        rotation = -1.5f
    })
    top.addView(bangers(28f * Skin.textScale, 0xFFFFF3C4.toInt(), episode).apply {
        setShadowLayer(1f, dpf(3f), dpf(3f), AvatarView.INK); setPadding(dp(14), dp(6), dp(8), dp(6)); rotation = -1f
    })
    if (armed) top.addView(stamp(tr("Surveillance activée")))
    box.addView(top, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(6); marginStart = dp(4); bottomMargin = dp(4) })

    // Avatars : photo (grisée si sortie), étoile si la personne est là, bulles « Sorti ! » et « Ma batterie ! ».
    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM; clipChildren = false; clipToPadding = false }
    for (p in people) {
        val cell = FrameLayout(this).apply { clipChildren = false; clipToPadding = false }
        val face = AvatarView(this, Cover.initial(p.name), p.home)
        cell.addView(face, FrameLayout.LayoutParams(dp(68), dp(68), Gravity.BOTTOM or Gravity.START))
        Avatars.load(this, p.photoId, dp(112)) { bmp -> if (bmp != null) face.photo = bmp }
        if (!p.home && p.photoId !in mute) cell.addView(miniBubble(tr("Sorti !"), 0xFF16181D.toInt(), 6f),
            FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.START).apply { leftMargin = dp(34); rightMargin = -dp(40)
                topMargin = dp(if (p.battery == null) 10 else 70) }) // sous « Ma batterie ! », qui la cacherait
        p.battery?.let { lvl ->
            cell.addView(miniBubble(tr("Ma batterie !") + " " + lvl + " %", 0xFFC2362B.toInt(), -5f),
                FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.START).apply { leftMargin = -dp(18); rightMargin = -dp(40) })
        }
        // Un toucher : qui est là, et où, dans une bulle par-dessus la page (elle peut dépasser la case de l'avatar).
        cell.isClickable = true
        cell.setOnClickListener { sayAbove(cell, if (p.photoId in mute) p.name + I18n.colon + tr("Sans réponse") else Cover.whereabouts(p.name, p.home, p.where)) }
        row.addView(cell, LinearLayout.LayoutParams(dp(78), dp(92)).apply { marginEnd = dp(8) })
    }
    if (people.isNotEmpty()) box.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(2); marginStart = dp(4) })
}

/** Bulle blanche quelques secondes au-dessus de [anchor] (une seule à la fois). */
internal fun MainActivity.sayAbove(anchor: View, text: String) {
    val root = window.decorView as? FrameLayout ?: return
    (root.findViewWithTag<View>("bd-said"))?.let { root.removeView(it) }
    val v = bangers(16f, 0xFF16181D.toInt(), text).apply {
        tag = "bd-said"; background = BubbleDrawable(0xFFFFFFFF.toInt(), AvatarView.INK, dpf(2f), dpf(14f), dpf(10f))
        setPadding(dp(12), dp(5), dp(12), dp(5 + 10)); maxLines = 1
    }
    val loc = IntArray(2); anchor.getLocationInWindow(loc)
    root.addView(v, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = loc[0] + dp(6); topMargin = loc[1] - dp(26) })
    v.setOnClickListener { root.removeView(v) }
    v.postDelayed({ root.removeView(v) }, 3500)
}

/** Les alertes rouges des pastilles viennent de changer : le « Flash spécial ! » les reprend, avec les portes oubliées et les colis. */
internal fun MainActivity.updateCoverAlert(reds: List<Present.Chip>, open: (Present.Chip) -> Unit) { coverReds = reds; coverOpen = open; refreshFlash() }

internal fun MainActivity.refreshFlash() {
    if (coverAlert == null) return
    drawFlash(coverReds + flashExtras()) { c ->
        when (c.kind) {
            "parcel" -> openCenter()
            // Le réfrigérateur n'a pas de pastille « porte » sur l'accueil : le toucher ouvre alors sa pièce.
            "late" -> {
                val door = lastChips.firstOrNull { it.kind == "door" }
                if (door != null) coverOpen(door) else cfg.rooms.indexOfFirst { r -> r.entities.any { it.id == c.entity } }.let { if (it >= 0) openRoom(it) }
            }
            else -> coverOpen(c)
        }
    }
}

/** « Flash spécial ! » : une étoile rouge et, dans un cartouche crème, les alertes rouges de la maison séparées par des ★. */
private fun MainActivity.drawFlash(reds: List<Present.Chip>, open: (Present.Chip) -> Unit) {
    val box = coverAlert ?: return
    val key = reds.joinToString("|") { it.text }
    if (key == coverAlertKey) return
    coverAlertKey = key
    box.removeAllViews()
    box.visibility = if (reds.isEmpty()) View.GONE else View.VISIBLE
    if (reds.isEmpty()) return
    val band = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; clipChildren = false
        background = Skin.cartouche(this@drawFlash); rotation = -0.6f
        setPadding(dp(8), dp(6), dp(18), dp(9))
        isClickable = true; setOnClickListener { open(reds.first()) }
    }
    band.addView(bangers(21f * Skin.textScale, 0xFFFFFFFF.toInt(), tr("Flash spécial !")).apply {
        background = BurstDrawable(0xFFE0574A.toInt(), AvatarView.INK, dpf(3f)); setPadding(dp(28), dp(18), dp(28), dp(18)); rotation = -4f
    }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(14) })
    band.addView(bangers(19f * Skin.textScale, 0xFF16181D.toInt(), reds.joinToString("  ★  ") { it.text }).apply { maxLines = 2 },
        LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
    box.addView(band, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12); bottomMargin = dp(16) })
}

/** Bas de l'accueil : « À suivre… » et les crédits, comme la dernière case d'un album. */
internal fun MainActivity.addCredits() {
    if (!Skin.cover) return
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
    nextView = label(17f * Skin.textScale, Skin.ink, true, "").apply { gravity = Gravity.END; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(dp(40), 0, dp(4), dp(4)); visibility = View.GONE }
        .also { box.addView(it) }
    // Le lettrage Bangers dépasse de sa ligne : le texte garde sa marge, et les crédits viennent bien en dessous.
    box.addView(bangers(22f, Skin.accent, tr("À suivre…")).apply { rotation = -2f; includeFontPadding = true; setPadding(0, dp(2), dp(4), dp(4)) },
        LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
    box.addView(label(13f, Skin.mute, false, tr("Scénario : Home Assistant") + " · " + tr("Dessin : TileHouse")).apply { letterSpacing = 0.06f; isAllCaps = true },
        LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(6) })
    content.addView(box, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(18); marginEnd = dp(10) })
    updateNextEpisode()
    tiltPanels()
}

/**
 * Onomatopée géante, comme la case du tableau de bord de Home Assistant : DING DONG ! quand on sonne, PLIC PLOC ! pour
 * une fuite d'eau, VROUM ! quand l'aspirateur part, CLAC ! quand une porte s'ouvre. Seulement les appareils des pièces ;
 * le premier état reçu ne compte pas, et une même onomatopée ne revient pas avant une minute.
 */
internal fun MainActivity.checkOnomatopoeia(ids: Set<String>) {
    val st = app.ha.states
    var word: String? = null
    // Un coup de sonnette (vu par PersonAlerts) ; au premier passage, un ancien coup n'est pas rejoué.
    val ring = app.lastRingAt
    if (onoRingSeen < 0L) onoRingSeen = ring else if (ring > onoRingSeen) { word = tr("DING DONG !"); onoRingSeen = ring }
    if (onoWatched == null) watchHouse(ids)
    for (id in ids) {
        if (id !in onoWatched!!) continue
        val e = st[id] ?: continue
        val before = onoLast.put(id, e.state) ?: continue
        if (before == e.state) continue
        onDeviceChanged(e, before)
        val dc = e.attrs.str("device_class")
        word = word ?: when {
            e.domain == "binary_sensor" && dc == "moisture" && e.state == "on" -> tr("PLIC PLOC !")
            e.domain == "vacuum" && e.state == "cleaning" -> tr("VROUM !")
            e.domain == "binary_sensor" && dc == "door" && e.state == "on" && before == "off" -> tr("CLAC !")
            else -> null
        }
    }
    val w = word ?: return
    if (!Skin.cover || dimmed) return
    val now = android.os.SystemClock.elapsedRealtime()
    if (now - (onoShown[w] ?: -120_000L) < 60_000L) return
    onoShown[w] = now
    bigSound(w)
}

/** Affiche une onomatopée géante quelques secondes, en haut de l'écran, avec une secousse. */
internal fun MainActivity.bigSound(word: String, sub: String = "") {
    val root = window.decorView as? FrameLayout ?: return
    root.findViewWithTag<View>("bd-big")?.let { root.removeView(it) }
    val v = bangers(46f, 0xFF16181D.toInt(), "").apply {
        text = soundText(word, sub); gravity = Gravity.CENTER; tag = "bd-big"
        background = Skin.burst(this@bigSound)
        val side = dp(if (sub.isEmpty()) 60 else 92); setPadding(side, dp(40), side, dp(40)); rotation = -3f
    }
    root.addView(v, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply { topMargin = dp(150) })
    v.scaleX = 0.2f; v.scaleY = 0.2f; v.alpha = 0f
    v.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(380).setInterpolator(android.view.animation.OvershootInterpolator(2.5f)).withEndAction {
        android.animation.ObjectAnimator.ofFloat(v, View.ROTATION, -3f, -11f, 5f, -3f).apply { duration = 500; repeatCount = 2 }.start()
        v.animate().alpha(0f).setStartDelay(3200).setDuration(450).withEndAction { root.removeView(v) }
    }
    v.setOnClickListener { root.removeView(v) }
}

/**
 * Cases penchées : chaque carte et rangée de la page est un peu inclinée, en alternance (−0,6° / +0,45°), comme dessinée
 * à la main. Une case penchée garde son contenu droit par rapport à elle (on ne descend pas dedans).
 */
internal fun MainActivity.tiltPanels(root: android.view.ViewGroup = content) {
    if (!Skin.cover) return
    var i = 0
    fun walk(g: android.view.ViewGroup, depth: Int) {
        for (k in 0 until g.childCount) {
            val v = g.getChildAt(k)
            val panel = v is TileView || v is CameraTileView || v.background is InkDrawable
            if (panel) { if (v.rotation == 0f) v.rotation = if (i % 2 == 0) -0.6f else 0.45f; i++ }
            else if (v is android.view.ViewGroup && depth < 5) walk(v, depth + 1)
        }
    }
    walk(root, 0)
}
