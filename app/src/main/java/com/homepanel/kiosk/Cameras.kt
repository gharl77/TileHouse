package com.homepanel.kiosk

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.max

/** Téléchargement des snapshots (camera_proxy), décodés en basse résolution (RGB_565). */
class Snapshots(private val app: App) {
    private val main = Handler(Looper.getMainLooper())
    private val http by lazy {
        app.ha.http.newBuilder().readTimeout(20, TimeUnit.SECONDS).pingInterval(0, TimeUnit.SECONDS).build()
    }

    /**
     * Charge le snapshot de la caméra. Si HA ne peut pas en fournir (caméras sur batterie,
     * ex. Eufy : erreur 500), on se rabat sur une image de l'appareil (ex. dernier événement).
     */
    fun load(entityId: String, targetWidth: Int, cb: (Bitmap?) -> Unit) = loadFrom(entityId, targetWidth) { bmp, _ -> cb(bmp) }

    /**
     * Comme [load] ; [cb] reçoit aussi l'entité image dont vient l'image (null : la caméra l'a prise à l'instant). Une caméra
     * sur batterie (Eufy) donne souvent l'image de son dernier événement : on le reconnaît en la comparant à celle-ci.
     */
    fun loadFrom(entityId: String, targetWidth: Int, cb: (Bitmap?, String?) -> Unit) {
        if (app.ha.demo) { main.post { cb(Demo.cameraImage(entityId, targetWidth), null) }; return }
        fetch("/api/camera_proxy/$entityId", targetWidth) { bmp ->
            CameraResolver.resolve(app, entityId) { info ->
                val img = info.images.firstOrNull()
                when {
                    bmp != null && img == null -> cb(bmp, null)
                    bmp != null -> sameAsEvent(img!!, bmp) { same -> cb(bmp, if (same) img else null) }
                    // Repli : image de l'appareil de la caméra (ex. dernier événement), trouvée dans HA.
                    img == null -> cb(null, null)
                    else -> fetch("/api/image_proxy/$img", targetWidth) { b -> cb(b, img) }
                }
            }
        }
    }

    /** Empreinte de l'image de chaque événement, gardée tant que l'entité image n'a pas changé. */
    private val eventPrints = object : android.util.LruCache<String, IntArray>(16) {}

    /** L'image [bmp] de la caméra est-elle celle de l'événement [image] ? Celle-ci n'est téléchargée qu'à chaque nouvel événement. */
    private fun sameAsEvent(image: String, bmp: Bitmap, cb: (Boolean) -> Unit) {
        val mine = ImagePrint.of(bmp)
        // Sans l'heure de l'entité (pas encore suivie), l'empreinte ne sert que dix minutes.
        val key = image + "@" + (app.ha.states[image]?.state ?: (System.currentTimeMillis() / 600_000L).toString())
        eventPrints.get(key)?.let { cb(ImagePrint.same(mine, it)); return }
        fetch("/api/image_proxy/$image", 160) { other ->
            // Pas d'image d'événement (entité absente) : on ne la redemande pas avant le prochain événement.
            if (other == null) { eventPrints.put(key, IntArray(0)); cb(false); return@fetch }
            val print = ImagePrint.of(other); other.recycle()
            eventPrints.put(key, print)
            cb(ImagePrint.same(mine, print))
        }
    }

    /** Image d'une caméra ou d'une entité image (affiche d'un modèle, radar…). */
    fun loadAny(entityId: String, targetWidth: Int, cb: (Bitmap?) -> Unit) {
        if (entityId.startsWith("image.") && !app.ha.demo) fetch("/api/image_proxy/$entityId", targetWidth, cb) else load(entityId, targetWidth, cb)
    }

    /** Image servie par Home Assistant (chemin relatif, jeton ajouté) : caméra, entité image, photo de profil. */
    fun fetch(path: String, targetWidth: Int, cb: (Bitmap?) -> Unit) {
        val cfg = app.config
        // Le chemin d'une photo vient d'une entité : « @ailleurs/x » enverrait le jeton de Home Assistant à une autre machine.
        // « camera.x/../../autre » (image d'une notification) lui ferait lire, avec le jeton, une tout autre adresse de Home Assistant.
        if (!cfg.isConfigured || !Guard.plainPath(path)) { cb(null); return }
        val req = try {
            Request.Builder()
                .url(cfg.url.trimEnd('/') + path + (if ('?' in path) "&" else "?") + "t=" + System.currentTimeMillis())
                .header("Authorization", "Bearer ${cfg.token}")
                .build()
        } catch (_: IllegalArgumentException) { cb(null); return }
        http.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                android.util.Log.w("TileHouse", "image $path : ${e.message}")
                main.post { cb(null) }
            }
            override fun onResponse(call: Call, response: Response) {
                if (!response.isSuccessful) android.util.Log.w("TileHouse", "image $path : HTTP ${response.code}")
                val bytes = response.bytesOrNull()
                val bmp = bytes?.let { decode(it, targetWidth) }
                if (bmp != null) android.util.Log.i("TileHouse", "image $path : ${bmp.width}x${bmp.height} (${bytes.size / 1024} Ko)")
                main.post { cb(bmp) }
            }
        })
    }

    /** GET REST authentifié, réponse texte (null en cas d'échec). */
    fun restGet(path: String, cb: (String?) -> Unit) {
        if (app.ha.demo) { val r = Demo.rest(path); main.post { cb(r) }; return }
        if (!Guard.plainPath(path)) { cb(null); return }
        val cfg = app.config
        val req = try {
            Request.Builder().url(cfg.url.trimEnd('/') + path).header("Authorization", "Bearer ${cfg.token}").build()
        } catch (_: IllegalArgumentException) { cb(null); return }
        http.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { main.post { cb(null) } }
            override fun onResponse(call: Call, response: Response) {
                val text = response.textOrNull()
                main.post { cb(text) }
            }
        })
    }

    /** État d'une entité via l'API REST (utilisé pour l'URL RTSP fournie par l'intégration). */
    fun getState(entityId: String, cb: (String?) -> Unit) {
        if (app.ha.demo || !EntityId.valid(entityId)) { main.post { cb(null) }; return }
        val cfg = app.config
        val req = try {
            Request.Builder().url(cfg.url.trimEnd('/') + "/api/states/" + entityId)
                .header("Authorization", "Bearer ${cfg.token}").build()
        } catch (_: IllegalArgumentException) { cb(null); return }
        http.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { main.post { cb(null) } }
            override fun onResponse(call: Call, response: Response) {
                val text = response.textOrNull()
                val state = try { text?.let { org.json.JSONObject(it).optString("state") } } catch (_: Exception) { null }
                main.post { cb(state) }
            }
        })
    }

    private fun decode(bytes: ByteArray, targetWidth: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        val sample = sampleSize(o.outWidth, o.outHeight, targetWidth)
        if (sample == 0) return null
        val d = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return try { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, d) } catch (_: OutOfMemoryError) { null }
    }
}

/** Grande vignette caméra 16:9 avec le dernier snapshot. */
class CameraTileView(ctx: Context) : View(ctx) {
    var name = ""
        set(v) { field = v; invalidate() }
    /** Bande dessinée : cartouche crème en haut à gauche (« Pendant ce temps… au salon »), ou null. */
    var caption: String? = null
        set(v) { field = v; invalidate() }
    private val capPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val tag = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val frame = Paint(Paint.ANTI_ALIAS_FLAG)
    private var bitmap: Bitmap? = null
    private var loadedAt = 0L
    /** Moment du chargement de l'image, à l'horloge murale (pour [describe]). */
    var loadedWall = 0L
        private set
    /** Entité image de l'image affichée (null : l'image vient de la caméra elle-même). */
    var source: String? = null
    /** Ce que la vignette dit sous le nom (« il y a 3 j », « Hors ligne · pile 2 % ») et s'il faut le remarquer. */
    var describe: ((CameraTileView) -> Pair<String, Boolean>)? = null
        set(v) { field = v; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GLASS }
    private val labelBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99000000.toInt() }
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = ctx.dpf(15); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val small = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFFFFFF.toInt(); textSize = ctx.dpf(12) }
    private val icon = ctx.getDrawable(R.drawable.ic_camera)?.mutate()?.apply { setTint(0x80FFFFFF.toInt()) }
    private val rect = RectF()
    private val m = Matrix()
    private val radius = ctx.dpf(Skin.mediaRadius)

    init { isClickable = true }

    fun setBitmap(b: Bitmap?) {
        if (b == null) return
        val old = bitmap
        bitmap = b
        loadedAt = SystemClock.elapsedRealtime()
        loadedWall = System.currentTimeMillis()
        paint.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        updateMatrix()
        invalidate()
        if (old != null && old !== b) old.recycle()
    }

    /** Bande dessinée : l'image est une case, dans une marge crème cernée d'encre, avec l'ombre franche des cases. */
    private val framed get() = Skin.cover
    private val area = RectF()
    private fun imageArea(): RectF {
        val d = resources.displayMetrics.density
        if (framed) { val sh = 6 * d; val mg = 6 * d; area.set(mg, mg, width - sh - mg, height - sh - mg) } else area.set(0f, 0f, width.toFloat(), height.toFloat())
        return area
    }

    private fun updateMatrix() {
        val b = bitmap ?: return
        if (width == 0 || height == 0) return
        // Recadrage centré (centerCrop) dans la zone de l'image
        val r = imageArea()
        val s = max(r.width() / b.width, r.height() / b.height)
        m.setScale(s, s)
        m.postTranslate(r.left + (r.width() - b.width * s) / 2f, r.top + (r.height() - b.height * s) / 2f)
        paint.shader?.setLocalMatrix(m)
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = updateMatrix()

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        paint.shader = null
        bitmap?.recycle()
        bitmap = null
    }

    override fun setPressed(pressed: Boolean) {
        if (pressed == isPressed) { super.setPressed(pressed); return }
        super.setPressed(pressed)
        val s = if (pressed) 0.97f else 1f
        animate().scaleX(s).scaleY(s).setDuration(90).start()
    }

    override fun onDraw(c: Canvas) {
        if (framed) { drawFramed(c); return }
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        if (bitmap != null) c.drawRoundRect(rect, radius, radius, paint)
        else {
            c.drawRoundRect(rect, radius, radius, bg)
            icon?.let {
                val s = context.dp(40)
                val l = (width - s) / 2; val t = (height - s) / 2
                it.setBounds(l, t, l + s, t + s); it.draw(c)
            }
        }
        // Étiquette : nom + âge de l'image (ou ce qui ne va pas : hors ligne, pile faible)
        val pad = context.dpf(10)
        val told = describe?.invoke(this)
        val age = told?.first ?: if (loadedAt == 0L) "" else CameraHealth.ago(SystemClock.elapsedRealtime() - loadedAt)
        small.color = if (told?.second == true) 0xFFFFB300.toInt() else 0xCCFFFFFF.toInt()
        val label = TextUtils.ellipsize(name, text, width * 0.7f, TextUtils.TruncateAt.END).toString()
        val lw = max(text.measureText(label), small.measureText(age))
        val lh = -text.ascent() + text.descent() + (if (age.isEmpty()) 0f else -small.ascent() + small.descent())
        val bx = pad; val by = height - pad - lh - pad * 1.2f
        c.drawRoundRect(bx, by, bx + lw + pad * 2, height - pad, context.dpf(10), context.dpf(10), labelBg)
        c.drawText(label, bx + pad, by + pad * 0.6f - text.ascent(), text)
        if (age.isNotEmpty()) c.drawText(age, bx + pad, by + pad * 0.6f - text.ascent() + text.descent() - small.ascent(), small)
        drawCaption(c)
    }

    /**
     * Bande dessinée, comme les caméras du tableau de bord « Comic Book » : l'image cernée de 3 dp d'encre dans une marge
     * crème, l'ombre d'encre décalée en bas à droite, le cartouche « Pendant ce temps… » en haut à gauche et une
     * étiquette blanche « nom · il y a 3 min » en bas à droite (rouge quand quelque chose ne va pas).
     */
    private fun drawFramed(c: Canvas) {
        val d = resources.displayMetrics.density
        val r = imageArea(); val sh = 6 * d
        frame.style = Paint.Style.FILL
        frame.color = INK; c.drawRect(sh, sh, width.toFloat(), height.toFloat(), frame)
        frame.color = CREAM_EDGE; c.drawRect(0f, 0f, width - sh, height - sh, frame)
        if (bitmap != null) c.drawRect(r, paint)
        else {
            frame.color = 0xFF2A2F45.toInt(); c.drawRect(r, frame)
            icon?.let {
                val s = context.dp(40)
                val l = (r.centerX() - s / 2f).toInt(); val t = (r.centerY() - s / 2f).toInt()
                it.setBounds(l, t, l + s, t + s); it.draw(c)
            }
        }
        frame.style = Paint.Style.STROKE; frame.strokeWidth = 3 * d; frame.color = INK
        c.drawRect(r.left, r.top, r.right, r.bottom, frame)
        // Étiquette blanche en bas à droite
        val told = describe?.invoke(this)
        val age = told?.first ?: if (loadedAt == 0L) "" else CameraHealth.ago(SystemClock.elapsedRealtime() - loadedAt)
        tag.typeface = Skin.titleFace ?: Skin.bold; tag.textSize = 14 * d; tag.letterSpacing = 0.04f
        val full = listOf(name, age).filter { it.isNotBlank() }.joinToString(" · ").uppercase(I18n.locale)
        val t = TextUtils.ellipsize(full, tag, r.width() * 0.7f, TextUtils.TruncateAt.END).toString()
        if (t.isNotEmpty()) {
            val tw = tag.measureText(t) + 18 * d; val th = 24 * d
            val x = r.right - tw - 8 * d; val y = r.bottom - th - 8 * d
            frame.style = Paint.Style.FILL; frame.color = INK; c.drawRect(x + 3 * d, y + 3 * d, x + tw + 3 * d, y + th + 3 * d, frame)
            frame.color = if (told?.second == true) 0xFFC8102E.toInt() else Color.WHITE; c.drawRect(x, y, x + tw, y + th, frame)
            frame.style = Paint.Style.STROKE; frame.strokeWidth = 2 * d; frame.color = INK; c.drawRect(x, y, x + tw, y + th, frame)
            tag.color = if (told?.second == true) Color.WHITE else INK
            c.drawText(t, x + 9 * d, y + th / 2 - (tag.descent() + tag.ascent()) / 2, tag)
        }
        drawCaption(c, r.left - 2 * d, r.top - 2 * d)
    }

    /** Cartouche crème « Pendant ce temps… » en haut à gauche de la case. */
    private fun drawCaption(c: Canvas, x: Float = 0f, y: Float = 0f) {
        val cap = caption ?: return
        val d = context.resources.displayMetrics.density
        capPaint.typeface = Skin.titleFace ?: Skin.bold; capPaint.textSize = 14 * d; capPaint.letterSpacing = 0.04f
        val t = TextUtils.ellipsize(cap.uppercase(I18n.locale), capPaint, width * 0.8f, TextUtils.TruncateAt.END).toString()
        val cw = capPaint.measureText(t) + 20 * d; val ch = 26 * d
        capPaint.style = Paint.Style.FILL; capPaint.color = 0xFFFFF3C4.toInt(); c.drawRect(x, y, x + cw, y + ch, capPaint)
        capPaint.style = Paint.Style.STROKE; capPaint.strokeWidth = 2.5f * d; capPaint.color = 0xFF0B0D14.toInt()
        c.drawRect(x + 1.25f * d, y + 1.25f * d, x + cw - 1.25f * d, y + ch - 1.25f * d, capPaint)
        capPaint.style = Paint.Style.FILL; capPaint.color = 0xFF16181D.toInt()
        c.drawText(t, x + 10 * d, y + ch / 2 - (capPaint.descent() + capPaint.ascent()) / 2, capPaint)
    }
}

private const val INK = 0xFF0B0D14.toInt()
private const val CREAM_EDGE = 0xFFF1E8CF.toInt()

/** Grille des caméras : vignettes 16:9, colonnes selon la largeur. */
class CameraGrid(ctx: Context) : ViewGroup(ctx) {
    private val minW = ctx.dp(340)
    private val gap = ctx.dp(12)
    private var cols = 1
    private var tileW = 0
    private var tileH = 0

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        cols = max(1, (w + gap) / (minW + gap))
        tileW = (w - gap * (cols - 1)) / cols
        tileH = tileW * 9 / 16
        val cw = MeasureSpec.makeMeasureSpec(tileW, MeasureSpec.EXACTLY)
        val ch = MeasureSpec.makeMeasureSpec(tileH, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) getChildAt(i).measure(cw, ch)
        val rows = (childCount + cols - 1) / cols
        setMeasuredDimension(w, if (rows == 0) 0 else rows * tileH + (rows - 1) * gap)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) {
            val x = (i % cols) * (tileW + gap)
            val y = (i / cols) * (tileH + gap)
            getChildAt(i).layout(x, y, x + tileW, y + tileH)
        }
    }
}

/**
 * Ce que l'appareil d'une caméra offre dans HA, trouvé de façon générique (toutes marques) :
 * images de secours (image.*), flux RTSP publiés en capteurs (…stream_url / …rtsp_url),
 * boutons PTZ (pan/tilt/ptz/move + gauche/droite/haut/bas), et PTZ ONVIF.
 * Les noms Eufy (image.<cam>_last_event, sensor.<cam>_stream_url, button.<cam>_pan_left…)
 * sont aussi essayés directement en repli.
 */
class CameraInfo(
    val images: List<String>,
    val streamSensors: List<String>,
    val ptzButtons: Map<String, String>,
    val onvif: Boolean,
    /** Interrupteur qui démarre le flux RTSP (Eufy : switch.<cam>_rtsp_stream), éteint par défaut. */
    val streamSwitch: String? = null,
    /** Détecteurs « personne » de l'appareil (Eufy : binary_sensor.<cam>_person). */
    val personSensors: List<String> = emptyList(),
    /** Sonnette : event.<cam>_doorbell (event_type ring) ou binary_sensor.<cam>_ringing. */
    val ringSensors: List<String> = emptyList(),
    /** Lien de l'appareil (Eufy : binary_sensor.<cam>_connectivity) : « off » veut dire hors ligne. */
    val links: List<String> = emptyList(),
    /** Pile de l'appareil (Eufy : sensor.<cam>_battery). */
    val batteries: List<String> = emptyList(),
) {
    val hasPtz get() = onvif || ptzButtons.isNotEmpty()
    /** Événements de l'appareil (détection, sonnette) : leur heure dit de quand date l'image du dernier événement. */
    val events get() = (personSensors + ringSensors).filter { it.startsWith("event.") }.distinct()
    /** Entités dont dépend ce que dit la vignette : lien, pile, image de secours et événements. */
    val health get() = (links + batteries + images.take(1) + events).distinct()
}

/** Empreinte d'une image (sa forme, et sa luminosité en 16 × 9 cases) : assez pour reconnaître la même photo réencodée. */
object ImagePrint {
    const val W = 16
    const val H = 9

    /**
     * Moyenne de chaque case (pas un pixel pris au hasard, comme le ferait une réduction directe à 16 × 9 : la même photo,
     * lue à deux tailles, donnerait deux empreintes différentes). Une rangée sur [step] et une colonne sur [step] suffisent.
     */
    fun of(bmp: Bitmap): IntArray {
        val w = bmp.width; val h = bmp.height
        if (w <= 0 || h <= 0) return IntArray(0)
        val step = maxOf(1, w / 320)
        val sum = LongArray(W * H); val count = IntArray(W * H); val row = IntArray(w)
        for (y in 0 until h step step) {
            bmp.getPixels(row, 0, w, 0, y, w, 1)
            val line = y * H / h * W
            for (x in 0 until w step step) { val i = line + x * W / w; sum[i] += lum(row[x]).toLong(); count[i]++ }
        }
        return intArrayOf(w * 1000 / h) + IntArray(W * H) { i -> if (count[i] == 0) 0 else (sum[i] / count[i]).toInt() }
    }

    private fun lum(c: Int) = ((c shr 16 and 0xFF) * 299 + (c shr 8 and 0xFF) * 587 + (c and 0xFF) * 114) / 1000

    /** [px] : les W × H pixels ; la première case garde la forme de l'image (largeur / hauteur, en millièmes). */
    fun of(px: IntArray, width: Int, height: Int): IntArray =
        intArrayOf(if (height > 0) width * 1000 / height else 0) + IntArray(px.size) { i -> lum(px[i]) }

    /** Même photo : même forme (à 3 % près) et presque les mêmes luminosités (écart moyen de moins de 3 sur 255). */
    fun same(a: IntArray, b: IntArray): Boolean {
        if (a.size != b.size || a.size < 2 || a[0] == 0 || b[0] == 0) return false
        if (kotlin.math.abs(a[0] - b[0]) * 100 > 3 * maxOf(a[0], b[0])) return false
        var diff = 0L
        for (i in 1 until a.size) diff += kotlin.math.abs(a[i] - b[i])
        return diff < 3L * (a.size - 1)
    }
}

/** Ce que la vignette et le direct d'une caméra disent d'elle : âge de l'image, hors ligne, pile faible. */
object CameraHealth {
    /** Hors ligne : la caméra elle-même indisponible, ou son appareil qui dit avoir perdu le lien. */
    fun offline(camera: EntityState?, links: List<EntityState?>) = camera?.state == "unavailable" ||
        links.any { it != null && it.state == "off" && it.attrs.str("device_class") == "connectivity" }

    /** Pile la plus basse de l'appareil, en %, ou null. */
    fun battery(sensors: List<EntityState?>): Int? = sensors.mapNotNull { s ->
        s?.takeIf { it.attrs.str("device_class") == "battery" && it.attrs.str("unit_of_measurement") == "%" }?.state?.toDoubleOrNull()?.let { Math.round(it).toInt() }
    }.minOrNull()

    /**
     * Moment où l'image de secours a été prise : l'état de l'entité image (l'heure où elle a changé), sauf si le dernier
     * événement de l'appareil est plus ancien. L'intégration a alors republié la même image, sans nouvel événement.
     */
    fun takenAt(image: EntityState?, events: List<EntityState?>): Long {
        val at = image?.state?.let { iso(it) } ?: 0L
        val last = events.mapNotNull { e -> e?.state?.let { iso(it) } }.maxOrNull() ?: 0L
        return if (at > 0 && last > 0 && last < at - 60_000) last else at
    }

    fun iso(s: String): Long? = try { java.time.OffsetDateTime.parse(s).toInstant().toEpochMilli() } catch (_: Exception) { null }

    /** « à l'instant », « il y a 12 min », « il y a 3 h », « il y a 11 j ». */
    fun ago(ms: Long): String {
        val min = ms / 60_000
        return when {
            min < 1 -> tr("à l'instant")
            min < 60 -> if (I18n.english) "$min min ago" else "il y a $min min"
            min < 48 * 60 -> if (I18n.english) "${min / 60} h ago" else "il y a ${min / 60} h"
            else -> if (I18n.english) "${min / 1440} days ago" else "il y a ${min / 1440} j"
        }
    }

    /** « pile 2 % » si [battery] est à [low] % ou moins (0 : jamais), sinon null. */
    fun pile(battery: Int?, low: Int) = battery?.takeIf { low > 0 && it <= low }?.let { tr("pile") + " $it %" }

    /**
     * Ce que dit la vignette : « il y a 3 h », « Hors ligne · il y a 11 j · pile 2 % »… [takenAt] : moment de l'image
     * (0 si inconnu). Le second élément dit s'il faut le remarquer (hors ligne ou pile faible).
     */
    fun note(offline: Boolean, battery: Int?, takenAt: Long, now: Long, low: Int): Pair<String, Boolean> {
        val pile = pile(battery, low)
        val parts = listOfNotNull(tr("Hors ligne").takeIf { offline }, takenAt.takeIf { it > 0 }?.let { ago(now - it) }, pile)
        return parts.joinToString(" · ") to (offline || pile != null)
    }
}

object CameraResolver {
    private val cache = HashMap<String, CameraInfo>()
    private val LINK_WORDS = setOf("connectivity", "connected", "online", "connection", "connexion", "link")

    fun cached(cameraId: String) = cache[cameraId]

    fun resolve(app: App, cameraId: String, cb: (CameraInfo) -> Unit) {
        cache[cameraId]?.let { cb(it); return }
        val ha = app.ha
        ha.request(JSONObject().put("type", "config/entity_registry/get").put("entity_id", cameraId)) { reg ->
            val r = reg.optJSONObject("result")
            val platform = r?.str("platform") ?: ""
            val deviceId = r?.str("device_id") ?: ""
            if (deviceId.isEmpty()) { done(cameraId, emptyList(), platform, settled(reg), cb); return@request }
            ha.request(JSONObject().put("type", "search/related").put("item_type", "device").put("item_id", deviceId)) { rel ->
                val arr = rel.optJSONObject("result")?.optJSONArray("entity")
                val ids = if (arr == null) emptyList() else (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotEmpty() }
                done(cameraId, ids, platform, settled(rel), cb)
            }
        }
    }

    /**
     * La réponse [r] de Home Assistant est-elle définitive ? Pas s'il n'est pas joignable, ou s'il démarre (« unknown_command ») :
     * gardée, cette réponse vide rendait la sonnette et les détecteurs de personne muets jusqu'au redémarrage de l'app.
     */
    internal fun settled(r: JSONObject) = r.optBoolean("success", false) || r.optJSONObject("error")?.optString("code") in setOf("not_found", "unauthorized")

    private fun done(cameraId: String, related: List<String>, platform: String, keep: Boolean, cb: (CameraInfo) -> Unit) {
        val info = build(cameraId, related, platform)
        if (keep) cache[cameraId] = info
        cb(info)
    }

    /** Ce que l'appareil de [cameraId] offre, d'après les entités [related] de son appareil (vide : on essaie les noms Eufy). */
    fun build(cameraId: String, related: List<String>, platform: String = ""): CameraInfo {
        val obj = cameraId.substringAfter('.')
        val images = related.filter { it.startsWith("image.") }.sortedBy { if ("last" in it || "event" in it) 0 else 1 }
            .ifEmpty { listOf("image.${obj}_last_event") }
        val streams = related.filter { it.startsWith("sensor.") && ("stream_url" in it || "rtsp_url" in it || "rtsp" in it) }
            .sortedBy { if ("stream_url" in it) 0 else 1 }
            .ifEmpty { listOf("sensor.${obj}_stream_url", "sensor.${obj}_rtsp_url") }
        val ptz = HashMap<String, String>()
        for (b in related.filter { it.startsWith("button.") }) {
            val t = b.substringAfter('.').split('_', '-').toSet()
            val isPtz = t.any { it in setOf("pan", "tilt", "ptz", "move", "rotate", "turn") }
            val dir = when {
                "left" in t || "gauche" in t -> "left"
                "right" in t || "droite" in t -> "right"
                ("up" in t && isPtz) || "haut" in t -> "up"
                ("down" in t && isPtz) || "bas" in t -> "down"
                else -> null
            }
            if (dir != null && (isPtz || t.any { it in setOf("gauche", "droite", "haut", "bas") })) ptz.putIfAbsent(dir, b)
        }
        val switch = related.firstOrNull { it.startsWith("switch.") && ("rtsp" in it || it.endsWith("_stream") || "stream" in it.substringAfter('.').split('_')) }
        // Santé : lien et pile de l'appareil, trouvés par leur nom ; leur classe est vérifiée une fois leur état connu.
        fun tokens(id: String) = id.substringAfter('.').split('_')
        val links = related.filter { it.startsWith("binary_sensor.") && tokens(it).any { t -> t in LINK_WORDS } }
            .ifEmpty { if (related.isEmpty()) listOf("binary_sensor.${obj}_connectivity") else emptyList() }
        val batteries = related.filter { it.startsWith("sensor.") && tokens(it).let { t -> t.last() in setOf("battery", "batterie", "level") && t.any { w -> w == "battery" || w == "batterie" } } }
            .ifEmpty { if (related.isEmpty()) listOf("sensor.${obj}_battery") else emptyList() }
        // Détecteurs : binary_sensor « person », et entités event de détection (Eufy : event.<cam>_detection,
        // dont l'attribut event_type vaut person / motion / vehicle…).
        val persons = (related.filter { it.startsWith("binary_sensor.") && it.substringAfter('.').split('_').any { t -> t == "person" || t == "personne" || t == "human" } } +
            related.filter { it.startsWith("event.") && it.substringAfter('.').split('_').any { t -> t == "detection" || t == "motion" || t == "person" } })
            .ifEmpty { if (related.isEmpty()) listOf("binary_sensor.${obj}_person", "event.${obj}_detection") else emptyList() }
        val rings = related.filter { (it.startsWith("event.") || it.startsWith("binary_sensor.")) &&
            it.substringAfter('.').split('_').any { t -> t == "doorbell" || t == "ring" || t == "ringing" || t == "sonnette" && it.startsWith("event.") && "detection" !in it } }
            .filter { "detection" !in it && "volume" !in it }
        return CameraInfo(images, streams, ptz, platform == "onvif", switch, persons, rings, links, batteries)
    }
}

/**
 * Interrupteurs de flux allumés par l'app. Eufy rallume parfois l'interrupteur ~20 s après
 * l'arrêt (fin du flux P2P) : on revérifie et on l'éteint de nouveau si aucun live ne l'utilise.
 */
object StreamSwitches {
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    /** Interrupteurs allumés par l'app (à éteindre même si un nouveau live les trouve déjà allumés). */
    val owned = HashSet<String>()

    fun turnOn(app: App, sw: String) { owned.add(sw); app.ha.callService("switch", "turn_on", sw) }

    fun release(app: App, sw: String, camera: String, attempt: Int = 0) {
        if (LiveActivity.showing == camera) return
        app.ha.callService("switch", "turn_off", sw)
        if (attempt >= 1) { owned.remove(sw); return }
        main.postDelayed({
            if (LiveActivity.showing != camera) app.snapshots.getState(sw) { st ->
                if (st == "on" && LiveActivity.showing != camera) release(app, sw, camera, attempt + 1)
                else if (LiveActivity.showing != camera) owned.remove(sw)
            }
        }, 25_000)
    }
}
