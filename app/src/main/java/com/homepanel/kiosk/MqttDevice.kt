package com.homepanel.kiosk

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject

/**
 * La tablette comme appareil Home Assistant via MQTT (découverte automatique),
 * comme les autres appareils maison : un seul appareil regroupant réglages,
 * commandes et capteurs. Le bouton « Visiter » de HA ouvre la page de configuration.
 */
class MqttDevice(private val app: App) : MqttClient.Listener {
    private val cfg get() = app.config
    private val main = Handler(Looper.getMainLooper())
    val client = MqttClient(this)

    /**
     * Identifiant de l'appareil dans HA. Créé au premier lancement à partir de l'identifiant
     * Android, puis conservé dans la configuration (et les sauvegardes) : il ne change pas
     * si l'app est réinstallée ou signée avec une autre clé.
     */
    val id: String
        @SuppressLint("HardwareIds") get() {
            val c = cfg
            if (c.mqttDeviceId.isEmpty()) c.mqttDeviceId = "homepanel_" +
                (Settings.Secure.getString(app.contentResolver, Settings.Secure.ANDROID_ID) ?: "tablette").takeLast(6)
            return c.mqttDeviceId
        }
    private val base get() = "homepanel/$id"

    private val COMMANDS = setOf("ecran_veille", "accueil", "message", "update")

    // Commandes reçues de HA, traitées par l'écran principal
    var onScreenOff: ((Boolean) -> Unit)? = null
    var onHome: (() -> Unit)? = null


    // État publié
    var screenOff = false
        private set
    /** Pièce affichée (null = accueil). Le nom de l'accueil est traduit au moment de la publication, pas à l'avance. */
    private var screenRoom: String? = null
    val currentScreen get() = screenRoom ?: tr("Accueil")

    // Batterie
    private var level = -1
    private var charging = false
    private var plug = 0
    private var temperature = 0.0

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onBattery(intent)
    }
    private val periodic = object : Runnable {
        override fun run() {
            publishDiagnostics()
            main.postDelayed(this, 5 * 60_000L)
        }
    }

    fun start() {
        app.registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { onBattery(it) }
        restart()
    }

    /** (Re)connexion au broker avec les réglages actuels. */
    fun restart() {
        val c = cfg
        if (!c.mqttEnabled || c.mqttHost.isBlank()) { client.stop(); return }
        client.start(c.mqttHost, c.mqttPort, c.mqttUser, c.mqttPass, id, "$base/status")
    }

    val status: String
        get() = when {
            !cfg.mqttEnabled -> tr("désactivé")
            cfg.mqttHost.isBlank() -> tr("non configuré")
            client.connected -> tr("connecté")
            else -> tr("déconnecté") + (client.lastError?.let { " ($it)" } ?: "")
        }

    // ------------------------------------------------------------ MqttClient.Listener

    override fun onMqttConnected() {
        // États d'abord, puis la découverte : quand HA s'abonne au sujet d'une liste, la valeur
        // conservée est déjà dans la bonne langue.
        publishAll()
        publishDiscovery()
        client.publish("$base/status", "online", retain = true)
        client.subscribe("$base/+/set")
        main.removeCallbacks(periodic)
        main.postDelayed(periodic, 5 * 60_000L)
        app.notifyStatusChanged()
    }

    override fun onMqttDisconnected(error: String?) {
        main.removeCallbacks(periodic)
        app.notifyStatusChanged()
    }

    override fun onMqttMessage(topic: String, payload: String) {
        val key = topic.removePrefix("$base/").removeSuffix("/set")
        val v = payload.trim()
        var configChanged = false
        when (key) {
            "theme" -> {
                // « Aucun » = on affiche le fond d'écran ; un thème remplace le fond d'écran (l'un ou l'autre).
                val k = when (v) { tr("Aucun") -> ""; tr("Automatique") -> Themes.AUTO; else -> Themes.all.firstOrNull { it.name == v }?.key }
                if (k != null && k != cfg.theme) { if (k.isEmpty()) cfg.chooseWallpaper() else cfg.chooseTheme(k); configChanged = true }
            }
            "skin" -> {
                val i = Skin.names.indexOf(v)
                if (i >= 0 && Skin.keys[i] != cfg.skin) { cfg.skin = Skin.keys[i]; configChanged = true }
            }
            "skin_nuit" -> {
                val k = if (v == tr("Aucune")) "" else Skin.keys.getOrNull(Skin.names.indexOf(v))
                if (k != null && k != cfg.nightSkin) { cfg.nightSkin = k; configChanged = true }
            }
            "arriere_plan" -> {
                val wantTheme = v == tr("Thème")
                if (v == tr("Thème") || v == tr("Fond d'écran")) {
                    if (wantTheme != cfg.themeMode) { if (wantTheme) cfg.chooseTheme() else cfg.chooseWallpaper(); configChanged = true }
                }
            }
            "fond" -> {
                // Choisir un fond d'écran retire le thème. « Ma photo » est refusée tant qu'aucune photo n'est enregistrée.
                val k = Wallpapers.keys.getOrNull(Wallpapers.names.indexOf(v))
                if (k != null && Wallpapers.available(app, cfg, k)) { cfg.chooseWallpaper(k); configChanged = true }
            }
            "voile_photo" -> v.toDoubleOrNull()?.toInt()?.let { cfg.photoVeilLevel = it; configChanged = true }
            "veille" -> v.toDoubleOrNull()?.toInt()?.let { cfg.dimMinutes = it.coerceIn(0, 240); configChanged = true }
            "veille_style" -> { cfg.dimStyle = when (v) { tr("Écran noir") -> "black"; tr("Cadre photo") -> "photos"; tr("Radar") -> "radar"; tr("Ville la nuit (BD)") -> "city"; else -> "clock" }; configChanged = true }
            "heures_calmes" -> { cfg.quietEnabled = v == "ON"; configChanged = true }
            "sons" -> { cfg.soundsEnabled = v == "ON"; configChanged = true }
            "veille_luminosite" -> v.toDoubleOrNull()?.toInt()?.let { cfg.dimBrightness = it.coerceIn(1, 100); configChanged = true }
            "luminosite" -> v.toDoubleOrNull()?.toInt()?.let { cfg.brightness = it.coerceIn(5, 100); configChanged = true }
            "regrouper" -> { cfg.groupByCategory = v == "ON"; configChanged = true }
            "horloge" -> { cfg.showClock = v == "ON"; configChanged = true }
            "afficher_batterie" -> { cfg.showBattery = v == "ON"; configChanged = true }
            "ecran_veille" -> onScreenOff?.invoke(v == "ON")
            "accueil" -> onHome?.invoke()
            "message" -> app.receiveNotice(v)
            "duree_notifications" -> v.toDoubleOrNull()?.toInt()?.let { cfg.noticeSeconds = it; configChanged = true }
            "update" -> if (v == "install") app.updater.installLatest()
        }
        // Un réglage refusé (valeur inconnue) : on republie l'état pour que HA revienne à la vraie valeur.
        // Une simple commande (message, accueil, veille, mise à jour) ne republie rien.
        if (configChanged) app.notifyConfigChanged() else if (key !in COMMANDS) publishSettings()
    }

    // ------------------------------------------------------------ publication

    /** Tout l'état, à la connexion : réglages, batterie, diagnostic, mise à jour. */
    fun publishAll() {
        if (!client.connected) return
        publishSettings()
        publishTimers(force = true)
        publishBattery()
        publishDiagnostics()
        publishUpdate()
    }

    /** État des réglages et de l'écran (appelé à chaque changement de configuration). */
    fun publishSettings() {
        if (!client.connected) return
        val c = cfg
        st(sel("arriere_plan"), if (c.themeMode) tr("Thème") else tr("Fond d'écran"))
        st(sel("theme"), if (c.theme == Themes.AUTO) tr("Automatique") else Themes.get(c.theme)?.name ?: tr("Aucun"))
        st(sel("theme_affiche"), Themes.get(c.activeTheme)?.name ?: tr("Aucun"))
        st("voile_photo", c.photoVeilLevel.toString())
        st(sel("skin"), Skin.names.getOrNull(Skin.keys.indexOf(c.skin)) ?: Skin.names[0])
        st(sel("skin_nuit"), Skin.names.getOrNull(Skin.keys.indexOf(c.nightSkin)) ?: tr("Aucune"))
        st(sel("fond"), Wallpapers.names.getOrNull(Wallpapers.keys.indexOf(c.wallpaper)) ?: Wallpapers.names[0])
        st("veille", c.dimMinutes.toString())
        st("luminosite", effectiveBrightness().toString())
        st(sel("veille_style"), when (c.dimStyle) { "black" -> tr("Écran noir"); "photos" -> tr("Cadre photo"); "radar" -> tr("Radar"); "city" -> tr("Ville la nuit (BD)"); else -> tr("Heure et météo") })
        st("heures_calmes", if (c.quietEnabled) "ON" else "OFF")
        st("sons", if (c.soundsEnabled) "ON" else "OFF")
        st("veille_luminosite", c.dimBrightness.toString())
        st("regrouper", if (c.groupByCategory) "ON" else "OFF")
        st("horloge", if (c.showClock) "ON" else "OFF")
        st("afficher_batterie", if (c.showBattery) "ON" else "OFF")
        st("duree_notifications", c.noticeSeconds.toString())
        publishNotices()
        st("ecran_veille", if (screenOff) "ON" else "OFF")
        st("ecran", currentScreen)
    }

    /** Entité « update » de HA : version installée, dernière version, bouton Installer. */
    fun publishUpdate() {
        val u = app.updaterOrNull ?: return
        if (!client.connected) return
        client.publish("$base/update", u.mqttState().toString(), retain = true)
    }

    private var timersKey = ""

    /** Minuteries en cours et heure de fin de la prochaine. Rappelé chaque seconde : ne publie que si quelque chose a changé. */
    fun publishTimers(force: Boolean = false) {
        if (!client.connected) return
        val list = KitchenTimers.list
        val key = list.joinToString(",") { "${it.id}:${it.endAt}:${it.paused}" }
        if (!force && key == timersKey) return
        timersKey = key
        st("minuteries", list.size.toString())
        val next = list.filter { !it.paused }.minByOrNull { it.endAt }
        // endAt est compté depuis le démarrage de la tablette : on le ramène à l'heure réelle.
        st("minuterie_fin", next?.let { iso(System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime() + it.endAt) } ?: "None")
        client.publish("$base/minuteries_attr", JSONObject().put("minuteries", JSONArray().also { a ->
            for (t in list) a.put(JSONObject().put("nom", t.title).put("duree", t.label).put("en_pause", t.paused))
        }).toString(), retain = true)
    }

    /** Événement « minuterie terminée », pour l'annoncer ailleurs dans la maison. */
    fun timerFinished(t: KitchenTimer) {
        if (!client.connected) return
        client.publish("$base/minuterie_terminee", JSONObject().put("event_type", "terminee").put("nom", t.title).put("duree", t.label).toString(), retain = false)
    }

    /** Nombre de notifications non lues, pour Home Assistant. */
    fun publishNotices() { if (client.connected) st("notifications_non_lues", app.notices.realCount.toString()) }

    fun setScreenOff(off: Boolean) { screenOff = off; st("ecran_veille", if (off) "ON" else "OFF") }
    fun setCurrentScreen(room: String?) { screenRoom = room; st("ecran", currentScreen) }

    private fun st(key: String, value: String) = client.publish("$base/$key", value, retain = true)

    /**
     * Sujet d'état d'une liste (select) dont les options sont traduites : un sujet par langue.
     * Sinon, au changement de langue, HA relit la valeur conservée dans l'ancienne langue (« Automne »)
     * face aux nouvelles options (« Autumn ») et journalise « option invalide ».
     */
    private fun sel(key: String) = if (I18n.english) "${key}_en" else key

    /** Luminosité appliquée : réglage de l'app, sinon celle du système. */
    fun effectiveBrightness(): Int {
        if (cfg.brightness > 0) return cfg.brightness
        val sys = try { Settings.System.getInt(app.contentResolver, Settings.System.SCREEN_BRIGHTNESS) } catch (_: Exception) { 200 }
        return (sys * 100 / 255).coerceIn(5, 100)
    }

    private fun onBattery(i: Intent) {
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val newLevel = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / scale
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val newCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val newPlug = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        temperature = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0
        val changed = newLevel != level || newCharging != charging || newPlug != plug
        level = newLevel
        charging = newCharging
        plug = newPlug
        if (changed) publishBattery()
    }

    private val plugCodes = listOf(BatteryManager.BATTERY_PLUGGED_AC, BatteryManager.BATTERY_PLUGGED_USB, BatteryManager.BATTERY_PLUGGED_WIRELESS, 0)
    private fun plugName(code: Int) = when (code) {
        BatteryManager.BATTERY_PLUGGED_AC -> tr("secteur")
        BatteryManager.BATTERY_PLUGGED_USB -> "USB"
        BatteryManager.BATTERY_PLUGGED_WIRELESS -> tr("sans fil")
        else -> tr("débranché")
    }

    private fun publishBattery() {
        if (!client.connected || level < 0) return
        st("batterie", level.toString())
        st("en_charge", if (charging) "ON" else "OFF")
        st(sel("alimentation"), plugName(plug))
    }

    private fun iso(ms: Long) = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", java.util.Locale.US).format(java.util.Date(ms))

    private fun publishDiagnostics() {
        if (!client.connected) return
        st("demarrage", iso(CrashLog.startedAt))
        st("plantage", CrashLog.last(app)?.let { iso(it.time) } ?: "None")
        client.publish("$base/plantage_attr", JSONObject().apply {
            CrashLog.last(app)?.let { put("version", it.version); put("resume", it.summary) }
            put("erreurs_reseau_ignorees", CrashLog.ignored)
        }.toString(), retain = true)
        st("temperature_batterie", String.format(java.util.Locale.US, "%.1f", temperature))
        @Suppress("DEPRECATION")
        val wifi = app.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        @Suppress("DEPRECATION")
        wifi?.connectionInfo?.rssi?.let { if (it > -127 && it < 0) st("wifi", it.toString()) }
        WebServer.localIp()?.let { st("ip", it) }
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        am.getProcessMemoryInfo(intArrayOf(android.os.Process.myPid())).firstOrNull()?.let { st("memoire", (it.totalPss / 1024).toString()) }
    }

    // ------------------------------------------------------------ découverte HA

    private fun device(): JSONObject {
        val d = JSONObject()
            .put("identifiers", JSONArray().put(id))
            .put("name", cfg.deviceName)
            .put("manufacturer", Build.MANUFACTURER.replaceFirstChar { it.uppercase() })
            .put("model", "${Build.MODEL} · TileHouse")
            .put("sw_version", version)
        app.web.url()?.let { d.put("configuration_url", it) }
        return d
    }

    private val version get() = try { app.packageManager.getPackageInfo(app.packageName, 0).versionName } catch (_: Exception) { "1" }

    /**
     * Déclare une entité (découverte MQTT). [category] suit la convention de Home Assistant :
     * "config" pour un réglage de l'appareil, "diagnostic" pour une information technique,
     * null pour ce qu'on utilise au quotidien (commandes, capteurs principaux).
     */
    private fun entity(component: String, key: String, name: String, icon: String?, category: String? = null, extra: JSONObject.() -> Unit) {
        val o = JSONObject()
            .put("name", name)
            .put("unique_id", "${id}_$key")
            .put("availability_topic", "$base/status")
            .put("device", device())
            .put("origin", JSONObject().put("name", "TileHouse").put("sw_version", version).put("support_url", About.REPO_URL))
        if (icon != null) o.put("icon", icon)
        if (category != null) o.put("entity_category", category)
        o.extra()
        client.publish("homeassistant/$component/$id/$key/config", o.toString(), retain = true)
    }

    private fun publishDiscovery() {
        fun JSONObject.state(key: String) = put("state_topic", "$base/$key")
        fun JSONObject.command(key: String) = put("command_topic", "$base/$key/set")
        fun JSONObject.both(key: String, stateKey: String = key) { state(stateKey); command(key) }

        // ---- Commandes et capteurs du quotidien (sans catégorie)
        entity("number", "luminosite", tr("Luminosité de l'écran"), "mdi:brightness-6") {
            both("luminosite"); put("min", 5); put("max", 100); put("step", 5); put("unit_of_measurement", "%"); put("mode", "slider")
        }
        entity("switch", "ecran_veille", tr("Écran en veille"), "mdi:monitor-off") { both("ecran_veille") }
        entity("button", "accueil", tr("Retour à l'accueil"), "mdi:home") { command("accueil") }
        entity("notify", "message", "Message", "mdi:message-text") { command("message") }
        entity("sensor", "ecran", tr("Écran affiché"), "mdi:view-dashboard") { state("ecran") }
        entity("sensor", "notifications_non_lues", tr("Notifications non lues"), "mdi:bell-badge") {
            state("notifications_non_lues"); put("state_class", "measurement")
        }

        entity("sensor", "minuteries", tr("Minuteries en cours"), "mdi:timer-outline") {
            state("minuteries"); put("state_class", "measurement"); put("json_attributes_topic", "$base/minuteries_attr")
        }
        entity("sensor", "minuterie_fin", tr("Fin de la prochaine minuterie"), "mdi:timer-sand-complete") { state("minuterie_fin"); put("device_class", "timestamp") }
        entity("event", "minuterie_terminee", tr("Minuterie terminée"), "mdi:alarm-check") {
            state("minuterie_terminee"); put("event_types", JSONArray(listOf("terminee")))
        }

        // ---- Réglages de l'appareil (catégorie « Configuration » dans Home Assistant)
        entity("select", "skin", tr("Skin"), "mdi:brush-variant", "config") {
            both("skin", sel("skin")); put("options", JSONArray(Skin.names))
        }
        entity("select", "skin_nuit", tr("Skin de nuit"), "mdi:weather-night", "config") {
            both("skin_nuit", sel("skin_nuit")); put("options", JSONArray(listOf(tr("Aucune")) + Skin.names))
        }
        entity("select", "arriere_plan", tr("Arrière-plan"), "mdi:image-multiple", "config") {
            both("arriere_plan", sel("arriere_plan")); put("options", JSONArray(listOf(tr("Thème"), tr("Fond d'écran"))))
        }
        entity("select", "theme", tr("Thème"), "mdi:palette", "config") {
            both("theme", sel("theme")); put("options", JSONArray(listOf(tr("Aucun"), tr("Automatique")) + Themes.all.map { it.name }))
        }
        entity("sensor", "theme_affiche", tr("Thème affiché"), "mdi:palette-outline") { state(sel("theme_affiche")) }
        entity("number", "voile_photo", tr("Voile sur la photo de fond"), "mdi:circle-opacity", "config") {
            both("voile_photo"); put("min", 0); put("max", 100); put("step", 10); put("unit_of_measurement", "%"); put("mode", "slider")
        }
        entity("select", "fond", tr("Fond d'écran"), "mdi:image-filter-hdr", "config") {
            both("fond", sel("fond")); put("options", JSONArray(Wallpapers.names))
        }
        entity("switch", "regrouper", tr("Regrouper par catégorie"), "mdi:format-list-group", "config") { both("regrouper") }
        entity("switch", "horloge", tr("Afficher l'heure"), "mdi:clock-outline", "config") { both("horloge") }
        entity("switch", "afficher_batterie", tr("Afficher la batterie"), "mdi:battery-outline", "config") { both("afficher_batterie") }
        entity("number", "veille", tr("Veille après"), "mdi:timer-sand", "config") {
            both("veille"); put("min", 0); put("max", 60); put("step", 1)
            put("device_class", "duration"); put("unit_of_measurement", "min"); put("mode", "slider")
        }
        entity("select", "veille_style", tr("Écran de veille"), "mdi:sleep", "config") {
            both("veille_style", sel("veille_style")); put("options", JSONArray(listOf(tr("Heure et météo"), tr("Ville la nuit (BD)"), tr("Radar"), tr("Cadre photo"), tr("Écran noir"))))
        }
        entity("number", "veille_luminosite", tr("Luminosité en veille"), "mdi:brightness-4", "config") {
            both("veille_luminosite"); put("min", 1); put("max", 60); put("step", 1); put("unit_of_measurement", "%"); put("mode", "slider")
        }
        entity("switch", "sons", tr("Sons des notifications"), "mdi:volume-high", "config") { both("sons") }
        entity("switch", "heures_calmes", tr("Heures calmes"), "mdi:weather-night", "config") { both("heures_calmes") }
        entity("number", "duree_notifications", tr("Durée des notifications"), "mdi:timer-outline", "config") {
            both("duree_notifications"); put("min", 5); put("max", 300); put("step", 5)
            put("device_class", "duration"); put("unit_of_measurement", "s"); put("mode", "box")
        }
        entity("update", "update", "TileHouse", null, "config") {
            both("update"); put("payload_install", "install"); put("device_class", "firmware")
        }

        // ---- Informations techniques (catégorie « Diagnostic »)
        entity("sensor", "batterie", tr("Batterie"), null, "diagnostic") {
            state("batterie"); put("device_class", "battery"); put("unit_of_measurement", "%"); put("state_class", "measurement")
        }
        entity("binary_sensor", "en_charge", tr("En charge"), null, "diagnostic") {
            state("en_charge"); put("device_class", "battery_charging")
        }
        entity("sensor", "alimentation", tr("Alimentation"), "mdi:power-plug", "diagnostic") {
            state(sel("alimentation")); put("device_class", "enum"); put("options", JSONArray(plugCodes.map { plugName(it) }))
        }
        entity("sensor", "temperature_batterie", tr("Température batterie"), null, "diagnostic") {
            state("temperature_batterie"); put("device_class", "temperature"); put("unit_of_measurement", "°C"); put("state_class", "measurement")
        }
        entity("sensor", "wifi", tr("Signal Wi-Fi"), null, "diagnostic") {
            state("wifi"); put("device_class", "signal_strength"); put("unit_of_measurement", "dBm"); put("state_class", "measurement")
        }
        entity("sensor", "ip", tr("Adresse IP"), "mdi:ip-network", "diagnostic") { state("ip") }
        entity("sensor", "demarrage", tr("Dernier démarrage"), "mdi:restart", "diagnostic") { state("demarrage"); put("device_class", "timestamp") }
        entity("sensor", "plantage", tr("Dernier plantage"), "mdi:alert-octagon-outline", "diagnostic") {
            state("plantage"); put("device_class", "timestamp"); put("json_attributes_topic", "$base/plantage_attr")
        }
        entity("sensor", "memoire", tr("Mémoire utilisée"), "mdi:memory", "diagnostic") {
            state("memoire"); put("device_class", "data_size"); put("unit_of_measurement", "MB"); put("state_class", "measurement")
        }
    }
}
