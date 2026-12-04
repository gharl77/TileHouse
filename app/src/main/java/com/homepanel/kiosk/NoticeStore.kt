package com.homepanel.kiosk

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Notification reçue et pas encore lue. [raw] = message tel que reçu (texte ou JSON). */
class StoredNotice(val id: Long, val time: Long, val raw: String) {
    val notice: Notice by lazy { Notice.parse(raw) }
}

/**
 * Centre de notifications : les notifications NON LUES (au plus [MAX]) et l'historique des [HISTORY] dernières lues.
 * Conservées dans les préférences, donc après un redémarrage ou une mise à jour.
 */
class NoticeStore(ctx: Context) {
    companion object { const val MAX = 50; const val HISTORY = 20 }

    private val prefs = ctx.getSharedPreferences("notices", Context.MODE_PRIVATE)
    private val realItems = ArrayList<StoredNotice>()
    /** Notifications lues, gardées pour pouvoir les relire. */
    private val realRead = ArrayList<StoredNotice>()
    private val demoItems = ArrayList<StoredNotice>()
    private val demoRead = ArrayList<StoredNotice>()
    val listeners = ArrayList<() -> Unit>()

    /**
     * Mode démo : le centre montre des notifications d'exemple, en mémoire. Les vraies ne s'y voient pas (elles peuvent
     * contenir des images des caméras) et n'y bougent pas ; celles qui arrivent pendant la démo y sont gardées.
     */
    var demo = false
        set(v) {
            if (field == v) return
            field = v
            loadDemo()
        }

    /** Remet les exemples de la démo, dans la langue du moment (aussi après un changement de langue pendant la démo). */
    fun loadDemo() {
        demoItems.clear(); demoRead.clear()
        if (demo) demoItems.addAll(Demo.notices(System.currentTimeMillis()))
        for (l in listeners.toList()) l()
    }
    private val items get() = if (demo) demoItems else realItems
    private val read get() = if (demo) demoRead else realRead
    /** Les vraies notifications non lues, même pendant la démo (capteur de Home Assistant). */
    val realCount get() = realItems.size

    init {
        try {
            val a = JSONArray(prefs.getString("unread", "[]"))
            for (i in 0 until a.length()) a.optJSONObject(i)?.let { realItems.add(StoredNotice(it.optLong("id"), it.optLong("time"), it.optString("raw"))) }
        } catch (_: Exception) {}
        try {
            val a = JSONArray(prefs.getString("read", "[]"))
            for (i in 0 until a.length()) a.optJSONObject(i)?.let { realRead.add(StoredNotice(it.optLong("id"), it.optLong("time"), it.optString("raw"))) }
        } catch (_: Exception) {}
    }

    /** Historique des notifications lues, les plus récentes d'abord. */
    val history: List<StoredNotice> get() = read.sortedByDescending { it.time }
    val historyCount get() = read.size

    /** Les plus récentes d'abord. */
    val unread: List<StoredNotice> get() = items.sortedByDescending { it.time }
    val count get() = items.size

    fun find(id: Long) = items.firstOrNull { it.id == id }

    /** Une vraie notification : gardée avec les vraies, même pendant la démo. */
    fun add(raw: String): StoredNotice {
        val now = System.currentTimeMillis()
        val n = StoredNotice(maxOf(now, (realItems.maxOfOrNull { it.id } ?: 0) + 1), now, raw)
        // Même étiquette : la nouvelle remplace l'ancienne (une seule « aspirateur coincé » à la fois).
        val tag = n.notice.tag
        if (tag.isNotEmpty()) discard(realItems.filter { it.notice.tag == tag }, realItems)
        realItems.add(n)
        while (realItems.size > MAX) discard(listOf(realItems.minBy { it.time }), realItems)
        changed()
        return n
    }

    /** Lue : elle quitte la liste des non lues et rejoint l'historique (sa capture d'écran est gardée avec elle). */
    fun markRead(ids: Collection<Long>) {
        val gone = items.filter { it.id in ids }
        if (gone.isEmpty()) return
        items.removeAll(gone.toSet())
        remember(gone)
        changed()
    }

    private fun remember(list: List<StoredNotice>) {
        read.addAll(list)
        // Les plus anciennes sortent de l'historique, avec leur capture.
        while (read.size > HISTORY) read.minByOrNull { it.time }?.let { old -> read.remove(old); deleteImage(old) }
    }

    fun clearHistory() { if (read.isNotEmpty()) { for (n in read) deleteImage(n); read.clear(); changed() } }

    private fun deleteImage(n: StoredNotice) { n.notice.imageFile?.let { try { java.io.File(it).delete() } catch (_: Exception) {} } }
    fun markRead(id: Long) = markRead(listOf(id))
    /** Efface les notifications portant cette étiquette (le problème est réglé) : de vraies, même pendant la démo. */
    fun clearTag(tag: String) {
        if (tag.isEmpty()) return
        val gone = realItems.filter { it.notice.tag == tag }
        // Le problème est réglé : elle disparaît aussi de l'historique des notifications lues.
        val old = realRead.filter { it.notice.tag == tag }
        if (gone.isEmpty() && old.isEmpty()) return
        discard(gone, realItems)
        for (n in old) { realRead.remove(n); deleteImage(n) }
        changed()
    }

    fun markAllRead() { if (items.isNotEmpty()) { val all = items.toList(); items.clear(); remember(all); changed() } }

    /** Retire ces notifications et supprime leurs captures d'écran enregistrées. */
    private fun discard(list: List<StoredNotice>, from: ArrayList<StoredNotice> = items) {
        from.removeAll(list.toSet())
        for (n in list) deleteImage(n)
    }

    /** Enregistre les vraies notifications (jamais celles de la démo) et prévient l'écran. */
    private fun changed() {
        val a = JSONArray()
        for (n in realItems) a.put(JSONObject().put("id", n.id).put("time", n.time).put("raw", n.raw))
        val r = JSONArray()
        for (n in realRead) r.put(JSONObject().put("id", n.id).put("time", n.time).put("raw", n.raw))
        prefs.edit().putString("unread", a.toString()).putString("read", r.toString()).apply()
        for (l in listeners.toList()) l()
    }
}
