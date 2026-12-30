package com.homepanel.kiosk

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Mini serveur HTTP (sans dépendance) qui sert la page de configuration
 * et une petite API JSON. Toutes les modifications passent par le thread principal.
 */
class WebServer(private val app: App) {
    /** Change à chaque installation, même d'une version qui porte le même numéro. */
    private val buildStamp: String by lazy {
        val info = try { app.packageManager.getPackageInfo(app.packageName, 0) } catch (_: Exception) { null }
        (info?.versionName ?: "") + "-" + (info?.lastUpdateTime ?: 0L)
    }
    internal class Reply(val code: Int, val type: String, val body: String)

    @Volatile private var server: ServerSocket? = null
    @Volatile var port = 0
        private set
    private val main = Handler(Looper.getMainLooper())
    private val tries = PinTries()
    /** Connexions ouvertes, et l'heure de leur arrivée. */
    private val clients = ConcurrentHashMap<Socket, Long>()
    private val uploading = AtomicBoolean()
    private val releaseCatalog = Runnable { app.catalog = null }

    val isRunning get() = server != null

    fun start() {
        if (server != null) return
        val ss = bind(8080) ?: bind(8081) ?: return
        server = ss
        port = ss.localPort
        Thread({ acceptLoop(ss) }, "web-config").apply { isDaemon = true; start() }
    }

    fun stop() {
        try { server?.close() } catch (_: IOException) {}
        server = null
    }

    fun url(): String? = if (isRunning) localIp()?.let { "http://$it:$port" } else null

    private fun bind(p: Int): ServerSocket? = try {
        ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(p)) }
    } catch (_: IOException) { null }

    private fun acceptLoop(ss: ServerSocket) {
        while (!ss.isClosed) {
            val s = try { ss.accept() } catch (_: IOException) {
                // Une erreur passagère (trop de fichiers ouverts) ne ferme pas la page jusqu'au prochain démarrage.
                if (ss.isClosed) break
                SystemClock.sleep(200); continue
            }
            try {
                if (!admit(s)) { s.close(); continue }
                Thread({ try { handle(s) } finally { clients.remove(s) } }, "web-req").apply { isDaemon = true; start() }
            } catch (_: Throwable) { // plus de mémoire pour un fil : on laisse tomber cette demande, pas l'application
                clients.remove(s)
                try { s.close() } catch (_: IOException) {}
            }
        }
    }

    /**
     * Fait une place à la connexion [s], ou faux si tout est pris : chacune occupe un fil et de la mémoire, et un seul appareil du Wi-Fi
     * pouvait en ouvrir jusqu'à arrêter l'app. Complet, on ferme la plus ancienne si elle traîne depuis plus d'une minute.
     */
    private fun admit(s: Socket): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (clients.size >= MAX_CLIENTS) {
            val old = clients.entries.minByOrNull { it.value }?.takeIf { now - it.value > 60_000L }?.key ?: return false
            clients.remove(old)
            try { old.close() } catch (_: IOException) {}
        }
        clients[s] = now
        return true
    }

    // ------------------------------------------------------------ HTTP

    private fun handle(sock: Socket) {
        sock.use { s ->
            try {
                s.soTimeout = 15_000
                val input = BufferedInputStream(s.getInputStream())
                val parts = (readLine(input) ?: return).split(" ")
                if (parts.size < 2) return
                val method = parts[0]
                val path = parts[1].substringBefore('?')
                val headers = HashMap<String, String>()
                var lines = 0
                while (true) {
                    val l = readLine(input) ?: return
                    if (l.isEmpty()) break
                    if (++lines > 64) return // un navigateur en envoie une vingtaine ; une suite sans fin remplirait la mémoire
                    val i = l.indexOf(':')
                    if (i > 0) headers[l.substring(0, i).trim().lowercase()] = l.substring(i + 1).trim()
                }
                val len = headers["content-length"]?.toIntOrNull() ?: 0
                // Avec un code PIN, un site Internet ne peut rien demander : la page peut alors s'ouvrir par n'importe quel nom.
                if (app.config.pin.isEmpty() && !Guard.localHost(headers["host"], app.config.url)) {
                    respond(s, Reply(403, "text/plain", tr("Ouvrez cette page avec l'adresse IP de la tablette, ou choisissez un code PIN sur la tablette (Réglages, Accès) : sans lui, un site Internet pourrait se faire passer pour elle.")))
                    return
                }
                val who = s.inetAddress?.hostAddress.orEmpty()
                if (method == "POST" && path == "/api/update/upload") { respond(s, upload(headers, input, len, who)); return }
                if (method == "POST" && path == "/api/wallpaper/upload") { respond(s, uploadWallpaper(headers, input, len, who)); return }
                if (method == "POST" && path == "/api/avatar/upload") { respond(s, uploadAvatar(headers, input, len, java.net.URLDecoder.decode(headers["x-entity"].orEmpty(), "UTF-8"), who)); return }
                if (len > 2_000_000) { respond(s, Reply(413, JSON, err(tr("Requête trop grosse")))); return }
                // Throwable : des milliers de crochets imbriqués font déborder la pile du lecteur JSON, et l'erreur fermait l'application.
                val reply = try {
                    // Lu une seule fois : un code posé pendant que la demande est en route ne doit pas passer pour un code donné par elle.
                    val pin = app.config.pin
                    // Le code d'abord, le corps ensuite : un inconnu faisait garder à la tablette jusqu'à deux mégaoctets par connexion,
                    // le temps d'être refusé.
                    answer(input, len, open(method, path) ?: checkPin(pin, headers["x-pin"], who)) { route(method, path, headers, it, pin) }
                } catch (e: Throwable) {
                    Reply(400, JSON, err(e.message ?: tr("Requête invalide")))
                }
                respond(s, reply)
            } catch (_: Throwable) {
            }
        }
    }

    private fun readLine(i: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = i.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(c.toChar())
            if (sb.length > 8192) return null
        }
    }

    private fun respond(s: Socket, r: Reply) {
        val bytes = r.body.toByteArray(Charsets.UTF_8)
        val reason = when (r.code) { 200 -> "OK"; 401 -> "Unauthorized"; 404 -> "Not Found"; 429 -> "Too Many Requests"; else -> "Error" }
        val head = "HTTP/1.1 ${r.code} $reason\r\n" +
            "Content-Type: ${r.type}; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            // Une réponse est ce que dit son type, jamais une page ; et l'adresse de la tablette ne suit pas un lien vers l'extérieur.
            "X-Content-Type-Options: nosniff\r\n" +
            "Referrer-Policy: same-origin\r\n" +
            // Seul Home Assistant (et la page elle-même) peut intégrer cette page dans un cadre.
            "Content-Security-Policy: frame-ancestors 'self' ${haOrigin()}\r\n" +
            "Connection: close\r\n\r\n"
        val out = s.getOutputStream()
        out.write(head.toByteArray(Charsets.ISO_8859_1))
        out.write(bytes)
        out.flush()
    }

    // ------------------------------------------------------------ API

    /** Ce qui se demande sans code PIN, et sans corps : la page, ses traductions, l'empreinte de la version. Null pour tout le reste. */
    private fun open(method: String, path: String): Reply? {
        if (method == "GET" && (path == "/" || path == "/index.html")) {
            val html = app.assets.open("config.html").use { it.readBytes().toString(Charsets.UTF_8) }
            return Reply(200, "text/html", html)
        }
        if (!path.startsWith("/api/")) return Reply(404, "text/plain", "Introuvable")
        if (method == "GET" && path == "/api/i18n") {
            val dict = JSONObject()
            if (I18n.english) for ((k, v) in I18n.EN) dict.put(k, v)
            return ok(JSONObject().put("english", I18n.english).put("dict", dict))
        }
        // Empreinte de la version installée (numéro et moment de l'installation) : la page la relit pour se recharger après
        // une mise à jour. Sans code d'accès, comme les traductions : elle ne dit rien de la maison.
        if (method == "GET" && path == "/api/build") return ok(JSONObject().put("build", buildStamp))
        return null
    }

    /** Le reste de l'API, une fois le code PIN ([pin], vérifié avant de lire le corps) accepté. */
    private fun route(method: String, path: String, headers: Map<String, String>, body: String, pin: String): Reply {
        /** La demande vient de quelqu'un qui connaît le code PIN (et non d'une tablette qui n'en a pas). */
        val known = pin.isNotEmpty()
        // Protection CSRF simple : l'API n'accepte que les requêtes JSON de la page elle-même.
        if (method == "POST" && headers["content-type"]?.startsWith("application/json") != true) {
            return Reply(400, JSON, err(tr("Type de contenu invalide")))
        }
        val req = if (body.isBlank()) JSONObject() else JSONObject(body)

        return when ("$method $path") {
            "GET /api/state" -> ok(onMain { state() })
            // Vérifier et changer d'un seul trait, sur le fil principal : entre les deux, une autre demande (quitter la démo) changeait la donne.
            "POST /api/connection" -> onMain {
                val cfg = app.config
                var u = Guard.scheme(req.str("url")).trimEnd('/')
                if (u.isNotEmpty() && !u.startsWith("http://") && !u.startsWith("https://")) u = "http://$u"
                if (u.isNotEmpty() && Guard.origin(u).isEmpty()) return@onMain Reply(400, JSON, err(tr("Adresse invalide")))
                refuseLeak(req, known)?.let { return@onMain it }
                val t = req.str("token").trim()
                val broker = cfg.mqttHost
                if (!known && Guard.moves(cfg.url, u, saved = true, given = false)) cfg.keepAddresses()
                // Le jeton d'abord : jamais l'ancien jeton avec la nouvelle adresse.
                if (t.isNotEmpty()) cfg.token = t
                if (u.isNotEmpty()) cfg.url = u
                app.catalog = null
                if (cfg.demo) app.markDemo(false) // se connecter pour de vrai quitte la démo (et ses notifications d'exemple)
                if (cfg.isConfigured || app.ha.demo) app.ha.configure(cfg.url, cfg.token)
                app.ha.setEntities(cfg.allEntityIds())
                // Sans adresse à lui, MQTT suit Home Assistant : il restait sur l'ancienne machine, ou arrêté après une première installation.
                if (cfg.mqttHost != broker) app.mqtt.restart()
                app.notifyConfigChanged()
                ok(state())
            }
            "POST /api/update/check" -> {
                val latch = CountDownLatch(1)
                main.post { app.updater.check { latch.countDown() } }
                latch.await(20, TimeUnit.SECONDS)
                ok(onMain { updateState() })
            }
            "POST /api/update/install" -> ok(onMain { app.updater.installLatest(); updateState() })
            "POST /api/notify" -> ok(onMain {
                app.receiveNotice(Guard.notice(req.optString("message"), known))
                JSONObject().put("ok", true)
            })
            "POST /api/notes/add" -> ok(onMain { JSONObject().put("ok", FamilyNotes.add(app, req.str("text"), req.str("author"), req.str("keep"))).put("notes", FamilyNotes.toJson(FamilyNotes.all(app))) })
            "POST /api/notes/remove" -> ok(onMain { FamilyNotes.remove(app, req.optLong("id")); JSONObject().put("ok", true).put("notes", FamilyNotes.toJson(FamilyNotes.all(app))) })
            "POST /api/home/preview" -> ok(onMain { JSONObject().put("ok", app.onHomePreview?.invoke(req.str("moment")) == true) })
            "POST /api/launch/preview" -> ok(onMain { JSONObject().put("ok", Launch.applies(req.str("id")) && app.onLaunchPreview?.invoke(req.str("id")) == true) })
            "POST /api/safety/test" -> ok(onMain { app.safety.test(req.optBoolean("keepVolume"), req.optBoolean("leak")); JSONObject().put("ok", true) })
            "POST /api/alert/test" -> {
                val cam = req.str("camera")
                if (!cam.startsWith("camera.") || !EntityId.valid(cam)) return Reply(400, JSON, err(tr("Requête invalide")))
                ok(onMain { app.alerts.test(cam, req.optBoolean("ring")); JSONObject().put("ok", true) })
            }
            "POST /api/demo" -> ok(onMain { app.setDemo(req.optBoolean("on")); state() })
            "POST /api/rooms" -> onMain {
                val cfg = app.config
                // Refuse une liste basée sur une ancienne version (page périmée ou autre appareil).
                if (req.optInt("rev", -1) != cfg.roomsRev) {
                    return@onMain Reply(409, JSON, state().put("error", tr("Les pièces ont été modifiées ailleurs : liste rechargée.")).toString())
                }
                val parsed = cfg.parseRooms(req.getJSONArray("rooms"))
                cfg.rooms.clear()
                cfg.rooms.addAll(parsed)
                cfg.saveRooms()
                app.ha.setEntities(cfg.allEntityIds())
                app.notifyConfigChanged()
                ok(state())
            }
            "POST /api/settings" -> onMain {
                val cfg = app.config
                val refused = (if (cfg.demo) null else refuseLeak(req, known)) ?: refuseFirstPin(req, known)
                if (refused != null) return@onMain refused
                val newPin = if (!req.has("pin")) null else Guard.newPin(req.str("pin"), cfg.pin)
                    ?: return@onMain Reply(400, JSON, err(tr("Le code doit contenir de 4 à 12 chiffres.")))
                // Arrière-plan : un thème OU un fond d'écran. Choisir l'un retire l'autre.
                when (req.str("background")) { "theme" -> cfg.chooseTheme(); "wallpaper" -> cfg.chooseWallpaper() }
                if (req.has("wallpaper")) req.str("wallpaper").let { k ->
                    if (Wallpapers.available(app, cfg, k)) cfg.chooseWallpaper(k)
                }
                if (req.has("language")) cfg.language = req.str("language").let { if (it in setOf("auto", "fr", "en")) it else "auto" }
                if (req.has("theme")) req.str("theme").let { k -> if (k == Themes.AUTO || Themes.get(k) != null) cfg.chooseTheme(k) else cfg.chooseWallpaper() }
                if (req.has("photoVeilLevel")) cfg.photoVeilLevel = req.optInt("photoVeilLevel", 50)
                req.optJSONArray("autoHolidays")?.let { a -> cfg.autoHolidays = (0 until a.length()).map { a.getString(it) }.filter { it in Themes.AUTO_HOLIDAYS }.toSet() }
                if (req.has("layout")) cfg.layout = req.str("layout")
                if (req.has("homeStyle")) cfg.homeStyle = req.str("homeStyle")
                if (req.has("homeFixedOrder")) cfg.homeFixedOrder = req.optBoolean("homeFixedOrder", false)
                // Réglage de l'accueil par priorité : relu et remis en forme avant d'être enregistré ; null = réglage d'origine.
                if (req.has("homePlan")) cfg.homePlan = req.optJSONObject("homePlan")?.let { HomeFlow.planJson(HomeFlow.parsePlan(it.toString())).toString() } ?: ""
                if (req.has("attentionDelay")) cfg.attentionDelay = req.optInt("attentionDelay", 5)
                // Niveau et délai par type d'alerte : relus avant d'être enregistrés ; null = règles d'origine.
                if (req.has("attentionRules")) cfg.attentionRules = req.optJSONObject("attentionRules")?.let { HomeFlow.rulesJson(HomeFlow.parseRules(it.toString(), cfg.attentionDelay)).toString() } ?: ""
                req.optJSONArray("normalOn")?.let { a -> cfg.normalOn = (0 until a.length()).map { a.optString(it) } }
                if (req.has("homeCardOptions")) cfg.homeCardOptions = req.optJSONObject("homeCardOptions")?.toString()?.takeIf { it.length < 20_000 } ?: ""
                req.optJSONArray("alertOn")?.let { a -> cfg.alertOn = (0 until a.length()).map { a.optString(it) }.filter { it.isNotEmpty() } }
                req.optJSONArray("alertOff")?.let { a -> cfg.alertOff = (0 until a.length()).map { a.optString(it) }.filter { it.isNotEmpty() } }
                if (req.has("skin")) cfg.skin = req.str("skin").let { k -> if (k in Skin.keys) k else "homekit" }
                if (req.has("nightSkin")) cfg.nightSkin = req.str("nightSkin").let { k -> if (k in Skin.keys) k else "" }
                if (req.has("nightSkinStart")) cfg.nightSkinStart = req.optInt("nightSkinStart", 19 * 60)
                if (req.has("nightSkinEnd")) cfg.nightSkinEnd = req.optInt("nightSkinEnd", 7 * 60)
                if (req.has("dim")) cfg.dimMinutes = req.optInt("dim", 0).coerceIn(0, 240)
                if (req.has("motionWake")) cfg.motionWake = req.optBoolean("motionWake")
                if (req.has("dimStyle")) cfg.dimStyle = req.str("dimStyle")
                if (req.has("dimBrightness")) cfg.dimBrightness = req.optInt("dimBrightness", 10)
                if (req.has("brightness")) cfg.brightness = req.optInt("brightness", -1).let { if (it <= 0) -1 else it.coerceIn(5, 100) }
                if (req.has("group")) cfg.groupByCategory = req.optBoolean("group")
                if (req.has("clock")) cfg.showClock = req.optBoolean("clock")
                if (req.has("battery")) cfg.showBattery = req.optBoolean("battery")
                if (req.has("noticeSeconds")) cfg.noticeSeconds = req.optInt("noticeSeconds", 30)
                if (req.has("quietEnabled")) cfg.quietEnabled = req.optBoolean("quietEnabled")
                if (req.has("soundsEnabled")) cfg.soundsEnabled = req.optBoolean("soundsEnabled")
                if (req.has("quietStart")) cfg.quietStart = req.optInt("quietStart", 1320)
                if (req.has("quietEnd")) cfg.quietEnd = req.optInt("quietEnd", 420)
                if (req.has("photoSource")) { cfg.photoSource = req.str("photoSource"); cfg.photoSourceName = req.str("photoSourceName") }
                if (req.has("photoSeconds")) cfg.photoSeconds = req.optInt("photoSeconds", 30)
                // En démo, la page montre des adresses vides : on ne les enregistre pas par-dessus les vraies. Les clés d'abord :
                // jamais l'ancienne clé avec la nouvelle adresse.
                if (!cfg.demo) {
                    if (req.str("musicToken").isNotBlank()) cfg.musicToken = req.str("musicToken")
                    if (req.str("immichKey").isNotBlank()) cfg.immichKey = req.str("immichKey")
                    if (req.has("immichUrl")) cfg.immichUrl = req.str("immichUrl")
                    if (req.has("musicUrl")) cfg.musicUrl = req.str("musicUrl")
                }
                if (req.has("recycleCalendar")) cfg.recycleCalendar = req.str("recycleCalendar")
                if (req.has("wasteCalendar")) cfg.wasteCalendar = req.str("wasteCalendar")
                if (req.has("recycleKeyword")) cfg.recycleKeyword = req.str("recycleKeyword")
                if (req.has("wasteKeyword")) cfg.wasteKeyword = req.str("wasteKeyword")
                if (req.has("peakCalendar")) cfg.peakCalendar = req.str("peakCalendar")
                if (!cfg.demo && req.has("coverPrice")) req.str("coverPrice").let { if (it.isEmpty() || it.startsWith("sensor.")) { cfg.coverPrice = it; app.ha.setEntities(cfg.allEntityIds()) } }
                if (req.has("peakReminder")) cfg.peakReminder = req.optInt("peakReminder", 60)
                req.optJSONArray("weatherAlerts")?.let { a -> cfg.weatherAlerts = (0 until a.length()).map { a.getString(it) } }
                if (!cfg.demo) req.optJSONArray("shortcuts")?.let { a -> cfg.shortcuts = (0 until a.length()).map { a.getString(it) }; app.refreshShortcutAreas() }
                if (!cfg.demo) req.optJSONObject("shortcutRooms")?.let { cfg.shortcutRooms = it }
                req.optJSONArray("customChips")?.let { cfg.customChips = it }
                req.optJSONArray("morningSources")?.let { cfg.morningSources = it }
                req.optJSONArray("timerPresets")?.let { cfg.timerPresets = it }
                if (!cfg.demo) req.optJSONArray("todoLists")?.let { a -> cfg.todoLists = (0 until a.length()).map { a.getString(it) }.filter { it.startsWith("todo.") }; app.ha.setEntities(cfg.allEntityIds()) }
                if (!cfg.demo) req.optJSONArray("homeFavorites")?.let { a -> cfg.homeFavorites = (0 until a.length()).map { a.getString(it) } }
                if (!cfg.demo) req.optJSONArray("previewsOff")?.let { a -> cfg.previewsOff = (0 until a.length()).map { a.getString(it) } }
                if (!cfg.demo) req.optJSONArray("homeCameras")?.let { a -> cfg.homeCameras = (0 until a.length()).map { a.getString(it) } }
                if (!cfg.demo) req.optJSONArray("hiddenSections")?.let { a -> cfg.hiddenSections = (0 until a.length()).map { a.getString(it) } }
                if (!cfg.demo) req.optJSONArray("musicPlayers")?.let { a -> cfg.musicPlayers = (0 until a.length()).map { a.getString(it) }.filter { it.startsWith("media_player.") }; app.ha.setEntities(cfg.allEntityIds()) }
                if (!cfg.demo) req.optJSONArray("sportSensors")?.let { a -> cfg.sportSensors = (0 until a.length()).map { a.getString(it) }.filter { it.startsWith("sensor.") }; app.ha.setEntities(cfg.allEntityIds()) }
                if (!cfg.demo) req.optJSONArray("energySensors")?.let { a -> cfg.energySensors = (0 until a.length()).map { a.getString(it) }.filter { it.startsWith("sensor.") }; app.ha.setEntities(cfg.allEntityIds()) }
                if (!cfg.demo) req.optJSONArray("summaryHidden")?.let { a -> cfg.summaryHidden = (0 until a.length()).map { a.getString(it) } }
                if (!cfg.demo) req.optJSONArray("summaryShown")?.let { a -> cfg.summaryShown = (0 until a.length()).map { a.getString(it) } }
                if (!cfg.demo) req.optJSONArray("nowPlayingShown")?.let { a -> cfg.nowPlayingShown = (0 until a.length()).map { a.getString(it) } }
                if (!cfg.demo) req.optJSONArray("nowPlayingHidden")?.let { a -> cfg.nowPlayingHidden = (0 until a.length()).map { a.getString(it) }.filter { it.startsWith("media_player.") } }
                if (req.has("showNowPlaying")) cfg.showNowPlaying = req.optBoolean("showNowPlaying", true)
                if (req.has("nowPlayingHeader")) cfg.nowPlayingHeader = req.optBoolean("nowPlayingHeader", true)
                if (req.has("posterSearch")) cfg.posterSearch = req.optBoolean("posterSearch", true)
                if (!cfg.demo) req.optJSONObject("fibeChannels")?.let { cfg.fibeChannels = it.toString() }
                if (req.str("tmdbKey").isNotBlank()) cfg.tmdbKey = req.str("tmdbKey")
                if (req.str("youtubeKey").isNotBlank()) cfg.youtubeKey = req.str("youtubeKey")
                if (req.has("morningStart")) cfg.morningStart = req.optInt("morningStart", 300)
                if (req.has("morningEnd")) cfg.morningEnd = req.optInt("morningEnd", 600)
                val homeExtras = listOf("weatherAlerts", "shortcuts", "customChips", "morningSources").any { req.has(it) }
                if (req.has("personAlert")) cfg.personAlert = req.optBoolean("personAlert")
                if (req.has("alertSeconds")) cfg.alertSeconds = req.optInt("alertSeconds", 20)
                if (req.has("alertTrigger")) cfg.alertTrigger = req.str("alertTrigger")
                if (req.has("doorbellAlert")) cfg.doorbellAlert = req.optBoolean("doorbellAlert")
                if (req.has("quietBlack")) cfg.quietBlack = req.optBoolean("quietBlack", true)
                if (req.has("smokeAlarm")) cfg.smokeAlarm = req.optBoolean("smokeAlarm", true)
                if (req.has("leakAlarm")) cfg.leakAlarm = req.optBoolean("leakAlarm", true)
                if (req.has("birthdayCalendar")) cfg.birthdayCalendar = req.str("birthdayCalendar")
                if (!cfg.demo) req.optJSONArray("trackers")?.let { cfg.trackers = it; app.ha.setEntities(cfg.allEntityIds()) }
                if (req.has("radarCamera")) cfg.radarCamera = req.str("radarCamera")
                if (req.has("maintenanceLow")) cfg.maintenanceLow = req.optInt("maintenanceLow", 10)
                if (req.has("nightShortcut")) cfg.nightShortcut = req.str("nightShortcut")
                if (req.has("launchSequence")) cfg.launchSequence = req.optBoolean("launchSequence", false)
                req.optJSONArray("launchSkip")?.let { a -> cfg.launchSkip = (0 until a.length()).map { a.optString(it) }.filter { it.isNotEmpty() } }
                if (req.has("departShortcut")) cfg.departShortcut = req.str("departShortcut")
                req.optJSONArray("summaryOn")?.let { a -> cfg.summaryOn = (0 until a.length()).map { a.optString(it) }.filter { it.isNotEmpty() } }
                req.optJSONArray("summaryOff")?.let { a -> cfg.summaryOff = (0 until a.length()).map { a.optString(it) }.filter { it.isNotEmpty() } }
                if (req.has("peakPowerLimit")) cfg.peakPowerLimit = req.optInt("peakPowerLimit", 50)
                if (req.has("confirmUnlock")) cfg.confirmUnlock = req.optBoolean("confirmUnlock", true)
                if (req.has("batteryLow")) cfg.batteryLow = req.optInt("batteryLow", 15)
                if (req.has("offlineChip")) cfg.offlineChip = req.optBoolean("offlineChip", true)
                if (req.has("darkBrightness")) cfg.darkBrightness = req.optInt("darkBrightness", 20)
                if (req.has("scoreBefore")) cfg.scoreBefore = req.optInt("scoreBefore", 12)
                if (req.has("scoreAfter")) cfg.scoreAfter = req.optInt("scoreAfter", 8)
                if (!cfg.demo) req.optJSONArray("wakeSensors")?.let { a -> cfg.wakeSensors = (0 until a.length()).map { a.getString(it) }.filter { it.startsWith("binary_sensor.") }; app.ha.setEntities(cfg.allEntityIds()) }
                if (!cfg.demo) req.optJSONArray("ambientLights")?.let { a -> cfg.ambientLights = (0 until a.length()).map { a.getString(it) }.filter { it.startsWith("light.") }; app.ha.setEntities(cfg.allEntityIds()) }
                if (newPin != null) cfg.pin = newPin
                // Accueil : météo, calendriers, personnes, ordre des paliers
                var subs = false
                if (req.has("weather")) { cfg.weatherEntity = req.str("weather"); subs = true }
                req.optJSONArray("calendars")?.let { a -> cfg.calendars = (0 until a.length()).map { a.getString(it) } }
                req.optJSONArray("persons")?.let { a -> cfg.persons = (0 until a.length()).map { a.getString(it) }; subs = true }
                req.optJSONObject("personPhotos")?.let { cfg.personPhotos = Avatars.clean(it) }
                req.optJSONArray("floorOrder")?.let { a -> cfg.setFloorOrder((0 until a.length()).map { a.getString(it) }) }
                if (subs || homeExtras) app.ha.setEntities(cfg.allEntityIds())
                // MQTT : connexion au broker (le mot de passe n'est jamais renvoyé)
                // En démo, ces champs affichent des valeurs d'exemple : on ne les enregistre pas par-dessus les vraies.
                var mqttRestart = false
                if (!cfg.demo) {
                    if (req.has("mqttEnabled")) { cfg.mqttEnabled = req.optBoolean("mqttEnabled"); mqttRestart = true }
                    if (req.has("mqttHost")) { cfg.mqttHost = req.str("mqttHost").trim(); mqttRestart = true }
                    if (req.has("mqttPort")) { cfg.mqttPort = req.optInt("mqttPort", 1883).coerceIn(1, 65535); mqttRestart = true }
                    if (req.has("mqttUser")) { cfg.mqttUser = req.str("mqttUser").trim(); mqttRestart = true }
                    if (req.str("mqttPass").isNotEmpty()) { cfg.mqttPass = req.str("mqttPass"); mqttRestart = true }
                    if (req.has("deviceName")) {
                        val n = req.str("deviceName").trim().take(60)
                        if (n.isNotEmpty() && n != cfg.deviceName) { cfg.deviceName = n; mqttRestart = true }
                    }
                }
                if (mqttRestart) app.mqtt.restart()
                app.notifyConfigChanged()
                ok(state())
            }
            "POST /api/export" -> {
                if (app.config.demo) return Reply(409, JSON, err(tr("Quittez le mode démo pour exporter votre configuration.")))
                // Le jeton et les mots de passe ne sortent de la tablette que pour quelqu'un qui connaît le code PIN.
                if (req.optBoolean("secrets") && !known)
                    return Reply(403, JSON, err(tr("Choisissez d'abord un code PIN sur la tablette (Réglages, Accès) : sans lui, n'importe quel appareil du Wi-Fi pourrait télécharger ces accès.")))
                ok(onMain { app.config.exportJson(req.optBoolean("secrets")) })
            }
            "POST /api/poster/test-tmdb" -> {
                val latch = CountDownLatch(1); var code = 0; var poster = false
                main.post { Posters.testTmdb { c, p -> code = c; poster = p; latch.countDown() } }
                latch.await(20, TimeUnit.SECONDS)
                ok(JSONObject().put("code", code).put("poster", poster))
            }
            "GET /api/playlog" -> ok(onMain { playLog() })
            "POST /api/playlog/clear" -> ok(onMain { PlayLog.clear(); playLog() })
            // Refuser (ou rétablir) l'affiche trouvée pour un titre : on ne la cherchera plus, le logo de la chaîne la remplace.
            "POST /api/poster/reject" -> ok(onMain {
                val key = req.str("search").take(200)
                if (key.isNotBlank() && !app.config.demo) { app.config.posterRejected = if (req.optBoolean("on", true)) app.config.posterRejected + key else app.config.posterRejected - key; Posters.forget(key) }
                playLog()
            })
            // Chercher l'affiche d'un titre du relevé, comme le ferait la tablette en l'affichant.
            "POST /api/poster/find" -> {
                val latch = CountDownLatch(1)
                main.post {
                    val line = PlayLog.find(req.str("key"))
                    if (line == null) latch.countDown() else Posters.find(PlayLog.replay(line)) { latch.countDown() }
                }
                latch.await(25, TimeUnit.SECONDS)
                ok(onMain { playLog() })
            }
            "GET /api/backups" -> ok(backupsJson())
            "POST /api/backups/now" -> {
                if (app.config.demo) return Reply(409, JSON, err(tr("Quittez le mode démo pour exporter votre configuration.")))
                onMain { Backups.run(app, force = true) }
                ok(backupsJson())
            }
            "POST /api/backups/get" -> {
                val text = Backups.read(app, req.str("name")) ?: return Reply(404, JSON, err(tr("Copie introuvable")))
                Reply(200, JSON, text)
            }
            "POST /api/restore" -> {
                val data = req.optJSONObject("config") ?: return Reply(400, JSON, err(tr("Fichier vide")))
                onMain {
                    val cfg = app.config
                    if (cfg.demo) return@onMain Reply(409, JSON, err(tr("Quittez le mode démo pour importer une sauvegarde.")))
                    val oldUrl = cfg.url; val oldToken = cfg.token
                    cfg.importJson(data, trusted = known)
                    if (cfg.url != oldUrl || cfg.token != oldToken) app.ha.configure(cfg.url, cfg.token)
                    app.ha.setEntities(cfg.allEntityIds())
                    app.mqtt.restart()
                    app.updateWebServer()
                    app.notifyConfigChanged()
                    ok(state())
                }
            }
            "GET /api/photo-sources" -> {
                // Favoris et albums Immich (clé API de l'app) pour le cadre photo.
                val latch = java.util.concurrent.CountDownLatch(1)
                var found: List<Pair<String, String>> = emptyList(); var error: String? = null
                android.os.Handler(android.os.Looper.getMainLooper()).post { PhotoFrame.sources { l, e -> found = l; error = e; latch.countDown() } }
                latch.await(20, java.util.concurrent.TimeUnit.SECONDS)
                ok(JSONObject().put("error", error ?: "")
                    .put("sources", JSONArray().also { a -> for ((n, id) in found) a.put(JSONObject().put("name", n).put("id", id)) }))
            }
            "POST /api/feed/test" -> {
                // Lit un flux RSS / Atom (lien de la carte « Ce matin ») et renvoie le nombre de nouvelles et la première.
                val url = req.str("url").trim()
                if (url.isEmpty()) return ok(JSONObject().put("ok", false).put("error", tr("Lien invalide")))
                val latch = java.util.concurrent.CountDownLatch(1)
                var feed: Feeds.Feed? = null
                // « quiet » : vérification que la page fait d'elle-même en s'ouvrant ; les nouvelles déjà lues suffisent.
                val force = !req.optBoolean("quiet")
                android.os.Handler(android.os.Looper.getMainLooper()).post { Feeds.load(url, force) { feed = it; latch.countDown() } }
                latch.await(30, java.util.concurrent.TimeUnit.SECONDS)
                val f = feed ?: return ok(JSONObject().put("ok", false).put("error", tr("Pas de réponse")))
                val first = f.items.firstOrNull()
                return ok(JSONObject().put("ok", f.items.isNotEmpty()).put("error", f.error ?: "").put("count", f.items.size)
                    .put("first", first?.title ?: "").put("images", f.items.count { it.image != null }))
            }
            "POST /api/crash/clear" -> ok(onMain { CrashLog.clear(app); app.mqtt.publishAll(); state() })
            "GET /api/wallpaper/preview" -> ok(JSONObject().put("data", if (app.config.demo) "" else PhotoWallpaper.previewBase64(app) ?: "")
                .put("immich", if (app.config.demo) "" else PhotoWallpaper.previewBase64(app, PhotoWallpaper.IMMICH) ?: ""))
            // Photos des avatars (bande dessinée) : aperçus des images envoyées, et retrait d'une image.
            "POST /api/avatar/preview" -> ok(JSONObject().apply {
                val ids = req.optJSONArray("ids")
                if (ids != null && !app.config.demo) for (i in 0 until ids.length()) Avatars.preview(app, ids.getString(i))?.let { put(ids.getString(i), it) }
            })
            "POST /api/avatar/delete" -> onMain {
                if (app.config.demo) return@onMain Reply(409, JSON, err(tr("Quittez le mode démo pour changer la photo.")))
                val id = req.str("id"); Avatars.delete(app, id)
                val cfg = app.config; cfg.personPhotos = cfg.personPhotos.apply { remove(id) }
                app.notifyConfigChanged(); ok(state())
            }
            "POST /api/wallpaper/next" -> ok(onMain { app.refreshImmichWallpaper(force = true); state() })
            "POST /api/wallpaper/delete" -> onMain {
                if (app.config.demo) return@onMain Reply(409, JSON, err(tr("Quittez le mode démo pour changer la photo.")))
                PhotoWallpaper.delete(app)
                val cfg = app.config
                if (cfg.wallpaper == PhotoWallpaper.KEY) cfg.wallpaper = "nuit"
                cfg.wallpaperRev = System.currentTimeMillis()
                app.notifyConfigChanged()
                ok(state())
            }
            "POST /api/attrs" -> {
                // Une entité vue de près : ses attributs texte (sources « texte » de Ce matin), son état et les états
                // qu'elle peut prendre (liste déroulante, sélecteur), pour les pastilles personnalisées.
                val id = req.str("entity")
                val cfg = app.config
                val out = JSONObject().put("attributes", JSONArray()).put("options", JSONArray()).put("state", "").put("name", "")
                // L'identifiant finit dans une adresse de Home Assistant : rien d'autre qu'une entité.
                if (!EntityId.valid(id)) return ok(out)
                // Copie faite sur le fil principal : les attributs d'une entité y sont modifiés en continu.
                val known = onMain { app.ha.states[id]?.let { JSONObject().put("state", it.state).put("attributes", JSONObject(it.attrs.toString())) } }
                val obj = known ?: if (app.ha.demo) null else try {
                    app.ha.http.newCall(okhttp3.Request.Builder().url(cfg.url.trimEnd('/') + "/api/states/" + id)
                        .header("Authorization", "Bearer ${cfg.token}").build()).execute().use { if (it.isSuccessful) JSONObject(it.body?.string() ?: "{}") else null }
                } catch (_: Exception) { null }
                if (obj == null) return ok(out)
                val attrs = JSONArray()
                try {
                    val a = obj.optJSONObject("attributes") ?: JSONObject()
                    out.put("state", obj.optString("state")).put("name", a.optString("friendly_name"))
                    a.optJSONArray("options")?.let { out.put("options", it) }
                    for (k in a.keys()) {
                        val v = a.opt(k)
                        if (k in setOf("friendly_name", "icon", "attribution", "unit_of_measurement", "device_class", "state_class")) continue
                        if (v is String && Guard.readableText(k, v)) attrs.put(JSONObject().put("name", k).put("preview", v.take(80)))
                    }
                } catch (_: Exception) {}
                ok(out.put("attributes", attrs))
            }
            "POST /api/crash/test" -> {
                // Deux arrêts en moins de deux minutes : l'app ne se rouvre plus d'elle-même (voir App.guardNetworkThreads).
                if (System.currentTimeMillis() - (CrashLog.last(app)?.time ?: 0L) < 120_000L)
                    return Reply(409, JSON, err(tr("L'app vient déjà de redémarrer : attendez deux minutes avant un autre essai.")))
                ok(onMain { app.testCrash(); JSONObject().put("ok", true) })
            }
            "POST /api/catalog/refresh" -> {
                onMain { app.catalog = null }
                val cat = loadCatalog() ?: return Reply(502, JSON, err(lastCatalogError ?: tr("Liste indisponible")))
                ok(catalogJson(cat))
            }
            "GET /api/catalog" -> {
                val cat = loadCatalog() ?: return Reply(502, JSON, err(lastCatalogError ?: tr("Liste indisponible")))
                ok(catalogJson(cat))
            }
            "POST /api/import" -> {
                val cat = loadCatalog() ?: return Reply(502, JSON, err(lastCatalogError ?: tr("Liste indisponible")))
                ok(onMain {
                    val n = CatalogLoader.importAreas(app.config, cat)
                    app.ha.setEntities(app.config.allEntityIds())
                    app.notifyConfigChanged()
                    state().put("imported", n)
                })
            }
            else -> Reply(404, JSON, err("Introuvable"))
        }
    }

    /** Sans code PIN ([known] faux), un jeton ou un mot de passe enregistré ne suit pas une adresse qui change de machine. */
    private fun refuseLeak(req: JSONObject, known: Boolean): Reply? = if (known || !Guard.leaks(app.config, req)) null
        else Reply(400, JSON, err(tr("L'adresse change de machine : entrez aussi le jeton ou le mot de passe. Sans code PIN, celui qui est enregistré ne la suit pas.")))

    /** Le premier code PIN se choisit sur la tablette : sinon, n'importe quel appareil du Wi-Fi pourrait en poser un. */
    private fun refuseFirstPin(req: JSONObject, known: Boolean): Reply? = if (!req.has("pin") || known || req.str("pin").none { it.isDigit() }) null
        else Reply(403, JSON, err(tr("Le premier code PIN se choisit sur la tablette : Réglages, Accès.")))

    /** Null si la demande peut continuer. [pin] : le code de la tablette ; [given] : celui de la demande, venue de l'appareil [who]. */
    private fun checkPin(pin: String, given: String?, who: String): Reply? {
        if (pin.isEmpty() && !app.config.pinUnreadable) return null
        // La page s'ouvre toujours sans code, pour savoir s'il en faut un : ce n'est pas un essai.
        if (pin.isEmpty() || given.isNullOrEmpty()) return Reply(401, JSON, err(tr("Code PIN requis")))
        val wait = tries.attempt(who, given == pin, SystemClock.elapsedRealtime())
        if (wait == PinTries.WRONG) return Reply(401, JSON, err(tr("Code PIN requis")))
        if (wait <= 0) return null
        val min = (wait + 59_999) / 60_000
        return Reply(429, JSON, err(if (min <= 1) tr("Trop d'essais. Patientez une minute.") else tr("Trop d'essais. Réessayez dans") + " $min min."))
    }

    private fun state(): JSONObject {
        val cfg = app.config
        val ha = app.ha
        val wp = JSONArray()
        Wallpapers.keys.forEachIndexed { i, k -> wp.put(JSONArray().put(k).put(Wallpapers.names[i])) }
        return JSONObject()
            .put("url", if (cfg.demo) "" else cfg.url)
            .put("hasToken", cfg.token.isNotEmpty())
            .put("status", ha.status.name)
            // Nombre d'états connus : juste après un démarrage il est encore à zéro, et les listes qui en dépendent sont incomplètes.
            .put("entityCount", ha.states.size)
            .put("demo", cfg.demo)
            .put("update", updateState())
            .put("about", About.json(app))
            .put("error", ha.lastError ?: "")
            .put("rooms", cfg.roomsToJson())
            .put("rev", cfg.roomsRev)
            .put("mqtt", JSONObject()
                .put("enabled", cfg.mqttEnabled)
                // Démo : valeurs d'exemple, pour ne montrer ni l'adresse du serveur, ni le compte, ni le nom de l'appareil.
                .put("host", if (cfg.demo) "192.168.1.10" else cfg.mqttHost)
                .put("port", cfg.mqttPort)
                .put("user", if (cfg.demo) "" else cfg.mqttUser)
                .put("hasPass", cfg.mqttPass.isNotEmpty())
                .put("connected", app.mqtt.client.connected)
                .put("status", app.mqtt.status)
                .put("deviceId", app.mqtt.id)
                .put("name", if (cfg.demo) tr("Tablette de la cuisine") else cfg.deviceName))
            .put("wallpapers", wp)
            .put("skins", JSONArray().also { a -> Skin.keys.forEachIndexed { i, k -> a.put(JSONArray().put(k).put(Skin.names[i])) } })
            .put("themes", JSONArray().also { a -> for (t in Themes.all) a.put(JSONObject().put("key", t.key).put("name", t.name).put("group", t.group).put("emoji", t.emoji)) })
            .put("home", JSONObject()
                .put("weather", cfg.weatherEntity)
                .put("calendars", JSONArray(cfg.calendars))
                .put("persons", JSONArray(cfg.persons)).put("personPhotos", cfg.personPhotos)
                .put("recycleCalendar", cfg.recycleCalendar).put("wasteCalendar", cfg.wasteCalendar)
                .put("recycleKeyword", cfg.recycleKeyword).put("wasteKeyword", cfg.wasteKeyword)
                .put("peakCalendar", cfg.peakCalendar).put("coverPrice", cfg.coverPrice).put("peakReminder", cfg.peakReminder)
                .put("weatherAlerts", JSONArray(cfg.weatherAlerts)).put("shortcuts", JSONArray(cfg.shortcuts))
                // Une scène est-elle ajoutée comme appareil d'une pièce ? (Sinon, la ligne des tuiles du tableau des raccourcis est inutile.)
                .put("sceneTiles", cfg.rooms.any { r -> r.entities.any { Launch.applies(it.id) } })
                // Raccourcis suivis de la vérification (activée à la main, ou « Bonne nuit » reconnu par son nom).
                .put("checkIds", JSONArray(cfg.shortcuts.filter { cfg.checksAfter(it, app.ha.states[it]?.name.orEmpty()) })).put("shortcutRooms", cfg.shortcutRooms).put("shortcutAreas", cfg.shortcutAreas)
                .put("customChips", cfg.customChips).put("morningSources", cfg.morningSources)
                .put("morningStart", cfg.morningStart).put("morningEnd", cfg.morningEnd)
                .put("floors", JSONArray().also { a -> for (f in cfg.floors) a.put(JSONObject().put("id", f.id).put("name", f.name)) }))
            .put("settings", JSONObject()
                .put("wallpaper", cfg.wallpaper)
                .put("background", if (cfg.themeMode) "theme" else "wallpaper")
                .put("hasPhoto", !cfg.demo && PhotoWallpaper.exists(app)).put("wallpaperRev", cfg.wallpaperRev)
                .put("wallpaperOk", JSONObject().also { o -> for (k in Wallpapers.keys) o.put(k, Wallpapers.available(app, cfg, k)) })
                .put("photoVeilLevel", cfg.photoVeilLevel)
                .put("timerPresets", cfg.timerPresets)
                .put("todoLists", JSONArray(cfg.todoLists)).put("showNowPlaying", cfg.showNowPlaying).put("nowPlayingHeader", cfg.nowPlayingHeader).put("posterSearch", cfg.posterSearch)
                .put("fibeChannels", try { JSONObject(cfg.fibeChannels) } catch (_: Exception) { JSONObject() }).put("fibeSeen", fibeSeen())
                .put("hasTmdbKey", cfg.tmdbKey.isNotEmpty()).put("hasYoutubeKey", cfg.youtubeKey.isNotEmpty()).put("nowPlayingHidden", JSONArray(cfg.nowPlayingHidden)).put("summaryHidden", JSONArray(cfg.summaryHidden)).put("summaryShown", JSONArray(cfg.summaryShown)).put("summaryDevices", summaryDevices())
                .put("nowPlayingShown", JSONArray(cfg.nowPlayingShown)).put("hiddenSections", JSONArray(cfg.hiddenSections)).put("homeFavorites", JSONArray(cfg.homeFavorites)).put("homeCameras", JSONArray(cfg.homeCameras)).put("previewsOff", JSONArray(cfg.previewsOff)).put("nowPlayingAuto", JSONArray(autoHiddenPlayers())).put("energySensors", JSONArray(cfg.energySensors)).put("musicPlayers", JSONArray(cfg.musicPlayers)).put("sportSensors", JSONArray(cfg.sportSensors))
                .put("activeTheme", cfg.activeTheme)
                .put("autoHolidays", JSONArray(cfg.autoHolidays.toList()))
                .put("holidays", JSONArray().also { a -> for (k in Themes.AUTO_HOLIDAYS) Themes.get(k)?.let { a.put(JSONArray().put(k).put(it.emoji + "  " + it.name)) } })
                .put("theme", cfg.theme)
                .put("skin", cfg.skin).put("layout", cfg.layout).put("homeStyle", cfg.homeStyle).put("homeFixedOrder", cfg.homeFixedOrder).put("homePlan", HomeFlow.planJson(HomeFlow.parsePlan(cfg.homePlan))).put("homeCards", JSONArray(HomeFlow.CARDS))
                .put("attentionRules", HomeFlow.rulesJson(HomeFlow.parseRules(cfg.attentionRules, cfg.attentionDelay))).put("homeCardOptions", try { JSONObject(cfg.homeCardOptions.ifBlank { "{}" }) } catch (_: Exception) { JSONObject() })
                .put("roomGroups", JSONArray(HomeFlow.ROOM_GROUPS)).put("noDelay", JSONArray(HomeFlow.NO_DELAY.toList()))
                // Pour chaque carte : pourquoi elle n'aurait rien à montrer, et ce qui manque à chacune de ses conditions ("" si rien).
                .put("homeNotes", JSONObject().also { o ->
                    val cards = (HomeFlow.CARDS + HomeFlow.parsePlan(cfg.homePlan).moments.flatMap { it.cards } + cfg.rooms.map { "room:" + it.id }).distinct()
                    for (c in cards) o.put(c, JSONObject().put("empty", HomeCards.empty(cfg, c)).put("conds", JSONObject().also { k ->
                        for (cond in HomeFlow.conditions(c)) k.put(cond, HomeCards.missing(cfg, app.ha.states, c, cond, app.alerts.hasBell))
                    }))
                }).put("normalOn", JSONArray(cfg.normalOn)).put("normalKinds", JSONArray(Present.NORMAL_KINDS)).put("attentionDelay", cfg.attentionDelay).put("alertOn", JSONArray(cfg.alertOn)).put("alertOff", JSONArray(cfg.alertOff))
                // Portes et fenêtres des pièces, avec leur alerte du moment (choisie, ou selon la règle d'origine).
                .put("openings", JSONArray().also { list ->
                    val on = cfg.alertOn.toSet(); val off = cfg.alertOff.toSet(); val seen = HashSet<String>()
                    for (r in cfg.rooms) for (re in r.entities) {
                        val e = app.ha.states[re.id]
                        val kind = Present.chipKind(re.id, e)?.takeIf { it == "door" || it == "window" } ?: continue
                        if (!seen.add(re.id)) continue
                        list.put(JSONObject().put("id", re.id).put("name", Present.displayName(re, e, r.name)).put("room", r.name).put("kind", kind)
                            .put("alert", HomeFlow.alerts(re.id, kind, r.name, re.name ?: e?.name.orEmpty(), on, off)))
                    }
                })
                .put("nightSkin", cfg.nightSkin).put("nightSkinStart", cfg.nightSkinStart).put("nightSkinEnd", cfg.nightSkinEnd)
                .put("language", cfg.language)
                .put("dim", cfg.dimMinutes)
                .put("motionWake", cfg.motionWake)
                .put("dimStyle", cfg.dimStyle)
                .put("dimBrightness", cfg.dimBrightness)
                .put("brightness", cfg.brightness)
                .put("frontCamera", MotionWake.hasFrontCamera(app))
                .put("cameraPermission", MotionWake.hasPermission(app))
                .put("group", cfg.groupByCategory)
                .put("clock", cfg.showClock)
                .put("battery", cfg.showBattery)
                .put("noticeSeconds", cfg.noticeSeconds)
                .put("quietEnabled", cfg.quietEnabled).put("quietStart", cfg.quietStart).put("quietEnd", cfg.quietEnd)
                .put("soundsEnabled", cfg.soundsEnabled)
                .put("photoSource", cfg.photoSource).put("photoSourceName", cfg.photoSourceName).put("photoSeconds", cfg.photoSeconds)
                // Mode démo (captures d'écran) : l'adresse réelle du serveur Immich n'est pas montrée.
                .put("immichUrl", if (cfg.demo) "" else cfg.immichUrl).put("hasImmichKey", cfg.immichKey.isNotEmpty())
                .put("musicUrl", if (cfg.demo) "" else cfg.musicUrl).put("hasMusicToken", cfg.musicToken.isNotEmpty())
                .put("unreadNotices", app.notices.count)
                .put("personAlert", cfg.personAlert)
                .put("alertSeconds", cfg.alertSeconds)
                .put("alertTrigger", cfg.alertTrigger)
                .put("doorbellAlert", cfg.doorbellAlert)
                .put("familyNotes", FamilyNotes.toJson(FamilyNotes.all(app))).put("noteAuthors", JSONArray(FamilyNotes.authors(cfg, app.ha.states)))
                .put("launchSequence", cfg.launchSequence).put("launchSkip", JSONArray(cfg.launchSkip)).put("departShortcut", cfg.departShortcut).put("summaryOn", JSONArray(cfg.summaryOn)).put("summaryOff", JSONArray(cfg.summaryOff)).put("peakPowerLimit", cfg.peakPowerLimit).put("quietBlack", cfg.quietBlack).put("smokeAlarm", cfg.smokeAlarm).put("trackers", cfg.trackers).put("radarCamera", cfg.radarCamera).put("maintenanceLow", cfg.maintenanceLow).put("birthdayCalendar", cfg.birthdayCalendar).put("nightShortcut", cfg.nightShortcut).put("leakAlarm", cfg.leakAlarm).put("confirmUnlock", cfg.confirmUnlock).put("batteryLow", cfg.batteryLow).put("offlineChip", cfg.offlineChip)
                .put("darkBrightness", cfg.darkBrightness).put("scoreBefore", cfg.scoreBefore).put("scoreAfter", cfg.scoreAfter)
                .put("wakeSensors", JSONArray(cfg.wakeSensors)).put("ambientLights", JSONArray(cfg.ambientLights))
                .put("pinSet", cfg.pin.isNotEmpty()))
    }

    /** Codes de chaîne vus dans le relevé, avec le nom que la tablette leur donne : la page propose d'y mettre un numéro. */
    private fun fibeSeen(): JSONArray {
        val out = JSONArray(); val seen = HashSet<String>()
        val log = PlayLog.json()
        for (i in 0 until log.length()) {
            val code = Channels.code(log.optJSONObject(i)?.optString("contentId").orEmpty()) ?: continue
            if (seen.add(code)) out.put(JSONObject().put("code", code).put("name", Channels.name(code)))
        }
        return out
    }

    /** Le relevé de lecture, avec les affiches refusées à la main. */
    private fun playLog() = JSONObject().put("entries", PlayLog.json()).put("rejected", JSONArray(if (app.config.demo) emptyList() else app.config.posterRejected.toList()))

    /** Lumières, serrures, portes, fenêtres et stores des pièces : ce que la page propose pour les pastilles de l'accueil. */
    private fun summaryDevices(): JSONArray {
        val out = JSONArray()
        val seen = HashSet<String>()
        for (room in app.config.rooms) for (re in room.entities) {
            val e = app.ha.states[re.id]
            val kind = Present.chipKind(re.id, e) ?: continue
            if (kind !in setOf("light", "lock", "door", "window", "cover", "smoke") || !seen.add(re.id)) continue
            out.put(JSONObject().put("id", re.id).put("name", Present.displayName(re, e, "")).put("room", room.name).put("kind", kind)
                .put("auto", Choices.summaryHiddenByDefault(re.id, e?.name ?: "", kind)))
        }
        return out
    }

    /** Lecteurs des pièces décochés d'office pour la carte « En lecture » (assistants vocaux). */
    private fun autoHiddenPlayers(): List<String> = app.config.rooms.flatMap { it.entities }.map { it.id }.distinct()
        .filter { it.startsWith("media_player.") && Choices.playerHiddenByDefault(it, app.ha.states[it]?.name ?: "") }

    private fun backupsJson() = JSONObject().put("backups", JSONArray().also { a ->
        if (!app.config.demo) for (f in Backups.list(app)) a.put(JSONObject().put("name", f.name).put("time", f.lastModified()).put("size", f.length()))
    })

    @Volatile private var lastCatalogError: String? = null

    private fun loadCatalog(): Catalog? {
        val latch = CountDownLatch(1)
        var result: Catalog? = null
        main.post {
            CatalogLoader.load(app) { c, e ->
                result = c
                lastCatalogError = e
                latch.countDown()
            }
        }
        if (!latch.await(45, TimeUnit.SECONDS)) { lastCatalogError = tr("Home Assistant ne répond pas"); return null }
        // La liste complète est libérée après 3 min sans utilisation.
        main.removeCallbacks(releaseCatalog)
        main.postDelayed(releaseCatalog, 3 * 60_000L)
        return result
    }

    private fun catalogJson(cat: Catalog): JSONObject {
        val areas = JSONArray()
        for (a in cat.areas) areas.put(JSONObject().put("id", a.id).put("name", a.name))
        val ents = JSONArray()
        for (e in cat.entities) {
            val o = JSONObject().put("id", e.id).put("name", e.name)
            e.areaId?.let { o.put("area", it) }
            if (e.deviceClass.isNotEmpty()) o.put("dc", e.deviceClass)
            if (e.hidden) o.put("hidden", true)
            ents.put(o)
        }
        val extras = JSONObject()
        for ((dom, list) in cat.extras) {
            val a = JSONArray()
            for ((id, name) in list) a.put(JSONObject().put("id", id).put("name", name))
            extras.put(dom, a)
        }
        return JSONObject().put("areas", areas).put("entities", ents).put("extras", extras).put("partial", cat.partial)
    }

    private fun <T> onMain(block: () -> T): T {
        val latch = CountDownLatch(1)
        var result: Result<T>? = null
        main.post {
            result = runCatching(block)
            latch.countDown()
        }
        if (!latch.await(10, TimeUnit.SECONDS)) throw IOException(tr("Délai dépassé"))
        return result!!.getOrThrow()
    }

    private fun haOrigin(): String = Guard.origin(app.config.url)

    private fun ok(o: JSONObject) = Reply(200, JSON, o.toString())
    private fun updateState(): JSONObject {
        val u = app.updater
        return JSONObject().put("installed", u.installed).put("latest", u.latest?.version ?: JSONObject.NULL)
            .put("available", u.updateAvailable).put("busy", u.busy).put("status", u.status)
            .put("url", u.latest?.url ?: Updater.RELEASES_URL)
    }

    /**
     * Réception d'un APK (corps binaire). Le type de contenu particulier oblige le navigateur
     * à une vérification préalable (CORS) qu'aucun autre site ne peut passer : protection CSRF.
     */
    private fun upload(headers: Map<String, String>, input: InputStream, len: Int, who: String): Reply {
        fun refuse(r: Reply) = r.also { drain(input, len) }
        checkPin(app.config.pin, headers["x-pin"], who)?.let { return refuse(it) }
        if (headers["content-type"]?.startsWith("application/vnd.android.package-archive") != true)
            return refuse(Reply(400, JSON, err(tr("Type de contenu invalide"))))
        if (len <= 0 || len > 150_000_000) return Reply(413, JSON, err(tr("Fichier vide ou trop gros")))
        return alone {
            val file = java.io.File(app.cacheDir, "upload.apk")
            file.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var left = len
                while (left > 0) {
                    val n = input.read(buf, 0, minOf(buf.size, left))
                    if (n < 0) break
                    out.write(buf, 0, n); left -= n
                }
                if (left > 0) { file.delete(); return@alone Reply(400, JSON, err(tr("Envoi interrompu"))) }
            }
            val error = onMain { app.updater.installFile(file) }
            if (error != null) Reply(400, JSON, err(error)) else ok(onMain { updateState() })
        } ?: refuse(busyUpload())
    }

    /** Un seul envoi de fichier à la fois ([receive]), sinon null : une photo occupe toute sa taille en mémoire, et deux APK s'écriraient l'un sur l'autre. */
    private fun alone(receive: () -> Reply): Reply? {
        if (!uploading.compareAndSet(false, true)) return null
        try { return receive() } finally { uploading.set(false) }
    }

    private fun busyUpload() = Reply(429, JSON, err(tr("Un autre envoi est en cours : réessayez dans un instant.")))

    /** Reçoit une image (corps binaire) et en fait le fond d'écran « Ma photo ». */
    private fun uploadWallpaper(headers: Map<String, String>, input: InputStream, len: Int, who: String): Reply {
        fun refuse(r: Reply) = r.also { drain(input, len) }
        checkPin(app.config.pin, headers["x-pin"], who)?.let { return refuse(it) }
        if (headers["content-type"]?.startsWith("image/") != true) return refuse(Reply(400, JSON, err(tr("Type de contenu invalide"))))
        if (app.config.demo) return refuse(Reply(409, JSON, err(tr("Quittez le mode démo pour changer la photo."))))
        if (len <= 0 || len > 25_000_000) return refuse(Reply(413, JSON, err(tr("Fichier vide ou trop gros"))))
        return alone {
            val bytes = readBody(input, len)
            if (bytes.size < len) return@alone Reply(400, JSON, err(tr("Envoi interrompu")))
            PhotoWallpaper.save(app, bytes)?.let { return@alone Reply(400, JSON, err(it)) }
            ok(onMain {
                app.config.wallpaperRev = System.currentTimeMillis()
                app.config.chooseWallpaper(PhotoWallpaper.KEY)
                app.notifyConfigChanged()
                state()
            })
        } ?: refuse(busyUpload())
    }

    /** Reçoit une image (corps binaire) pour l'avatar de la présence nommée dans l'en-tête X-Entity. */
    private fun uploadAvatar(headers: Map<String, String>, input: InputStream, len: Int, id: String, who: String): Reply {
        fun refuse(r: Reply) = r.also { drain(input, len) }
        checkPin(app.config.pin, headers["x-pin"], who)?.let { return refuse(it) }
        if (headers["content-type"]?.startsWith("image/") != true) return refuse(Reply(400, JSON, err(tr("Type de contenu invalide"))))
        if (app.config.demo) return refuse(Reply(409, JSON, err(tr("Quittez le mode démo pour changer la photo."))))
        if (id.isEmpty() || id !in app.config.persons) return refuse(Reply(400, JSON, err(tr("Requête invalide"))))
        if (len <= 0 || len > 25_000_000) return refuse(Reply(413, JSON, err(tr("Fichier vide ou trop gros"))))
        return alone {
            val bytes = readBody(input, len)
            if (bytes.size < len) return@alone Reply(400, JSON, err(tr("Envoi interrompu")))
            Avatars.save(app, id, bytes)?.let { return@alone Reply(400, JSON, err(it)) }
            ok(onMain {
                val cfg = app.config; cfg.personPhotos = cfg.personPhotos.put(id, Avatars.UPLOAD)
                app.notifyConfigChanged(); state()
            })
        } ?: refuse(busyUpload())
    }

    private fun err(msg: String) = JSONObject().put("error", msg).toString()

    companion object {
        private const val JSON = "application/json"
        private const val MAX_CLIENTS = 24

        /**
         * Un refus est envoyé après avoir lu ce qui a été reçu (s'il est de taille raisonnable) : sinon le navigateur voit une connexion
         * coupée au lieu du message d'erreur. Rien n'en est gardé.
         */
        internal fun drain(input: InputStream, len: Int) {
            if (len !in 1..30_000_000) return
            val buf = ByteArray(64 * 1024); var left = len
            while (left > 0) { val n = input.read(buf, 0, minOf(buf.size, left)); if (n < 0) break; left -= n }
        }

        /**
         * Réponse à une demande de [len] octets. [early] se décide sans son corps (la page elle-même, ou le refus du code PIN) : le corps
         * est alors lu sans être gardé. Sinon il est lu en entier et remis à [route].
         */
        internal fun answer(input: InputStream, len: Int, early: Reply?, route: (String) -> Reply): Reply =
            if (early != null) early.also { drain(input, len) } else route(String(readBody(input, len), Charsets.UTF_8))

        /**
         * Lit les [len] octets d'une demande à mesure qu'ils arrivent : la taille annoncée par un inconnu ne réserve rien d'avance. Le
         * résultat est plus court si l'envoi est coupé.
         */
        fun readBody(input: InputStream, len: Int): ByteArray {
            var buf = ByteArray(len.coerceIn(0, 64 * 1024)); var off = 0
            while (off < len) {
                if (off == buf.size) buf = buf.copyOf(minOf(len, buf.size * 2))
                val n = input.read(buf, off, buf.size - off)
                if (n < 0) break
                off += n
            }
            return if (off == buf.size) buf else buf.copyOf(off)
        }

        fun localIp(): String? = try {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .sortedBy { if (it.name.startsWith("wlan")) 0 else 1 }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                ?.hostAddress
        } catch (_: Exception) { null }
    }
}
