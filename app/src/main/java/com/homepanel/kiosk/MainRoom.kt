package com.homepanel.kiosk

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Écran d'une pièce : tuiles d'appareils par catégorie, vignettes des caméras, toucher et appui long.
 * Fonctions de [MainActivity] regroupées par fonctionnalité ; l'état reste dans la classe.
 */

internal fun MainActivity.showRoom() {
    clearContent()
    val room = cfg.rooms[roomIndex]
    // Navigation latérale : le rail remplace la flèche de retour.
    backBtn.visibility = if (cfg.sideNav) View.GONE else View.VISIBLE
    updateRail()
    titleView.text = room.name
    // Bande dessinée : le numéro de page sous le nom de la pièce, comme dans le tableau de bord de Home Assistant.
    subtitleView.text = if (Skin.cover) "– " + (roomIndex + 1) + " –" else ""
    subtitleView.visibility = if (Skin.cover) View.VISIBLE else View.GONE
    if (Skin.cover) updateMasthead()
    // Bande dessinée : cartouche « Pendant ce temps… » (présence et lumières de la pièce) tout en haut, comme dans Home Assistant.
    if (Skin.cover) Cover.roomLine(room.entities.map { it.id }, app.ha.states)?.let { line ->
        roomLineView = sectionLabel(line).apply { textSize = 16f * Skin.textScale; setPadding(dp(2), dp(2), 0, dp(12)) }.also { content.addView(it) }
    }

    // Ordre d'une pièce : les caméras d'abord, puis les raccourcis, puis la carte « En lecture », puis les tuiles.
    // Les caméras ont toujours leur propre grille de grandes vignettes, en haut.
    val cams = room.entities.filter { Present.domain(it.id) == "camera" }
    // Navigation latérale : la caméra à gauche, les lecteurs à droite, sur la même rangée.
    playersBesideCamera = cfg.sideNav && cams.isNotEmpty() && room.entities.any { hasPlayerCard(it.id) }
    if (cams.isNotEmpty()) {
        val grid = CameraGrid(this)
        for (re in cams) {
            val v = CameraTileView(this)
            v.name = Present.displayName(re, app.ha.states[re.id], room.name)
            v.caption = meanwhile(re.id)
            v.setOnClickListener { openLive(re, room) }
            grid.addView(v)
            cameraTiles.add(re.id, v)
        }
        if (playersBesideCamera) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(grid, LinearLayout.LayoutParams(dp(400), WRAP_CONTENT))
            nowPlayingBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            row.addView(nowPlayingBox, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(12) })
            content.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4) })
        } else content.addView(grid, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4) })
        handler.post(snapshotTick)
    }
    // Raccourcis associés à cette pièce (ceux sans pièce restent sur l'accueil).
    addShortcuts(Shortcuts.forRoom(cfg, room), dp(if (cams.isEmpty()) 4 else 12))

    // Cartes des lecteurs choisis dans les réglages : toujours là, sobres quand le lecteur est éteint.
    if (!playersBesideCamera) nowPlayingBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also { content.addView(it) }
    nowPlayingKey = "?"
    updateNowPlaying()
    // Appareils suivis rattachés à cette pièce (imprimante 3D…).
    addTrackerCards(room)

    // Les capteurs résumés dans l'en-tête (température, portes, mouvement…) n'ont pas de tuile.
    val others = room.entities.filter {
        // Un lecteur qui a sa carte n'a pas de tuile : c'est l'un ou l'autre.
        Present.domain(it.id) != "camera" && !Present.isHeaderSensor(it.id, app.ha.states[it.id]) && !hasPlayerCard(it.id)
    }
    val groups: List<Pair<String?, List<RoomEntity>>> =
        if (cfg.groupByCategory) others.groupBy { Present.category(it.id) }.toSortedMap().map { Present.CATEGORIES[it.key] to it.value }
        else if (others.isEmpty()) emptyList() else listOf(null to others)

    for ((title, list) in groups) {
        if (title != null && (groups.size > 1 || cams.isNotEmpty())) {
            content.addView(sectionLabel(title).apply { setPadding(dp(2), dp(16), 0, dp(10)) })
        }
        val grid = TileGrid(this)
        for (re in list) grid.addView(deviceTile(re, room))
        content.addView(grid, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(6) })
    }
    if (room.entities.isEmpty()) {
        content.addView(label(16f, Skin.fg(0xB3), text = tr("Cette pièce est vide. Ajoutez des appareils dans les réglages.")).apply { setPadding(0, dp(24), 0, 0) })
    }
    updateChips(room)
    tiltPanels()
}

/** Tuile d'un appareil, avec son toucher, son appui long et son glissement ; elle est suivie dans [MainActivity.tiles]. */
internal fun MainActivity.deviceTile(re: RoomEntity, room: Room): TileView {
    val t = TileView(this)
    bindTile(t, re, room)
    t.setOnClickListener { onTileTap(t, re, room) }
    // Toujours consommer l'appui long : sinon il déclencherait un toucher (allumage) par erreur.
    t.setOnLongClickListener { openDetail(re, room); true }
    // Lumière à intensité variable : glisser à gauche ou à droite sur la tuile règle la luminosité.
    if (Present.domain(re.id) == "light") {
        t.slideFrom = { app.ha.states[re.id]?.takeIf { Present.supportsBrightness(it) && !Present.lost(it) }?.let { Present.brightnessPct(it) ?: 0 } }
        t.onSlide = { v -> if (!haOffline()) { Present.setBrightness(app.ha, re.id, v); t.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) } }
    }
    tiles.add(re.id, t to re)
    return t
}

internal fun MainActivity.refreshSnapshots() {
    for ((id, v) in cameraTiles.all()) {
        // Une vignette dans une carte masquée (carte sous condition) n'a pas besoin d'image.
        if (!v.isShown) continue
        val w = if (v.width > 0) v.width else dp(400)
        app.snapshots.loadFrom(id, w) { bmp, image ->
            // La pièce a pu changer entre-temps : on libère l'image si la vignette n'est plus affichée.
            val here = cameraTiles[id].any { it === v } && v.isAttachedToWindow
            if (bmp != null && here) { v.source = image; v.setBitmap(bmp) } else bmp?.recycle()
            if (here) v.describe = { t -> cameraNote(id, t) }
        }
    }
}

/**
 * Ce que dit la vignette de la caméra [id] sous son nom : l'âge de l'image (celle d'un événement date de cet événement),
 * et si la caméra est hors ligne ou sa pile faible.
 */
internal fun MainActivity.cameraNote(id: String, tile: CameraTileView): Pair<String, Boolean> {
    val s = app.ha.states
    val info = CameraResolver.cached(id)
    val image = tile.source
    val taken = if (image == null) tile.loadedWall else CameraHealth.takenAt(s[image], info?.events.orEmpty().map { s[it] })
    return CameraHealth.note(CameraHealth.offline(s[id], info?.links.orEmpty().map { s[it] }), CameraHealth.battery(info?.batteries.orEmpty().map { s[it] }),
        taken, System.currentTimeMillis(), cfg.batteryLow)
}

internal fun MainActivity.openLive(re: RoomEntity, room: Room) {
    startActivity(Intent(this, LiveActivity::class.java)
        .putExtra(LiveActivity.EXTRA_ID, re.id)
        .putExtra(LiveActivity.EXTRA_NAME, Present.displayName(re, app.ha.states[re.id], room.name)))
}

internal fun MainActivity.bindTile(t: TileView, re: RoomEntity, room: Room) {
    val e = app.ha.states[re.id]
    val status = when {
        e != null -> Present.status(e)
        app.ha.status == HaClient.Status.CONNECTED -> tr("Introuvable")
        else -> "…"
    }
    // Lumière à intensité variable allumée : son niveau remplit la tuile.
    val level = e?.takeIf { it.domain == "light" && Present.supportsBrightness(it) }?.let { Present.brightnessPct(it) }
    t.bind(Present.displayName(re, e, room.name), status, Present.active(e), Present.lost(e), Present.accent(e), Present.icon(re.id, e), level,
        switchable = Present.domain(re.id) in setOf("light", "switch", "input_boolean", "fan"),
        dimmable = e != null && e.domain == "light" && Present.supportsBrightness(e) && !Present.lost(e))
    t.sticker = if (Skin.cover) Cover.sticker(e) else null
    t.fresh = isNew(re.id)
}

/** HA injoignable : on le dit plutôt que d'ignorer le toucher sans rien montrer. */
internal fun MainActivity.haOffline(): Boolean {
    if (app.ha.demo || app.ha.status == HaClient.Status.CONNECTED) return false
    Toast.makeText(this, tr("Home Assistant ne répond pas : commande impossible pour le moment."), Toast.LENGTH_SHORT).show()
    return true
}

internal fun MainActivity.onTileTap(t: TileView, re: RoomEntity, room: Room) {
    if (Present.domain(re.id) != "camera" && haOffline()) return
    val e = app.ha.states[re.id]
    // Le toucher et l'état d'avant se notent d'abord : en mode démo, l'état change tout de suite.
    val before = e?.state
    touchedAt[re.id] = SystemClock.elapsedRealtime()
    if (Present.domain(re.id) == "climate") { openDetail(re, room); return }
    // Capteur de puissance ou d'énergie : sa tuile ouvre la fenêtre Électricité, avec sa courbe des dernières 24 heures.
    if (Present.domain(re.id) == "sensor" && e?.attrs?.str("device_class").let { it == "power" || it == "energy" }) { showEnergy(re.id); return }
    if (confirmTap(re.id, e, Present.displayName(re, e, room.name)) { onTileTouched(t, re.id, before); t.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }) return
    if (Present.tap(app.ha, re.id, e)) { onTileTouched(t, re.id, before); t.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); maybeLaunch(re.id, tile = true) }
    else if (Present.hasDetail(re.id, e)) openDetail(re, room)
}

/**
 * Un toucher qui déverrouillerait une serrure, ou ouvrirait une porte de garage ou un portail, demande d'abord confirmation (réglage
 * « Confirmer avant de déverrouiller ou d'ouvrir »). Rend vrai si la question est posée : l'appelant s'arrête là. Après « oui », c'est l'ordre
 * demandé qui part, pas l'inverse de l'état du moment : la porte a pu bouger pendant la question. [done] : l'ordre est parti.
 */
internal fun MainActivity.confirmTap(id: String, e: EntityState?, name: String, done: () -> Unit = {}): Boolean {
    if (!cfg.confirmUnlock) return false
    when {
        Present.wouldUnlock(id, e) -> confirmUnlock(name) { if (!haOffline()) { app.ha.callService("lock", "unlock", id); done() } }
        Present.wouldOpenGate(id, e) -> confirmUnlock(name, R.drawable.ic_door, tr("Ouvrir ?"), tr("Ouvrir")) { if (!haOffline()) { app.ha.callService("cover", "open_cover", id); done() } }
        else -> return false
    }
    return true
}

/**
 * « Déverrouiller la porte d'entrée ? », ou « Ouvrir ? » pour une porte de garage : rien ne part sans le second toucher. La fenêtre
 * se referme seule après 15 secondes. [onNo] : fermée sans avoir dit oui.
 */
internal fun MainActivity.confirmUnlock(name: String, icon: Int = R.drawable.ic_lock_open, question: String = tr("Déverrouiller ?"), yes: String = tr("Déverrouiller"), onNo: () -> Unit = {}, onYes: () -> Unit) {
    val d = SheetDialog(this)
    var said = false
    d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        background = Skin.panelBg(this@confirmUnlock, dpf(22))
        setPadding(dp(34), dp(28), dp(34), dp(26))
    }
    box.addView(ImageView(this).apply {
        setImageResource(icon)
        imageTintList = android.content.res.ColorStateList.valueOf(0xFFFF9F0A.toInt())
    }, LinearLayout.LayoutParams(dp(54), dp(54)))
    box.addView(label(26f, Skin.ink, true, question).apply { gravity = Gravity.CENTER; setPadding(0, dp(12), 0, dp(4)) })
    box.addView(label(18f, Skin.fg(0xCC), text = name).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(22)) })
    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
    row.addView(label(18f, Skin.ink, true, tr("Annuler")).apply {
        gravity = Gravity.CENTER; setPadding(dp(30), dp(15), dp(30), dp(15)); background = roundRect(Skin.fg(0x1F), dpf(26)); isClickable = true
        setOnClickListener { d.dismiss() }
    })
    row.addView(label(18f, 0xFF1C1C1E.toInt(), true, yes).apply {
        gravity = Gravity.CENTER; setPadding(dp(30), dp(15), dp(30), dp(15)); background = roundRect(0xFFFF9F0A.toInt(), dpf(26)); isClickable = true
        setOnClickListener { said = true; d.dismiss(); onYes() }
    }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(14) })
    box.addView(row)
    showSheet(d, box)
    d.window?.setLayout(dp(520), WindowManager.LayoutParams.WRAP_CONTENT)
    val close = Runnable { if (d.isShowing) d.dismiss() }
    handler.postDelayed(close, 15_000)
    d.setOnDismissListener { handler.removeCallbacks(close); if (!said) onNo() }
}

internal fun MainActivity.openDetail(re: RoomEntity, room: Room): Boolean {
    val e = app.ha.states[re.id]
    if (!Present.hasDetail(re.id, e)) return false
    touchedAt[re.id] = SystemClock.elapsedRealtime()
    dialog?.dismiss()
    dialog = ControlDialog(this, re.id, Present.displayName(re, e, room.name)).also { it.showImmersive() }
    return true
}
