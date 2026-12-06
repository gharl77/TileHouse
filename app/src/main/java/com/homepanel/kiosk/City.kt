package com.homepanel.kiosk

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import kotlin.math.cos
import kotlin.random.Random

/**
 * Écran de veille « Ville la nuit », en bande dessinée : une ville en silhouette cernée d'encre sous un ciel tramé, la
 * lune dans sa vraie phase, et une fenêtre allumée pour chaque lumière allumée dans la maison. L'heure, la date et les
 * panneaux (météo, matchs, ce qui joue) sont posés par-dessus par [DimScreen].
 */
object City {
    private const val SYNODIC = 29.530588853
    /** Nouvelle lune de référence : 6 janvier 2000, 18 h 14 UTC. */
    private const val NEW_MOON_2000 = 947182440000L

    /** Âge de la lune, de 0 (nouvelle) à 1 (nouvelle suivante) ; 0,5 = pleine lune. */
    fun moonAge(millis: Long): Double {
        val days = (millis - NEW_MOON_2000) / 86_400_000.0
        val a = (days / SYNODIC) % 1.0
        return if (a < 0) a + 1 else a
    }

    /** Part éclairée du disque (0 à 1). */
    fun moonLit(age: Double): Double = (1 - cos(2 * Math.PI * age)) / 2

    /** Nombre de lumières allumées parmi les pièces (pour les fenêtres de la ville). */
    fun lightsOn(rooms: List<Room>, st: Map<String, EntityState>): Int =
        rooms.flatMap { r -> r.entities.map { it.id } }.toSet().count { it.startsWith("light.") && st[it]?.state == "on" }

    /** Onomatopée de la météo, comme dans une case : BRRR ! sous zéro, PLIC PLOC ! sous la pluie, OUF ! en canicule. */
    fun weatherSound(condition: String, temp: Double?): String? = when {
        condition in setOf("rainy", "pouring", "lightning-rainy") -> "PLIC PLOC !"
        condition in setOf("snowy", "snowy-rainy", "hail") -> "FLOC FLOC !"
        condition in setOf("lightning") -> "BRAOUM !"
        condition in setOf("windy", "windy-variant") -> "WOUSH !"
        temp != null && temp <= -10 -> "GLAGLA !"
        temp != null && temp < 0 -> "BRRR !"
        temp != null && temp >= 28 -> "OUF !"
        else -> null
    }
}

class CityView(ctx: Context) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val r = RectF()
    private val bangers: Typeface? = try { ctx.resources.getFont(R.font.bangers) } catch (_: Throwable) { null }
    /** Lumières allumées dans la maison : autant de fenêtres éclairées. */
    var lit = 0
        set(v) { if (field != v) { field = v; invalidate() } }
    /** Léger déplacement d'une minute à l'autre (anti-marquage). */
    var shift = 0f
        set(v) { field = v; invalidate() }
    private var zzz = 0
    // Tout ce qui dépend de la taille est calculé une fois (rien n'est créé pendant le dessin).
    private val stars = FloatArray(16 * 3)
    private val blocks = ArrayList<RectF>()
    private val windows = ArrayList<RectF>()
    private val house = Path()
    /** Ordre d'allumage des fenêtres : celles de la maison d'abord, puis les autres, mélangées mais toujours pareil. */
    private var order = IntArray(0)

    override fun onSizeChanged(w0: Int, h0: Int, ow: Int, oh: Int) {
        val w = w0.toFloat(); val h = h0.toFloat()
        val rnd = Random(7)
        for (i in 0 until 16) { stars[i * 3] = rnd.nextFloat() * w; stars[i * 3 + 1] = rnd.nextFloat() * h * 0.42f; stars[i * 3 + 2] = (2 + rnd.nextFloat() * 3) * d }
        blocks.clear(); windows.clear()
        val ground = h + 10 * d
        val hl = w * 0.47f; val hr = w * 0.6f; val ht = h * 0.8f
        house.rewind(); house.moveTo(hl, ground); house.lineTo(hl, ht); house.lineTo((hl + hr) / 2, ht - (hr - hl) * 0.42f); house.lineTo(hr, ht); house.lineTo(hr, ground); house.close()
        val hw = (hr - hl) * 0.2f
        windows += RectF(hl + hw * 0.7f, ht + hw * 0.6f, hl + hw * 1.9f, ht + hw * 1.8f)
        windows += RectF(hr - hw * 1.9f, ht + hw * 0.6f, hr - hw * 0.7f, ht + hw * 1.8f)
        for ((x0, x1, top) in BUILDINGS) {
            val l = w * x0; val rr = w * x1; val t = h * top
            blocks += RectF(l, t, rr, ground)
            val ws = 16 * d; val gap = 16 * d
            var wy = t + gap
            while (wy + ws < h - gap) {
                var wx = l + gap
                while (wx + ws < rr - gap * 0.6f) { windows += RectF(wx, wy, wx + ws, wy + ws); wx += ws + gap }
                wy += ws + gap * 1.3f
            }
        }
        order = (listOf(0, 1) + (2 until windows.size).shuffled(Random(3))).toIntArray()
    }

    /** Fait dériver la ville et le « Zzz… » à chaque nouvelle minute. */
    fun nudge() { shift = (Random.nextFloat() - 0.5f) * 24 * d; zzz++ }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        // Ciel bleu nuit tramé de points.
        c.drawColor(SKY)
        paint.style = Paint.Style.FILL; paint.color = DOT
        val step = 14 * d
        var y = step / 2
        while (y < h) { var x = if (((y / step).toInt()) % 2 == 0) step / 2 else step; while (x < w) { c.drawCircle(x, y, 1.1f * d, paint); x += step }; y += step }
        c.save(); c.translate(shift, 0f)
        // Étoiles : petites croix crème, toujours aux mêmes places.
        paint.color = CREAM; paint.strokeWidth = 2 * d; paint.strokeCap = Paint.Cap.ROUND
        for (i in 0 until 16) {
            val sx = stars[i * 3]; val sy = stars[i * 3 + 1]; val s = stars[i * 3 + 2]
            c.drawLine(sx - s, sy, sx + s, sy, paint); c.drawLine(sx, sy - s, sx, sy + s, paint)
        }
        drawMoon(c, w * 0.9f, h * 0.14f, h * 0.075f)
        drawSkyline(c)
        c.restore()
        // « Zzz… » qui flotte au-dessus des toits, d'un côté ou de l'autre selon la minute.
        text.typeface = bangers; text.textSize = 44 * d; text.color = CREAM
        val zx = if (zzz % 2 == 0) w * 0.53f else w * 0.3f; val zy = h * 0.66f
        c.save(); c.rotate(-10f, zx, zy)
        text.style = Paint.Style.STROKE; text.strokeWidth = 6 * d; text.color = INK; c.drawText("Zzz…", zx, zy, text)
        text.style = Paint.Style.FILL; text.color = CREAM; c.drawText("Zzz…", zx, zy, text)
        c.restore()
    }

    private fun drawMoon(c: Canvas, cx: Float, cy: Float, rad: Float) {
        val age = City.moonAge(System.currentTimeMillis())
        paint.style = Paint.Style.FILL; paint.color = MOON_DARK; c.drawCircle(cx, cy, rad, paint)
        // Partie éclairée : une demi-lune plus ou moins creusée (croissant) ou bombée (gibbeuse).
        val k = (cos(2 * Math.PI * age)).toFloat() // 1 = nouvelle, -1 = pleine
        val waxing = age < 0.5
        path.rewind()
        r.set(cx - rad, cy - rad, cx + rad, cy + rad)
        path.arcTo(r, -90f, if (waxing) 180f else -180f)
        r.set(cx - rad * kotlin.math.abs(k), cy - rad, cx + rad * kotlin.math.abs(k), cy + rad)
        val inner = if (k > 0) (if (waxing) -180f else 180f) else (if (waxing) 180f else -180f)
        path.arcTo(r, 90f, inner)
        path.close()
        paint.color = CREAM; c.drawPath(path, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 4 * d; paint.color = INK; c.drawCircle(cx, cy, rad, paint)
    }

    /** Immeubles, puis la maison au milieu ; les fenêtres s'allument une par une, autant que de lumières allumées. */
    private fun drawSkyline(c: Canvas) {
        paint.strokeWidth = 4 * d
        for (b in blocks) {
            paint.style = Paint.Style.FILL; paint.color = BUILDING; c.drawRect(b, paint)
            paint.style = Paint.Style.STROKE; paint.color = INK; c.drawRect(b, paint)
        }
        paint.style = Paint.Style.FILL; paint.color = HOUSE; c.drawPath(house, paint)
        paint.style = Paint.Style.STROKE; paint.color = INK; c.drawPath(house, paint)
        val on = lit.coerceIn(0, order.size)
        for ((rank, i) in order.withIndex()) {
            val wr = windows[i]
            paint.style = Paint.Style.FILL; paint.color = if (rank < on) GOLD else WINDOW_OFF; c.drawRect(wr, paint)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 2 * d; paint.color = INK; c.drawRect(wr, paint)
        }
    }

    private companion object {
        const val SKY = 0xFF0F1428.toInt()
        const val DOT = 0xFF1F2747.toInt()
        const val INK = 0xFF0B0D14.toInt()
        const val CREAM = 0xFFFFF3C4.toInt()
        const val GOLD = 0xFFEDB84A.toInt()
        const val MOON_DARK = 0xFF2A3156.toInt()
        const val BUILDING = 0xFF1B2340.toInt()
        const val HOUSE = 0xFF28325A.toInt()
        const val WINDOW_OFF = 0xFF141A33.toInt()
        /** Gauche, droite et sommet de chaque immeuble, en fractions de l'écran. */
        val BUILDINGS = listOf(
            Triple(0.01f, 0.13f, 0.66f), Triple(0.15f, 0.24f, 0.58f), Triple(0.26f, 0.38f, 0.72f), Triple(0.39f, 0.46f, 0.64f),
            Triple(0.62f, 0.72f, 0.62f), Triple(0.74f, 0.86f, 0.7f), Triple(0.88f, 0.99f, 0.58f))
    }
}
