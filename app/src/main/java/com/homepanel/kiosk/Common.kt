package com.homepanel.kiosk

import android.app.Dialog
import android.view.MotionEvent
import okhttp3.Response

/** Identifiant d'entité accepté par Home Assistant (« light.cuisine ») : un seul mauvais identifiant lui fait refuser toute une liste. */
object EntityId {
    private val VALID = Regex("^(?!.+__)(?!_)[a-z0-9_]+(?<!_)\\.(?!_)[a-z0-9_]+(?<!_)$")
    fun valid(id: String): Boolean = id.length <= 255 && VALID.matches(id)
}

/**
 * Corps d'une réponse, ou null si elle est en erreur, trop grosse ou coupée en route. OkHttp avale une exception lancée dans
 * `onResponse` sans appeler `onFailure` : sans ceci, un Wi-Fi coupé pendant un téléchargement laissait l'appelant attendre pour toujours.
 */
fun Response.bytesOrNull(max: Long = 16_000_000L): ByteArray? = try {
    use { r ->
        val src = (if (r.isSuccessful) r.body else null)?.source()
        if (src == null || src.request(max + 1)) null else src.buffer.readByteArray()
    }
} catch (_: java.io.IOException) { null } catch (_: OutOfMemoryError) { null }

fun Response.textOrNull(max: Long = 16_000_000L): String? = try { bytesOrNull(max)?.toString(Charsets.UTF_8) } catch (_: OutOfMemoryError) { null }

/** Réduction d'une image de [w] × [h] affichée sur [width] pixels de large : jamais plus de 4 millions de pixels en mémoire ; 0 si elle est illisible. */
fun sampleSize(w: Int, h: Int, width: Int): Int {
    if (w <= 0 || h <= 0) return 0
    var s = 1
    while (w / (s * 2) >= width.coerceAtLeast(1)) s *= 2
    while ((w / s).toLong() * (h / s) > 4_000_000L) s *= 2
    return s
}

/**
 * Fenêtre du tableau de bord. Une fenêtre reçoit ses touchers sans passer par l'écran : sans ceci, la veille se mettait en marche
 * pendant qu'on s'en servait. L'écran connaît aussi ses fenêtres ouvertes (il ne se reconstruit pas dessous, et les ferme en veille).
 */
open class SheetDialog(private val act: MainActivity, theme: Int = 0) : Dialog(act, theme) {
    private var swallow = false

    override fun show() {
        if (act.isFinishing || act.isDestroyed) return
        super.show()
        act.openSheets.add(this)
    }

    override fun onStop() { super.onStop(); act.openSheets.remove(this) }

    /** L'écran a pu être détruit entre-temps : Android a alors déjà retiré la fenêtre. */
    override fun dismiss() { if (act.isDestroyed) act.openSheets.remove(this) else super.dismiss() }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) swallow = act.dimmed
        act.onMotion()
        return swallow || super.dispatchTouchEvent(ev)
    }
}
