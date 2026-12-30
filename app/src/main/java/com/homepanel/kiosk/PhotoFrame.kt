package com.homepanel.kiosk

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.JsonReader
import android.util.JsonToken
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Photos du cadre photo, lues directement sur le serveur Immich avec une clé API propre à l'app
 * (Immich → Paramètres du compte → Clés API ; droits de lecture des albums et des médias suffisent).
 *
 * Source ([Config.photoSource]) : "favorites" (favoris) ou "album:<id>". Liste rafraîchie toutes les 6 h ;
 * chaque photo est demandée en taille « preview » (JPEG ~1440 px), puis réduite à la taille de l'écran.
 */
object PhotoFrame {
    private val main = Handler(Looper.getMainLooper())
    private var items: List<String> = emptyList()
    private var source = ""
    private var loadedAt = 0L
    private var index = 0
    private val http by lazy {
        App.instance.ha.http.newBuilder().readTimeout(40, TimeUnit.SECONDS).pingInterval(0, TimeUnit.SECONDS)
            .addNetworkInterceptor(okhttp3.Interceptor { chain -> chain.proceed(withoutKeyElsewhere(chain.request(), cfg.immichUrl)) }).build()
    }
    private val JSON = "application/json".toMediaType()

    private val cfg get() = App.instance.config
    val configured get() = cfg.immichUrl.isNotEmpty() && cfg.immichKey.isNotEmpty()

    /**
     * Serveur derrière un portail, ou ancien nom de domaine repris par un autre : une redirection emportait la clé des photos de la
     * famille vers une autre machine. Elle n'accompagne que les demandes faites à celle de [immich], et jamais en clair (http) quand
     * son adresse est en https : elle se lirait sur le Wi-Fi.
     */
    internal fun withoutKeyElsewhere(r: Request, immich: String): Request {
        val home = immich.toHttpUrlOrNull()
        val same = home != null && r.url.host == home.host && (r.url.isHttps || !home.isHttps)
        return if (r.header("x-api-key") == null || same) r else r.newBuilder().removeHeader("x-api-key").build()
    }

    private fun request(path: String, body: JSONObject? = null): Request? = try {
        Request.Builder().url(cfg.immichUrl.trimEnd('/') + path)
            .header("x-api-key", cfg.immichKey).header("Accept", "application/json")
            .apply { if (body != null) post(body.toString().toRequestBody(JSON)) }
            .build()
    } catch (_: Exception) { null }

    /** Appel JSON, lu par [read] hors du fil principal ; [cb] reçoit ce qu'il en a tiré, ou null avec un message d'erreur lisible. */
    private fun <T : Any> call(path: String, body: JSONObject?, read: (java.io.Reader) -> T, cb: (T?, String?) -> Unit) {
        val req = request(path, body) ?: run { cb(null, tr("Adresse Immich invalide")); return }
        http.newCall(req).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: java.io.IOException) { main.post { cb(null, e.message ?: tr("réseau")) } }
            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                val code = response.code
                // Throwable : coupure en route, réponse illisible ou mémoire insuffisante. [cb] doit être appelé dans tous les cas.
                val found = try { response.use { if (it.isSuccessful) it.body?.charStream()?.let(read) else null } } catch (_: Throwable) { null }
                main.post {
                    when {
                        found != null -> cb(found, null)
                        code == 401 || code == 403 -> cb(null, tr("Clé API refusée par Immich"))
                        code in 200..299 -> cb(null, tr("réseau"))
                        else -> cb(null, "HTTP $code")
                    }
                }
            }
        })
    }

    /** Sources proposées dans les réglages : (nom, id) — favoris puis albums. [err] si Immich ne répond pas. */
    fun sources(cb: (List<Pair<String, String>>, String?) -> Unit) {
        if (!configured) { cb(emptyList(), tr("Configurez Immich (adresse et clé API) sur la page web")); return }
        call("/api/albums", null, { it.readText() }) { text, err ->
            if (text == null) { cb(emptyList(), err); return@call }
            val out = arrayListOf(tr("Favoris") to "favorites")
            try {
                val a = JSONArray(text)
                for (i in 0 until a.length()) a.getJSONObject(i).let {
                    out.add("Album · " + it.optString("albumName") + " (" + it.optInt("assetCount") + ")" to "album:" + it.optString("id"))
                }
            } catch (_: Exception) {}
            cb(out, null)
        }
    }

    /** Vérifie l'adresse et la clé (page web). */
    fun test(cb: (String?) -> Unit) = sources { _, err -> cb(err) }

    private fun loadList(src: String, cb: (List<String>) -> Unit) {
        when {
            src.startsWith("album:") -> call("/api/albums/" + src.removePrefix("album:"), null, { readIds(it) }) { ids, _ -> cb(ids ?: emptyList()) }
            src == "favorites" -> call("/api/search/metadata", JSONObject().put("isFavorite", true).put("type", "IMAGE").put("size", 1000), { readIds(it) }) { ids, _ -> cb(ids ?: emptyList()) }
            else -> cb(emptyList())
        }
    }

    /**
     * Photos d'une réponse d'Immich : « assets » est leur liste (album), ou un objet qui la contient dans « items » (favoris). Lue au
     * fil de l'eau : pour un album de milliers de photos elle fait plusieurs Mo, dont on ne garde que les identifiants.
     */
    private fun readIds(text: java.io.Reader): List<String> {
        val out = ArrayList<String>()
        val r = JsonReader(text)
        r.beginObject()
        while (r.hasNext()) {
            if (r.nextName() != "assets") { r.skipValue(); continue }
            when (r.peek()) {
                JsonToken.BEGIN_ARRAY -> readAssets(r, out)
                JsonToken.BEGIN_OBJECT -> {
                    r.beginObject()
                    while (r.hasNext()) if (r.nextName() == "items" && r.peek() == JsonToken.BEGIN_ARRAY) readAssets(r, out) else r.skipValue()
                    r.endObject()
                }
                else -> r.skipValue()
            }
        }
        return out
    }

    private fun readAssets(r: JsonReader, out: ArrayList<String>) {
        r.beginArray()
        while (r.hasNext()) {
            var id = ""; var type = ""; var trashed = false
            r.beginObject()
            while (r.hasNext()) {
                val name = r.nextName()
                when {
                    name == "id" && r.peek() == JsonToken.STRING -> id = r.nextString()
                    name == "type" && r.peek() == JsonToken.STRING -> type = r.nextString()
                    name == "isTrashed" && r.peek() == JsonToken.BOOLEAN -> trashed = r.nextBoolean()
                    else -> r.skipValue()
                }
            }
            r.endObject()
            // Photos seulement (pas les vidéos), et pas celles mises à la corbeille.
            if (type == "IMAGE" && !trashed && id.isNotEmpty()) out.add(id)
        }
        r.endArray()
    }

    /** Photo suivante (taille max [w]×[h]), ou null si aucune n'est disponible. */
    fun next(w: Int, h: Int, cb: (Bitmap?) -> Unit) {
        val src = cfg.photoSource
        if (src.isEmpty() || src.startsWith("media-source:") || !configured || App.instance.ha.demo) { cb(null); return }
        val age = System.currentTimeMillis() - loadedAt
        // Liste rechargée si la source change, toutes les 6 h, ou après 2 min si elle était vide (pas en boucle).
        if (src != source || age > 6 * 3_600_000L || (items.isEmpty() && age > 120_000L)) {
            loadedAt = System.currentTimeMillis(); source = src
            loadList(src) { list ->
                items = list.shuffled(); index = 0
                if (items.isEmpty()) cb(null) else fetch(items[index++ % items.size], w, h, cb)
            }
            return
        }
        if (items.isEmpty()) { cb(null); return }
        fetch(items[index++ % items.size], w, h, cb)
    }

    private fun fetch(id: String, w: Int, h: Int, cb: (Bitmap?) -> Unit) {
        val req = request("/api/assets/$id/thumbnail?size=preview") ?: run { cb(null); return }
        http.newCall(req).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: java.io.IOException) { main.post { cb(null) } }
            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                val bytes = response.bytesOrNull()
                val bmp = bytes?.let { decode(it, w, h) }
                main.post { cb(bmp) }
            }
        })
    }

    /** Décode en réduisant à la taille de l'écran (évite de garder une grande image en mémoire). */
    private fun decode(b: ByteArray, w: Int, h: Int): Bitmap? = try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(b, 0, b.size, o)
        var s = 1
        while (o.outWidth / (s * 2) >= w && o.outHeight / (s * 2) >= h) s *= 2
        BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = s; inPreferredConfig = Bitmap.Config.RGB_565 })
    } catch (_: Throwable) { null }
}
