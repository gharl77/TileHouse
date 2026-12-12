package com.homepanel.kiosk

import android.content.Intent
import android.os.SystemClock

/**
 * Entités event.* (sonnette, détection) : leur état est l'heure de leur dernier événement. Home Assistant qui redémarre les rend
 * muettes, puis les ramène avec cette même heure, parfois d'hier : sans ce tri, la tablette annonçait un visiteur en pleine nuit.
 */
class EventWatch {
    private val last = HashMap<String, String>()
    /** Entités dont le prochain état peut dater : la connexion a été coupée, ou elles ne répondaient plus. */
    private val doubtful = HashSet<String>()

    fun connectionLost() { doubtful.addAll(last.keys) }
    fun keep(ids: Set<String>) { last.keys.retainAll(ids); doubtful.retainAll(ids) }

    /**
     * L'état [state] qui vient d'arriver est-il un nouvel événement ? Son âge n'est regardé qu'après une absence : l'horloge d'une
     * tablette sans Internet peut être fausse, et un vrai coup de sonnette ne doit pas se perdre pour autant.
     */
    fun isNew(id: String, state: String, now: Long): Boolean {
        if (isSilent(state)) {
            last.putIfAbsent(id, state)
            // « unknown » : elle répond, et n'a pas encore eu d'événement. Le prochain sera donc un vrai.
            if (state == "unavailable") doubtful.add(id) else doubtful.remove(id)
            return false
        }
        val before = last.put(id, state)
        val doubt = doubtful.remove(id)
        // Premier état reçu, ou même heure qu'avant : rien de nouveau.
        if (before == null || before == state) return false
        return !doubt || CameraHealth.iso(state)?.let { now - it < 120_000L } ?: true
    }
}

/**
 * Alerte « personne détectée » : quand le détecteur de personne d'une caméra des pièces passe
 * à « on », la vue live de cette caméra s'ouvre en plein écran pendant quelques secondes.
 * Les détecteurs sont trouvés sur l'appareil de chaque caméra (Eufy : binary_sensor.<cam>_person)
 * et suivis en permanence, même si la pièce n'est pas affichée.
 */
class PersonAlerts(private val app: App) : HaClient.Listener {
    /** Détecteur → caméra. */
    private var sensors: Map<String, String> = emptyMap()
    /** Sonnettes : entités de coup de sonnette → caméra. */
    private var rings: Map<String, String> = emptyMap()
    /** Une sonnette a-t-elle été trouvée parmi les caméras des pièces ? */
    val hasBell: Boolean get() = rings.isNotEmpty()
    private val last = HashMap<String, String>()
    private val events = EventWatch()
    private val lastAlert = HashMap<String, Long>()
    private val lastRing = HashMap<String, Long>()
    private var scanning = false
    /** Les caméras ont changé pendant une recherche : on la refait ensuite. */
    private var scanAgain = false
    private val retryScan = Runnable { rescan() }

    init { app.ha.addListener(this) }

    override fun onHaStatus(status: HaClient.Status) {
        if (status == HaClient.Status.CONNECTED) rescan() else events.connectionLost()
    }

    /** Recherche les détecteurs des caméras présentes dans les pièces (à la connexion et quand les pièces changent). */
    fun rescan() {
        main.removeCallbacks(retryScan)
        // Sans connexion, aucune réponse possible : la recherche se fera en se connectant.
        if (app.ha.demo || app.ha.status != HaClient.Status.CONNECTED) return
        if (scanning) { scanAgain = true; return }
        val cams = app.config.rooms.flatMap { r -> r.entities.map { it.id } }.filter { it.startsWith("camera.") }.distinct()
        // Les caméras de l'accueil n'alertent pas, mais leur vignette dit aussi si elles sont hors ligne.
        val shown = (cams + app.config.homeCameras).distinct()
        if (shown.isEmpty()) { apply(emptyMap(), emptyMap(), emptySet()); return }
        scanning = true
        val found = HashMap<String, String>()
        val ring = HashMap<String, String>()
        val health = HashSet<String>()
        var left = shown.size
        for (c in shown) CameraResolver.resolve(app, c) { info ->
            if (c in cams) {
                for (s in info.personSensors) found.putIfAbsent(s, c)
                for (s in info.ringSensors) ring.putIfAbsent(s, c)
            }
            health.addAll(info.health)
            if (--left == 0) {
                scanning = false
                apply(found, ring, health)
                if (scanAgain) { scanAgain = false; rescan() }
                // Home Assistant démarrait et n'a pas pu tout dire : on lui redemande, sinon la sonnette resterait muette.
                else if (shown.any { CameraResolver.cached(it) == null }) main.postDelayed(retryScan, 60_000)
            }
        }
    }

    /** Détecteurs et sonnettes, plus ce dont dépend la vignette des caméras (lien, pile, image, événements) : suivis en permanence. */
    private fun apply(map: Map<String, String>, ring: Map<String, String>, health: Set<String>) {
        sensors = map
        rings = ring
        last.keys.retainAll(map.keys + ring.keys)
        events.keep(map.keys + ring.keys)
        app.ha.setExtraEntities(map.keys + ring.keys + health)
    }

    private val PERSON = setOf("person", "human", "personne", "face", "pet_person")

    override fun onHaEntities(ids: Set<String>) {
        val motionToo = app.config.alertTrigger == "motion"
        for (id in ids) {
            rings[id]?.let { cam -> checkRing(id, cam); return@let }
            val cam = sensors[id] ?: continue
            val e = app.ha.states[id] ?: continue
            val st = e.state
            if (id.startsWith("event.")) {
                // Entité event : l'état (horodatage) change à chaque détection ; event_type dit quoi.
                if (!events.isNew(id, st, System.currentTimeMillis())) continue
                val type = e.attrs.str("event_type").lowercase()
                if (type in PERSON) { record(cam, "person"); trigger(cam, true) }
                else if (motionToo && type.isNotEmpty()) { record(cam, "motion"); trigger(cam, false) }
            } else if (last.put(id, st) == "off" && st == "on") { // rien au premier état reçu : pas une nouvelle détection
                val isPerson = id.substringAfter('.').split('_').any { it in PERSON }
                if (isPerson || motionToo) { record(cam, if (isPerson) "person" else "motion"); trigger(cam, isPerson) }
            }
        }
    }

    /** Coup de sonnette : event (event_type ring) ou binary_sensor qui passe à « on ». */
    private fun checkRing(id: String, cam: String) {
        val e = app.ha.states[id] ?: return
        val st = e.state
        val rang = if (id.startsWith("event.")) events.isNew(id, st, System.currentTimeMillis()) &&
            e.attrs.str("event_type").lowercase().let { it.isEmpty() || it == "ring" || it == "press" || it == "doorbell" }
        else last.put(id, st) == "off" && st == "on"
        if (rang) app.lastRingAt = System.currentTimeMillis()
        if (!rang || !app.config.doorbellAlert) return
        // L'event et le binary_sensor d'une même sonnette arrivent ensemble : une seule alerte.
        val now = SystemClock.elapsedRealtime()
        if (now - (lastRing[cam] ?: -60_000L) < 15_000L) return
        lastRing[cam] = now
        record(cam, "ring")
        launch(cam, "🔔  " + tr("On sonne à la porte"))
    }

    private fun trigger(camera: String, person: Boolean = true) {
        val cfg = app.config
        if (!cfg.personAlert || app.ha.demo) return
        val now = SystemClock.elapsedRealtime()
        // Une alerte par caméra au plus toutes les 30 s ; jamais par-dessus un live déjà ouvert.
        if (now - (lastAlert[camera] ?: -60_000L) < 30_000L) return
        if (LiveActivity.showing != null) return
        lastAlert[camera] = now
        launch(camera, if (person) "🚶  " + tr("Personne détectée") else "〰  " + tr("Mouvement détecté"))
    }

    private fun launch(camera: String, reason: String) {
        val cfg = app.config
        if (app.ha.demo || LiveActivity.showing == camera) return
        val now = SystemClock.elapsedRealtime()
        lastAlert[camera] = now
        // Alarme de fumée ou de fuite en cours : la caméra cacherait l'écran rouge et son bouton d'arrêt. L'alerte reste dans la cloche.
        if (app.safety.active.isNotEmpty()) return
        val room = cfg.rooms.firstOrNull { r -> r.find(camera) != null }
        val re = room?.find(camera)
        val name = if (re != null) Present.displayName(re, app.ha.states[camera], room.name) else camera.substringAfter('.')
        app.startActivity(Intent(app, LiveActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(LiveActivity.EXTRA_ID, camera)
            .putExtra(LiveActivity.EXTRA_NAME, name)
            .putExtra(LiveActivity.EXTRA_ALERT, cfg.alertSeconds)
            .putExtra(LiveActivity.EXTRA_REASON, reason))
    }

    private val lastRecord = HashMap<String, Long>()
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /**
     * Garde l'alerte dans le centre de notifications : titre, heure et capture de la caméra
     * (prise quelques secondes après la détection, le temps que l'image de l'événement soit à jour).
     * Pas d'encadré ni de son : la vue live s'en charge.
     */
    fun record(camera: String, kind: String) {
        val cfg = app.config
        if (kind == "ring" && !cfg.doorbellAlert) return
        if (kind != "ring" && !cfg.personAlert) return
        val now = SystemClock.elapsedRealtime()
        val key = "$camera/$kind"
        if (now - (lastRecord[key] ?: -120_000L) < 60_000L) return // une entrée par minute et par caméra
        lastRecord[key] = now
        val room = cfg.rooms.firstOrNull { r -> r.find(camera) != null }
        val re = room?.find(camera)
        val name = if (re != null) Present.displayName(re, app.ha.states[camera], room.name) else camera.substringAfter('.')
        val (title, icon, color) = when (kind) {
            "ring" -> Triple(tr("On sonne à la porte"), "🔔", "blue")
            "person" -> Triple(tr("Personne détectée"), "🚶", "orange")
            else -> Triple(tr("Mouvement détecté"), "〰", "amber")
        }
        main.postDelayed({
            app.snapshots.load(camera, 640) { bmp ->
                var path = ""
                if (bmp != null) try {
                    val dir = java.io.File(app.filesDir, "notices").apply { mkdirs() }
                    val f = java.io.File(dir, "cam_${System.currentTimeMillis()}.jpg")
                    f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, it) }
                    path = f.path
                } catch (_: Exception) {} finally { bmp.recycle() }
                app.notices.add(org.json.JSONObject()
                    .put("title", "$title · $name").put("message", "").put("icon", icon).put("color", color)
                    .put("kind", "camera").put("camera", camera).put("imageFile", path).toString())
            }
        }, 5000)
    }

    /** Pour tester depuis la page web. */
    fun test(camera: String, ring: Boolean = false) {
        lastAlert.remove(camera); lastRecord.clear()
        if (ring) { record(camera, "ring"); launch(camera, "🔔  " + tr("On sonne à la porte")) } else { record(camera, "person"); trigger(camera) }
    }
}
