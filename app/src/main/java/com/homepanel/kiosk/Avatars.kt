package com.homepanel.kiosk

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import org.json.JSONObject
import java.io.File

/**
 * Photos des avatars de la couverture en bande dessinée. Pour chaque présence choisie dans « Qui est à la maison » :
 *  - une image envoyée depuis la page web (gardée sur la tablette, recadrée en carré) ;
 *  - sinon la photo d'une personne de Home Assistant : celle choisie dans la page web, la présence elle-même si c'est une
 *    personne, ou la personne qui porte le même prénom (un capteur « Présence Léa » prend la photo de « Léa ») ;
 *  - sinon l'initiale.
 */
object Avatars {
    const val UPLOAD = "upload"
    private const val SIZE = 256

    /** Ce que la couverture montre d'une présence. */
    data class Person(val name: String, val home: Boolean, val where: String, val battery: Int?, val photoId: String, val key: String) {
        companion object {
            fun of(id: String, e: EntityState, cfg: ConfigStore, st: Map<String, EntityState>): Person {
                val name = HomeText.personName(e)
                val home = HomeText.isHome(e)
                val where = if (home && e.domain != "person" && e.domain != "device_tracker") Cover.room(e.state) else ""
                val person = personFor(id, name, cfg.personPhotos, st)
                val battery = person?.let { lowBattery(st[it], st) }
                return Person(name, home, where, battery, id, listOf(name, home, where, battery, cfg.personPhotos.optString(id), picture(id, cfg, st)).joinToString("/"))
            }
        }
    }

    /** Ne garde que les choix valides : « upload » ou une personne. */
    fun clean(o: JSONObject): JSONObject {
        val out = JSONObject()
        for (k in o.keys()) { val v = o.optString(k); if (v == UPLOAD || v.startsWith("person.")) out.put(k, v) }
        return out
    }

    /** La personne de Home Assistant dont la photo et le téléphone vont avec la présence [id]. */
    fun personFor(id: String, name: String, choices: JSONObject, st: Map<String, EntityState>): String? {
        choices.optString(id).takeIf { it.startsWith("person.") }?.let { return it }
        if (id.startsWith("person.")) return id
        val first = name.lowercase()
        return st.values.firstOrNull { it.domain == "person" && HomeText.personName(it).lowercase() == first }?.id
            ?: guess(name).takeIf { st.containsKey(it) }
    }

    /** Identifiant probable de la personne qui porte ce prénom (« Léa » : person.lea). */
    fun guess(name: String): String {
        val n = java.text.Normalizer.normalize(name.trim().lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
        return "person." + n.replace(Regex("[^a-z0-9]+"), "_").trim('_')
    }

    /**
     * Entités que la tablette doit suivre pour les avatars, en plus des présences elles-mêmes : la personne de Home Assistant
     * qui donne la photo (choisie dans la page web, ou celle du même prénom) et les capteurs de pile de ses téléphones.
     * Sans elles, la tablette ne reçoit que les entités affichées et ne voit ni la photo ni la pile.
     */
    fun wanted(ids: List<String>, choices: JSONObject, st: Map<String, EntityState>): Set<String> {
        val out = HashSet<String>()
        for (id in ids) {
            val name = st[id]?.let { HomeText.personName(it) } ?: continue
            val p = personFor(id, name, choices, st) ?: guess(name)
            // Prénom sans lettre latine : il n'y a rien à deviner (« person. » n'est pas un identifiant).
            if (!EntityId.valid(p)) continue
            out += p
            val trackers = st[p]?.attrs?.optJSONArray("device_trackers") ?: continue
            for (i in 0 until trackers.length()) {
                val t = trackers.optString(i); val obj = t.substringAfter('.')
                out += listOf(t, "sensor.${obj}_battery_level", "sensor.${obj}_battery_state", "binary_sensor.${obj}_is_charging")
            }
        }
        return out
    }

    /** Chemin de la photo dans Home Assistant (vide si aucune). */
    fun picture(id: String, cfg: ConfigStore, st: Map<String, EntityState>): String {
        if (cfg.personPhotos.optString(id) == UPLOAD) return ""
        val e = st[id] ?: return ""
        val p = personFor(id, HomeText.personName(e), cfg.personPhotos, st) ?: return ""
        return st[p]?.attrs?.str("entity_picture").orEmpty()
    }

    /**
     * Niveau de la pile du téléphone d'une personne quand il est sous 20 % et ne charge pas (sinon null) : capteurs de
     * l'app compagnon (sensor.<téléphone>_battery_level et _battery_state) ou attribut battery_level de son traceur.
     */
    fun lowBattery(person: EntityState?, st: Map<String, EntityState>): Int? {
        val trackers = person?.attrs?.optJSONArray("device_trackers") ?: return null
        for (i in 0 until trackers.length()) {
            val t = trackers.optString(i); val obj = t.substringAfter('.')
            val level = st["sensor.${obj}_battery_level"]?.state?.toFloatOrNull()?.toInt()
                ?: st[t]?.attrs?.opt("battery_level")?.toString()?.toFloatOrNull()?.toInt() ?: continue
            val state = st["sensor.${obj}_battery_state"]?.state?.lowercase().orEmpty()
            val charging = state in setOf("charging", "full", "en charge") || st["binary_sensor.${obj}_is_charging"]?.state == "on"
            return if (level < 20 && !charging) level else null
        }
        return null
    }

    // ------------------------------------------------------------ images envoyées

    private fun dir(ctx: Context) = File(ctx.filesDir, "avatars").apply { mkdirs() }
    fun file(ctx: Context, id: String): File = File(dir(ctx), id.replace(Regex("[^A-Za-z0-9_.-]"), "_") + ".jpg")

    /** Enregistre une image envoyée pour [id], recadrée en carré au centre ; renvoie un message d'erreur ou null. */
    fun save(ctx: Context, id: String, bytes: ByteArray): String? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        if (o.outWidth <= 0) return tr("Image illisible")
        var s = 1
        while (minOf(o.outWidth, o.outHeight) / (s * 2) >= SIZE) s *= 2
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = s }) ?: return tr("Image illisible")
        val turn = android.graphics.Matrix().apply { postRotate(PhotoWallpaper.rotation(bytes).toFloat()) }
        val side = minOf(raw.width, raw.height)
        val sq = Bitmap.createBitmap(raw, (raw.width - side) / 2, (raw.height - side) / 2, side, side, turn, true)
        val out = if (sq.width > SIZE) Bitmap.createScaledBitmap(sq, SIZE, SIZE, true) else sq
        return try {
            file(ctx, id).outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            cache.evictAll(); null
        } catch (e: Exception) { tr("Impossible d'enregistrer la photo") + " (" + (e.message ?: "") + ")" }
    }

    fun delete(ctx: Context, id: String) { file(ctx, id).delete(); cache.evictAll() }

    /** Aperçu pour la page web (data: URL), ou null. */
    fun preview(ctx: Context, id: String): String? {
        val f = file(ctx, id)
        return if (f.exists()) "data:image/jpeg;base64," + android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP) else null
    }

    // ------------------------------------------------------------ chargement

    private val cache = object : LruCache<String, Bitmap>(2 * 1024 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }

    /** Photo de la présence [id] (null : l'initiale). */
    fun load(ctx: Context, id: String, px: Int, cb: (Bitmap?) -> Unit) {
        val app = App.instance; val cfg = app.config
        if (cfg.demo) { cb(null); return }
        if (cfg.personPhotos.optString(id) == UPLOAD) {
            val f = file(ctx, id)
            if (!f.exists()) { cb(null); return }
            val k = "file:" + f.path + ":" + f.lastModified()
            cache.get(k)?.let { cb(it); return }
            decodeFile(f.path, px)?.let { cache.put(k, it); cb(it) } ?: cb(null)
            return
        }
        val path = picture(id, cfg, app.ha.states)
        if (path.isEmpty() || path.startsWith("http")) { cb(null); return }
        cache.get(path)?.let { cb(it); return }
        app.snapshots.fetch(path, px) { b -> if (b != null) cache.put(path, b); cb(b) }
    }
}
