package com.homepanel.kiosk

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Collections

class SettingsActivity : Activity(), HaClient.Listener {
    private val app get() = App.instance
    private val cfg get() = app.config

    private lateinit var urlEdit: EditText
    private lateinit var tokenEdit: EditText
    private lateinit var statusDot: TextView
    private lateinit var statusRow: View
    private lateinit var mqttRow: View
    private lateinit var webRow: View
    private lateinit var roomsBox: Card
    private lateinit var pinEdit: EditText
    private lateinit var versionText: TextView
    private lateinit var infoCard: Card
    private lateinit var memAppRow: LinearLayout
    private lateinit var memFreeRow: LinearLayout
    private var scroll: ScrollView? = null
    private lateinit var updRow: LinearLayout
    private lateinit var updButton: LinearLayout
    private val onUpdate: () -> Unit = { updateUpdateRow() }
    private var pinAtOpen = ""
    private val onConfigChanged: () -> Unit = { refreshRooms(); updateWebText() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Réglages laissés ouverts : écran éteint, une alarme de fumée sonnerait sans dire où, ni montrer comment l'arrêter.
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // --- En-tête fixe : retour, logo, nom de l'app
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(14), dp(24), dp(10))
        }
        header.addView(iconButton(R.drawable.ic_back, Color.WHITE) { finish() }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(8) }
        })
        header.addView(appLogo(46))
        header.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, 0, 0)
            addView(TextView(context).apply {
                text = getString(R.string.app_name); textSize = 24f; setTextColor(Ui.TEXT)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            })
            addView(TextView(context).apply { text = tr("Réglages"); textSize = 14f; setTextColor(Ui.MUTE) })
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        statusDot = TextView(this).apply {
            textSize = 13.5f; setTextColor(Ui.TEXT)
            setPadding(dp(12), dp(6), dp(14), dp(6))
            background = roundRect(0x1AFFFFFF, dpf(20))
        }
        header.addView(statusDot)

        val pages = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun section() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // ================= Pièces
        val rooms = section()
        rooms.addView(groupLabel(tr("Pièces")))
        roomsBox = Card(this)
        rooms.addView(roomsBox)
        rooms.addView(footnote(tr("Touchez une pièce pour choisir ses appareils. Glissez ≡ pour changer l'ordre.")))
        rooms.addView(footnote(tr("L'ordre des paliers de l'accueil se règle dans la page web (section Pièces).")))
        rooms.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(14), 0, 0)
            addView(actionButton(tr("Ajouter une pièce"), R.drawable.ic_plus) { addRoom() })
            addView(actionButton(tr("Importer les zones de Home Assistant"), R.drawable.ic_download, primary = false) { importAreas() },
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(12) })
        })

        // ================= Affichage
        val display = section()
        // Affichage est réparti en trois pages : Apparence (style), Accueil (ce qui est montré), Écran (luminosité et veille).
        val homePage = section()
        val screenPage = section()
        display.addView(groupLabel(tr("Apparence")))
        val look = Card(this).also { display.addView(it) }
        val langKeys = listOf("auto", "fr", "en")
        look.addRow(settingRow(R.drawable.ic_globe, Ui.BLUE, tr("Langue"), trailing = choice(
            listOf(tr("Automatique"), "Français", "English"), langKeys.indexOf(cfg.language).coerceAtLeast(0)) {
            if (langKeys[it] != cfg.language) { cfg.language = langKeys[it]; app.notifyConfigChanged(); recreate() }
        }))
        look.addRow(settingRow(R.drawable.ic_grid, Ui.GREEN, tr("Skin"), tr("Façon d'afficher l'accueil, les pièces et les fenêtres"), choice(
            Skin.names, Skin.keys.indexOf(cfg.skin).coerceAtLeast(0)) { cfg.skin = Skin.keys[it]; app.notifyConfigChanged() }))
        look.addRow(settingRow(R.drawable.ic_grid, Ui.TEAL, tr("Navigation"), tr("Pièces sur l'accueil, ou à gauche de l'écran avec vos favoris et vos caméras sur l'accueil"), choice(
            listOf(tr("Pièces sur l'accueil"), tr("Pièces à gauche de l'écran")), if (cfg.sideNav) 1 else 0) { cfg.layout = if (it == 1) "side" else "classic"; app.notifyConfigChanged() }))
        look.addRow(settingRow(R.drawable.ic_home, Ui.ORANGE, tr("Accueil"), tr("Classique : toutes les pastilles et les cartes dans le même ordre. Par priorité : ce qui demande une action en premier, puis les cartes selon le moment de la journée."), choice(
            listOf(tr("Classique"), tr("Par priorité")), if (cfg.homeStyle == "priority") 1 else 0) { cfg.homeStyle = if (it == 1) "priority" else "classic"; app.notifyConfigChanged() }))
        val nightKeys = listOf("") + Skin.keys
        val halfHours = (0 until 48).map { it * 30 }
        fun clock(m: Int) = "%02d:%02d".format(m / 60, m % 60)
        look.addRow(settingRow(R.drawable.ic_moon, Ui.INDIGO, tr("Skin de nuit"), tr("Remplace la skin pendant la plage horaire choisie"), choice(
            listOf(tr("Aucune")) + Skin.names, nightKeys.indexOf(cfg.nightSkin).coerceAtLeast(0)) { cfg.nightSkin = nightKeys[it]; app.notifyConfigChanged(); updateDependentRows() }))
        nightStartRow = settingRow(R.drawable.ic_clock, Ui.GRAY, tr("Début de la skin de nuit"), trailing = choice(halfHours.map { clock(it) },
            halfHours.indexOf(cfg.nightSkinStart).let { if (it < 0) 38 else it }) { cfg.nightSkinStart = halfHours[it]; app.notifyConfigChanged() })
        nightEndRow = settingRow(R.drawable.ic_clock, Ui.GRAY, tr("Fin de la skin de nuit"), trailing = choice(halfHours.map { clock(it) },
            halfHours.indexOf(cfg.nightSkinEnd).let { if (it < 0) 14 else it }) { cfg.nightSkinEnd = halfHours[it]; app.notifyConfigChanged() })
        look.addRow(nightStartRow)
        look.addRow(nightEndRow)

        // ---- Arrière-plan : un thème OU un fond d'écran, jamais les deux
        display.addView(groupLabel(tr("Arrière-plan")))
        val bg = Card(this).also { display.addView(it) }
        bg.addRow(settingRow(R.drawable.ic_image, Ui.PURPLE, tr("Arrière-plan"), tr("Un thème ou un fond d'écran : l'un ou l'autre"), choice(
            listOf(tr("Thème"), tr("Fond d'écran")), if (cfg.themeMode) 0 else 1) { i ->
            if ((i == 0) != cfg.themeMode) {
                if (i == 0) cfg.chooseTheme() else cfg.chooseWallpaper()
                app.notifyConfigChanged(); syncBackgroundRows()
            }
        }))
        val themeKeys = listOf(Themes.AUTO) + Themes.all.map { it.key }
        themeSpinner = choice(listOf("🗓  " + tr("Automatique (saison et fêtes)")) + Themes.all.map { "${it.emoji}  ${it.name}" }, themeKeys.indexOf(cfg.theme).coerceAtLeast(0)) {
            if (cfg.themeMode && themeKeys[it] != cfg.theme) { cfg.chooseTheme(themeKeys[it]); app.notifyConfigChanged() }
        }
        themeRow = settingRow(R.drawable.ic_star, Ui.ORANGE, tr("Thème"), tr("Saison ou fête : fond, motifs et salutation"), themeSpinner)
        bg.addRow(themeRow)
        wallSpinner = choice(Wallpapers.names, Wallpapers.keys.indexOf(cfg.wallpaper).coerceAtLeast(0)) {
            val key = Wallpapers.keys[it]
            when {
                cfg.themeMode || key == cfg.wallpaper -> {}
                key == PhotoWallpaper.KEY && !PhotoWallpaper.exists(this) -> pickPhoto()   // pas encore de photo : on en choisit une
                !Wallpapers.available(this, cfg, key) -> {
                    toast(tr("Pour la photo Immich du jour, configurez Immich et choisissez un album (Écran de veille → Album photo)."))
                    syncBackgroundRows()
                }
                else -> { cfg.chooseWallpaper(key); app.notifyConfigChanged(); syncBackgroundRows() }
            }
        }
        wallRow = settingRow(R.drawable.ic_image, Ui.TEAL, tr("Fond d'écran"), tr("Un dégradé, ou votre photo"), wallSpinner)
        bg.addRow(wallRow)
        photoPickRow = settingRow(R.drawable.ic_image, Ui.PINK, tr("Ma photo"), "", actionButton(tr("Choisir une photo"), primary = false) { pickPhoto() })
        bg.addRow(photoPickRow)
        val veils = listOf(10, 30, 50, 70, 90)
        veilRow = settingRow(R.drawable.ic_moon, Ui.INDIGO, tr("Voile sur la photo"), tr("Plus léger : la photo ressort. Plus fort : le texte est plus lisible."), choice(
            listOf(tr("Très léger"), tr("Léger"), tr("Normal"), tr("Fort"), tr("Très fort")),
            veils.indexOf(veils.minByOrNull { kotlin.math.abs(it - cfg.photoVeilLevel) } ?: 50)) { cfg.photoVeilLevel = veils[it]; app.notifyConfigChanged() })
        bg.addRow(veilRow)
        syncBackgroundRows()
        display.addView(footnote(tr("La photo peut aussi être envoyée depuis un ordinateur ou un téléphone, par la page web (section Apparence).")))

        homePage.addView(groupLabel(tr("Sections affichées")))
        val sections = Card(this).also { homePage.addView(it) }
        val sectionRows = listOf(
            Triple("weather", R.drawable.ic_globe, tr("Météo")), Triple("agenda", R.drawable.ic_clock, tr("Agenda")),
            Triple("shortcuts", R.drawable.ic_play, tr("Raccourcis")),
            Triple("trackers", R.drawable.ic_outlet, tr("Appareils suivis")), Triple("birthdays", R.drawable.ic_star, tr("Anniversaires")), Triple("notes", R.drawable.ic_chat, tr("Messages pour la famille")), Triple("favorites", R.drawable.ic_star, tr("Favoris de l'accueil")), Triple("previews", R.drawable.ic_list, tr("Aperçus des outils")),
            Triple("cameras", R.drawable.ic_camera, tr("Caméras de l'accueil")), Triple("energy", R.drawable.ic_bolt, tr("Électricité")))
        for ((key, icon, title) in sectionRows) sections.addRow(settingRow(icon, Ui.TEAL, title, trailing = toggle(cfg.shows(key)) { on ->
            cfg.hiddenSections = if (on) cfg.hiddenSections - key else cfg.hiddenSections + key
            app.notifyConfigChanged()
        }))
        homePage.addView(footnote(tr("Une section masquée garde ses réglages : elle revient telle quelle quand vous la réactivez.")))

        // Les outils du haut, à côté de l'heure : chacun peut être retiré (avec sa carte ou son aperçu sur l'accueil).
        homePage.addView(groupLabel(tr("Boutons du haut")))
        val tools = Card(this).also { homePage.addView(it) }
        for ((key, icon, title) in listOf(
            Triple("scores", R.drawable.ic_trophy, tr("Pointage")), Triple("timers", R.drawable.ic_timer, tr("Minuteries")),
            Triple("lists", R.drawable.ic_list, tr("Listes d'épicerie et de tâches")), Triple("music", R.drawable.ic_music, tr("Musique")),
            Triple("morning", R.drawable.ic_morning, tr("Ce matin")), Triple("bell", R.drawable.ic_bell, tr("Notifications"))))
            tools.addRow(settingRow(icon, Ui.TEAL, title, trailing = toggle(cfg.shows(key)) { on ->
                cfg.hiddenSections = if (on) cfg.hiddenSections - key else cfg.hiddenSections + key
                app.notifyConfigChanged()
            }))
        homePage.addView(footnote(tr("Retirer un bouton retire aussi sa carte ou son aperçu sur l'accueil. Sans la cloche, les notifications s'affichent toujours quand elles arrivent.")))

        homePage.addView(groupLabel(tr("Aperçus des outils")))
        val prev = Card(this).also { homePage.addView(it) }
        for ((key, icon, title) in listOf(Triple("lists", R.drawable.ic_list, tr("Listes d'épicerie et de tâches")), Triple("timers", R.drawable.ic_timer, tr("Minuteries")), Triple("scores", R.drawable.ic_trophy, tr("Pointage"))))
            prev.addRow(settingRow(icon, Ui.INDIGO, title, trailing = toggle(cfg.previews(key)) { on ->
                cfg.previewsOff = if (on) cfg.previewsOff - key else cfg.previewsOff + key
                app.notifyConfigChanged()
            }))
        homePage.addView(footnote(tr("Cartes montrées sur l'accueil quand les pièces sont à gauche de l'écran, si elles ont quelque chose à montrer.")))

        display.addView(groupLabel(tr("Tableau de bord")))
        val board = Card(this).also { display.addView(it) }
        board.addRow(settingRow(R.drawable.ic_grid, Ui.TEAL, tr("Regrouper par catégorie"), tr("Lumières, Climat, Médias…"),
            toggle(cfg.groupByCategory) { cfg.groupByCategory = it }))
        board.addRow(settingRow(R.drawable.ic_clock, Ui.INDIGO, tr("Afficher l'heure et la date"), trailing = toggle(cfg.showClock) { cfg.showClock = it }))
        board.addRow(settingRow(R.drawable.ic_bolt, Ui.GREEN, tr("Afficher la batterie"), tr("Niveau de la batterie de la tablette, à côté de l'heure"),
            toggle(cfg.showBattery) { cfg.showBattery = it; app.notifyConfigChanged() }))

        // ---- Écran : luminosité, mise en veille, écran de veille (toujours dans Affichage, comme sur Android)
        screenPage.addView(groupLabel(tr("Écran")))
        val sleepCard = Card(this).also { screenPage.addView(it) }
        val brightChoices = listOf(-1, 10, 20, 30, 40, 50, 60, 70, 80, 90, 100)
        sleepCard.addRow(settingRow(R.drawable.ic_light, Ui.ORANGE, tr("Luminosité"), tr("Luminosité de l'écran quand la tablette est active"), choice(
            brightChoices.map { if (it < 0) tr("Celle de la tablette") else "$it %" },
            brightChoices.indexOfFirst { it >= cfg.brightness }.coerceAtLeast(0).let { if (cfg.brightness <= 0) 0 else it }) {
            cfg.brightness = brightChoices[it]; app.notifyConfigChanged()
        }))
        val dimChoices = withCurrent(listOf(0, 1, 2, 5, 10, 15, 30, 60), cfg.dimMinutes)
        sleepCard.addRow(settingRow(R.drawable.ic_moon, Ui.GRAY, tr("Mise en veille"), tr("Assombrir après une période d'inactivité ; un toucher réveille l'écran"), choice(
            dimChoices.map { if (it == 0) tr("Jamais") else "$it min" }, dimChoices.indexOf(cfg.dimMinutes).coerceAtLeast(0)) {
            cfg.dimMinutes = dimChoices[it]; app.notifyConfigChanged()
        }))
        if (MotionWake.hasFrontCamera(this)) {
            motionToggle = toggle(cfg.motionWake) { on ->
                if (on && !MotionWake.hasPermission(this)) requestPermissions(arrayOf(android.Manifest.permission.CAMERA), REQ_CAMERA)
                else { cfg.motionWake = on; app.notifyConfigChanged() }
            }
            sleepCard.addRow(settingRow(R.drawable.ic_walk, Ui.GREEN, tr("Réveil par mouvement"),
                tr("La caméra avant détecte quelqu'un devant la tablette et empêche ou annule la mise en veille. Les images ne sont ni enregistrées ni envoyées."), motionToggle))
        }

        screenPage.addView(groupLabel(tr("Écran de veille")))
        val saver = Card(this).also { screenPage.addView(it) }
        val styleKeys = listOf("clock", "city", "radar", "photos", "black")
        saver.addRow(settingRow(R.drawable.ic_clock, Ui.BLUE, tr("Écran de veille"), trailing = choice(
            listOf(tr("Heure et météo"), tr("Ville la nuit (BD)"), tr("Radar"), tr("Cadre photo"), tr("Écran noir")), styleKeys.indexOf(cfg.dimStyle).coerceAtLeast(0)) {
            cfg.dimStyle = styleKeys[it]; app.notifyConfigChanged(); updatePhotoRow()
        }))
        // Cadre photo : album Immich (adresse et clé API sur la page web)
        photoRow = settingRow(R.drawable.ic_image, Ui.PINK, tr("Album photo"), cfg.photoSourceName.ifEmpty { tr("Aucun") }, chevron = true) { pickPhotoSource() }
        saver.addRow(photoRow)
        val photoChoices = listOf(10, 20, 30, 60, 120, 300)
        photoTimeRow = settingRow(R.drawable.ic_clock, Ui.PINK, tr("Changer de photo toutes les"), trailing = choice(
            photoChoices.map { if (it < 60) "$it s" else "${it / 60} min" }, photoChoices.indexOf(cfg.photoSeconds).let { if (it < 0) 2 else it }) {
            cfg.photoSeconds = photoChoices[it]; app.notifyConfigChanged()
        })
        saver.addRow(photoTimeRow)
        val dimLevels = listOf(1, 3, 5, 10, 15, 20, 30, 40, 50)
        dimLevelRow = settingRow(R.drawable.ic_moon, Ui.INDIGO, tr("Luminosité en veille"), tr("Pour l'heure et la météo ou le cadre photo"), choice(
            dimLevels.map { "$it %" }, dimLevels.indexOf(cfg.dimBrightness).let { if (it < 0) 3 else it }) {
            cfg.dimBrightness = dimLevels[it]; app.notifyConfigChanged()
        })
        saver.addRow(dimLevelRow)
        updatePhotoRow()
        screenPage.addView(footnote(tr("L'adresse du serveur Immich et sa clé API se règlent dans la page web (section Écran et veille).")))


        homePage.addView(footnote(tr("Le reste se règle dans la page web : météo, agenda, personnes, favoris et caméras de l'accueil (section Accueil) ; listes, minuteries favorites, Ce matin, sports, musique et affiches (section Outils et médias).")))

        // ================= Sons et alertes
        val alertsPage = section()
        alertsPage.addView(groupLabel(tr("Alarmes de sécurité")))
        val safe = Card(this).also { alertsPage.addView(it) }
        safe.addRow(settingRow(R.drawable.ic_smoke, Ui.RED, tr("Alarme fumée et monoxyde"),
            tr("Écran rouge et sirène quand un détecteur des pièces se déclenche, même pendant les heures calmes"), toggle(cfg.smokeAlarm) { cfg.smokeAlarm = it; app.notifyConfigChanged() }))
        safe.addRow(settingRow(R.drawable.ic_drop, Ui.BLUE, tr("Alarme de fuite d'eau"),
            tr("Écran bleu et sonnerie plus douce quand un détecteur de fuite des pièces se déclenche"), toggle(cfg.leakAlarm) { cfg.leakAlarm = it; app.notifyConfigChanged() }))
        safe.addRow(settingRow(R.drawable.ic_bell, Ui.ORANGE, tr("Tester l'alarme"), tr("Montre l'écran et fait sonner la sirène ; touchez « Arrêter la sonnerie » pour finir"), chevron = true) {
            app.safety.test()
        })

        alertsPage.addView(groupLabel(tr("Serrures et portes de garage")))
        val locksCard = Card(this).also { alertsPage.addView(it) }
        locksCard.addRow(settingRow(R.drawable.ic_lock_open, Ui.ORANGE, tr("Confirmer avant de déverrouiller ou d'ouvrir"),
            tr("Un second toucher est demandé pour une serrure, une porte de garage ou un portail ; verrouiller et fermer restent immédiats"), toggle(cfg.confirmUnlock) { cfg.confirmUnlock = it; app.notifyConfigChanged() }))

        alertsPage.addView(groupLabel(tr("Alertes des caméras")))
        val camCard = Card(this).also { alertsPage.addView(it) }
        val alertChoices = withCurrent(listOf(10, 20, 30, 60), cfg.alertSeconds)
        camCard.addRow(settingRow(R.drawable.ic_monitor, Ui.RED, tr("Alerte personne détectée"),
            tr("Affiche le live de la caméra en plein écran quand elle détecte une personne"), toggle(cfg.personAlert) { cfg.personAlert = it; app.notifyConfigChanged(); updateDependentRows() }))
        val trigKeys = listOf("person", "motion")
        alertTrigRow = settingRow(R.drawable.ic_monitor, Ui.PURPLE, tr("Déclencher sur"), trailing = choice(
            listOf(tr("Personne seulement"), tr("Tout mouvement")), trigKeys.indexOf(cfg.alertTrigger).coerceAtLeast(0)) { cfg.alertTrigger = trigKeys[it]; app.notifyConfigChanged() })
        camCard.addRow(alertTrigRow)
        camCard.addRow(settingRow(R.drawable.ic_door, Ui.BLUE, tr("Alerte sonnette"),
            tr("Affiche le live de la sonnette quand quelqu'un sonne"), toggle(cfg.doorbellAlert) { cfg.doorbellAlert = it; app.notifyConfigChanged(); updateDependentRows() }))
        alertTimeRow = settingRow(R.drawable.ic_clock, Ui.ORANGE, tr("Durée de l'alerte"), tr("Touchez l'écran pendant l'alerte pour garder le live ouvert"), choice(
            alertChoices.map { "$it s" }, alertChoices.indexOf(cfg.alertSeconds)) { cfg.alertSeconds = alertChoices[it]; app.notifyConfigChanged() })
        camCard.addRow(alertTimeRow)
        alertsPage.addView(groupLabel(tr("Santé de la maison")))
        val health = Card(this).also { alertsPage.addView(it) }
        val lowChoices = listOf(0, 10, 15, 20, 25, 30)
        health.addRow(settingRow(R.drawable.ic_battery_low, Ui.GREEN, tr("Pastille « piles faibles »"), tr("Sur l'accueil, quand une pile de la maison passe sous ce niveau"), choice(
            lowChoices.map { if (it == 0) tr("Jamais") else "$it %" }, lowChoices.indexOf(cfg.batteryLow).let { if (it < 0) 2 else it }) { cfg.batteryLow = lowChoices[it]; app.notifyConfigChanged() }))
        health.addRow(settingRow(R.drawable.ic_offline, Ui.GRAY, tr("Pastille « appareils hors ligne »"), tr("Sur l'accueil, quand Home Assistant ne joint plus un appareil des pièces"),
            toggle(cfg.offlineChip) { cfg.offlineChip = it; app.notifyConfigChanged() }))

        val wearChoices = listOf(0, 5, 10, 15, 20)
        health.addRow(settingRow(R.drawable.ic_vacuum, Ui.BLUE, tr("Pastille « entretien des aspirateurs »"), tr("Sur l'accueil, quand un filtre ou une brosse arrive en fin de vie"), choice(
            wearChoices.map { if (it == 0) tr("Jamais") else "$it %" }, wearChoices.indexOf(cfg.maintenanceLow).let { if (it < 0) 2 else it }) { cfg.maintenanceLow = wearChoices[it]; app.notifyConfigChanged() }))

        alertsPage.addView(groupLabel(tr("Notifications")))
        val notCard = Card(this).also { alertsPage.addView(it) }
        val noticeChoices = listOf(10, 15, 20, 30, 45, 60, 120, 300)
        notCard.addRow(settingRow(R.drawable.ic_bell, Ui.RED, tr("Durée des notifications"),
            tr("Temps d'affichage maximal. Sans OK, la notification reste non lue dans la clochette."), choice(
            noticeChoices.map { if (it < 60) "$it s" else "${it / 60} min" }, noticeChoices.indexOf(cfg.noticeSeconds).let { if (it < 0) 3 else it }) {
            cfg.noticeSeconds = noticeChoices[it]; app.notifyConfigChanged()
        }))

        alertsPage.addView(groupLabel(tr("Sons et heures calmes")))
        val sound = Card(this).also { alertsPage.addView(it) }
        sound.addRow(settingRow(R.drawable.ic_bell, Ui.ORANGE, tr("Sons des notifications"), tr("Désactivé : aucune notification ne fait de son, en tout temps"),
            toggle(cfg.soundsEnabled) { cfg.soundsEnabled = it; app.notifyConfigChanged() }))
        val hours = (0 until 48).map { it * 30 }
        fun hm(m: Int) = "%02d:%02d".format(m / 60, m % 60)
        sound.addRow(settingRow(R.drawable.ic_moon, Ui.INDIGO, tr("Heures calmes"), tr("Pas de son, sauf pour les alertes rouges"),
            toggle(cfg.quietEnabled) { cfg.quietEnabled = it; app.notifyConfigChanged(); updateDependentRows() }))
        quietStartRow = settingRow(R.drawable.ic_clock, Ui.GRAY, tr("Début"), trailing = choice(hours.map { hm(it) }, hours.indexOf(cfg.quietStart).let { if (it < 0) 44 else it }) {
            cfg.quietStart = hours[it]; app.notifyConfigChanged()
        })
        quietEndRow = settingRow(R.drawable.ic_clock, Ui.GRAY, tr("Fin"), trailing = choice(hours.map { hm(it) }, hours.indexOf(cfg.quietEnd).let { if (it < 0) 14 else it }) {
            cfg.quietEnd = hours[it]; app.notifyConfigChanged()
        })
        quietBlackRow = settingRow(R.drawable.ic_moon, Ui.GRAY, tr("Veille noire pendant les heures calmes"), tr("Décoché : l'écran de veille garde l'heure ou les photos, seul le son est coupé"),
            toggle(cfg.quietBlack) { cfg.quietBlack = it; app.notifyConfigChanged() })
        sound.addRow(quietStartRow)
        sound.addRow(quietEndRow)
        sound.addRow(quietBlackRow)
        alertsPage.addView(footnote(tr("Les minuteries sonnent toujours : vous les avez lancées vous-même.")))

        updateDependentRows()


        // ================= Connexion
        val conn = section()
        conn.addView(groupLabel("Home Assistant"))
        val ha = Card(this).also { conn.addView(it) }
        statusRow = settingRow(R.drawable.ic_home, Ui.BLUE, tr("État"), "…")
        ha.addRow(statusRow)
        urlEdit = field(tr("ex. http://192.168.1.10:8123"), if (cfg.demo) "" else cfg.url, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        tokenEdit = field(if (cfg.token.isEmpty()) tr("Jeton d'accès longue durée") else tr("•••••••• jeton enregistré (laisser vide pour le garder)"), "", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        ha.addRow(labeledField(tr("Adresse"), urlEdit))
        ha.addRow(labeledField(tr("Jeton d'accès"), tokenEdit))
        conn.addView(footnote(tr("Créer un jeton : Home Assistant → votre profil (en bas à gauche) → onglet Sécurité → Jetons d'accès longue durée → Créer un jeton.")))
        conn.addView(LinearLayout(this).apply {
            setPadding(0, dp(14), 0, 0)
            addView(actionButton(tr("Enregistrer et se connecter"), R.drawable.ic_link) { saveConnection() })
        })
        conn.addView(groupLabel(tr("Démonstration")))
        val demoCard = Card(this).also { conn.addView(it) }
        demoCard.addRow(settingRow(R.drawable.ic_star, Ui.PINK, tr("Mode démo"), tr("Maison fictive, sans Home Assistant. Votre configuration revient quand vous quittez la démo."),
            toggle(cfg.demo) { app.setDemo(it); updateStatus() }))
        conn.addView(groupLabel("MQTT"))
        val mq = Card(this).also { conn.addView(it) }
        mqttRow = settingRow(R.drawable.ic_chat, Ui.GREEN, tr("Appareil dans Home Assistant"), "…")
        mq.addRow(mqttRow)
        conn.addView(footnote(tr("Le serveur MQTT se configure dans la page web (section Connexion).")))

        // ================= Kiosque et sécurité
        val kiosk = section()
        kiosk.addView(groupLabel(tr("Page web de configuration")))
        val web = Card(this).also { kiosk.addView(it) }
        webRow = settingRow(R.drawable.ic_monitor, Ui.BLUE, tr("Activer la page web"), "", toggle(cfg.webEnabled) {
            cfg.webEnabled = it; app.updateWebServer(); updateWebText()
        })
        web.addRow(webRow)

        kiosk.addView(groupLabel(tr("Sécurité")))
        val sec = Card(this).also { kiosk.addView(it) }
        pinEdit = field(if (cfg.pin.isEmpty()) tr("Nouveau code (4 à 12 chiffres)") else tr("•••• code enregistré (laisser vide pour le garder)"), "", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        sec.addRow(labeledField(tr("Code PIN (protège ces réglages et la page web)"), pinEdit))
        sec.addRow(settingRow(R.drawable.ic_trash, Ui.RED, tr("Retirer le code PIN"), onClick = {
            cfg.pin = ""; pinEdit.setText(""); pinEdit.hint = tr("Nouveau code (4 à 12 chiffres)")
            toast(tr("Code PIN retiré.")); updateWebText()
        }))
        pinAtOpen = cfg.pin

        kiosk.addView(groupLabel(tr("Mode kiosque")))
        val kc = Card(this).also { kiosk.addView(it) }
        kc.addRow(settingRow(R.drawable.ic_home, Ui.ORANGE, tr("Définir comme application d'accueil"),
            tr("Démarre avec la tablette ; le bouton Accueil y ramène toujours"), chevron = true) {
            try { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) } catch (_: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        })
        kc.addRow(settingRow(R.drawable.ic_gear, Ui.GRAY, tr("Ouvrir les paramètres Android"), chevron = true) { startActivity(Intent(Settings.ACTION_SETTINGS)) })

        // ================= À propos
        val aboutPage = section()
        aboutPage.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(26), 0, dp(6))
            addView(appLogo(96))
            addView(TextView(context).apply {
                text = getString(R.string.app_name); textSize = 28f; setTextColor(Ui.TEXT); gravity = Gravity.CENTER
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); setPadding(0, dp(12), 0, 0)
            })
            versionText = TextView(context).apply { textSize = 15f; setTextColor(Ui.ACCENT); gravity = Gravity.CENTER; setPadding(0, dp(2), 0, 0) }
            addView(versionText)
            addView(TextView(context).apply {
                text = tr("Tableau de bord Home Assistant façon HomeKit, pour tablettes Android murales.")
                textSize = 14.5f; setTextColor(Ui.MUTE); gravity = Gravity.CENTER; setPadding(dp(24), dp(8), dp(24), 0)
            })
        })

        aboutPage.addView(groupLabel(tr("Liens")))
        val links = Card(this).also { aboutPage.addView(it) }
        links.addRow(settingRow(R.drawable.ic_link, Ui.GRAY, "GitHub", About.REPO_URL.removePrefix("https://"), chevron = true) { openUrl(About.REPO_URL) })
        links.addRow(settingRow(R.drawable.ic_star, Ui.ORANGE, tr("Notes de version"), tr("Nouveautés de chaque version"), chevron = true) { openUrl(About.RELEASES_URL) })
        links.addRow(settingRow(R.drawable.ic_chat, Ui.BLUE, tr("Signaler un problème ou suggérer une idée"), tr("GitHub Issues"), chevron = true) { openUrl(About.ISSUES_URL) })

        aboutPage.addView(groupLabel(tr("Mises à jour")))
        val upd = Card(this).also { aboutPage.addView(it) }
        updButton = actionButton(tr("Rechercher"), primary = false) {
            if (app.updater.updateAvailable) app.updater.installLatest()
            else { updRow.setSubtitle(tr("Vérification…")); app.updater.check() }
        }
        updRow = settingRow(R.drawable.ic_download, Ui.GREEN, tr("Mises à jour"), "…", updButton)
        upd.addRow(updRow)

        aboutPage.addView(groupLabel(tr("Informations")))
        infoCard = Card(this).also { aboutPage.addView(it) }
        memAppRow = settingRow(R.drawable.ic_chip, Ui.PURPLE, tr("Mémoire utilisée par l'application"), trailing = valueText())
        memFreeRow = settingRow(R.drawable.ic_chip, Ui.TEAL, tr("Mémoire libre sur la tablette"), trailing = valueText())
        aboutPage.addView(groupLabel(tr("Mémoire")))
        val mem = Card(this).also { aboutPage.addView(it) }
        mem.addRow(memAppRow)
        mem.addRow(memFreeRow)
        aboutPage.addView(footnote(tr("Logiciel libre sous licence MIT. TileHouse n'est affilié ni à Apple ni à Home Assistant.")))

        // --- Assemblage : en-tête et onglets fixes, contenu défilant
        val all = listOf(rooms, display, homePage, screenPage, alertsPage, conn, kiosk, aboutPage)
        val tabs = Segmented(this, listOf(tr("Pièces"), tr("Apparence"), tr("Accueil"), tr("Écran"), tr("Alertes"), tr("Connexion"), tr("Accès"), tr("À propos"))) { i ->
            pages.removeAllViews(); pages.addView(all[i])
            if (all[i] === aboutPage) updateMemory()
            scroll?.scrollTo(0, 0)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(60))
            addView(pages)
        }
        val sc = ScrollView(this).apply { isFillViewport = true; addView(centeredColumn(820, content)) }
        scroll = sc
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Wallpapers.drawable("nuit")
            addView(header)
            addView(centeredColumn(820, tabs), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(4) })
            addView(sc, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
        tabs.select(if (cfg.isConfigured) 0 else all.indexOf(conn))
        setContentView(root)
    }

    /** Ouvre un lien dans le navigateur ; sans navigateur, affiche l'adresse. */
    private fun openUrl(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (_: Exception) { toast(url) }
    }

    private fun valueText() = TextView(this).apply { textSize = 15f; setTextColor(Ui.MUTE) }

    override fun onResume() {
        super.onResume()
        app.ha.addListener(this)
        app.configListeners.add(onConfigChanged)
        app.updater.listeners.add(onUpdate)
        updateUpdateRow()
        updateStatus()
        refreshRooms()
        updateMemory()
        updateWebText()
    }

    private fun updateWebText() {
        // Mode démo (captures d'écran) : adresse d'exemple plutôt que celle du réseau réel.
        val url = if (cfg.demo && app.web.url() != null) "http://192.168.1.42:8080" else app.web.url()
        webRow.setSubtitle(when {
            !cfg.webEnabled -> tr("Page désactivée.")
            url == null -> tr("Page active, mais la tablette n'a pas d'adresse sur le réseau (Wi-Fi coupé ?).")
            else -> tr("Depuis un ordinateur ou un téléphone du même Wi-Fi :") + "\n$url" +
                if (cfg.pin.isEmpty()) "\n" + tr("Conseil : définissez un code PIN pour protéger la page.") else "\n" + tr("La page demandera le code PIN.")
        })
        (webRow.findViewWithTag<TextView>("subtitle"))?.apply { setTextIsSelectable(true) }
        updateMqtt()
    }

    private fun updateUpdateRow() {
        val u = app.updater
        val latest = u.latest?.version
        updRow.setSubtitle(when {
            u.status.isNotEmpty() -> u.status
            u.updateAvailable -> tr("Nouvelle version disponible :") + " $latest"
            latest != null -> tr("TileHouse est à jour") + " (${u.installed})"
            else -> tr("Vérification automatique toutes les 6 heures (GitHub)")
        })
        (updButton.getChildAt(updButton.childCount - 1) as TextView).text =
            if (u.updateAvailable) tr("Installer") + " $latest" else tr("Rechercher")
        updButton.isEnabled = !u.busy
        updButton.alpha = if (u.busy) 0.5f else 1f
    }

    private fun updateMqtt() {
        val st = app.mqtt.status
        mqttRow.setSubtitle((if (cfg.demo) tr("Tablette de la cuisine") else cfg.deviceName) + " · " + st)
    }

    private lateinit var photoRow: View
    private lateinit var photoTimeRow: View

    private lateinit var dimLevelRow: View
    private lateinit var nightStartRow: View
    private lateinit var nightEndRow: View
    private lateinit var quietStartRow: View
    private lateinit var quietEndRow: View
    private lateinit var quietBlackRow: View
    private lateinit var alertTrigRow: View
    private lateinit var alertTimeRow: View

    /** Un réglage qui dépend d'un interrupteur n'est montré que si cet interrupteur est activé. */
    private fun updateDependentRows() {
        nightStartRow.rowVisible(cfg.nightSkin.isNotEmpty())
        nightEndRow.rowVisible(cfg.nightSkin.isNotEmpty())
        quietStartRow.rowVisible(cfg.quietEnabled)
        quietEndRow.rowVisible(cfg.quietEnabled)
        quietBlackRow.rowVisible(cfg.quietEnabled)
        alertTrigRow.rowVisible(cfg.personAlert)
        alertTimeRow.rowVisible(cfg.personAlert || cfg.doorbellAlert)
    }

    /** Lignes propres au cadre photo, et luminosité (inutile pour l'écran noir). */
    private fun updatePhotoRow() {
        val on = cfg.dimStyle == "photos"
        photoRow.rowVisible(on)
        photoTimeRow.rowVisible(on)
        dimLevelRow.rowVisible(cfg.dimStyle != "black")
    }

    /** Liste des albums Immich (via HA), puis choix. */
    private fun pickPhotoSource() {
        photoRow.setSubtitle(tr("Chargement…"))
        PhotoFrame.sources { list, err ->
            if (isFinishing) return@sources
            photoRow.setSubtitle(cfg.photoSourceName.ifEmpty { tr("Aucun") })
            if (err != null) { toast(err); return@sources }
            val names = (listOf(tr("Aucun")) + list.map { it.first }).toTypedArray()
            android.app.AlertDialog.Builder(this).setTitle(tr("Album photo")).setItems(names) { _, i ->
                if (i == 0) { cfg.photoSource = ""; cfg.photoSourceName = "" } else { cfg.photoSource = list[i - 1].second; cfg.photoSourceName = list[i - 1].first }
                photoRow.setSubtitle(cfg.photoSourceName.ifEmpty { tr("Aucun") })
            }.show()
        }
    }

    private lateinit var themeSpinner: android.widget.Spinner
    private lateinit var wallSpinner: android.widget.Spinner
    private lateinit var themeRow: View
    private lateinit var wallRow: View
    private lateinit var photoPickRow: View
    private lateinit var veilRow: View
    private val REQ_PHOTO = 42

    /** Montre les lignes du mode choisi (thème ou fond d'écran) et remet les listes sur les valeurs enregistrées. */
    private fun syncBackgroundRows() {
        val theme = cfg.themeMode
        themeRow.rowVisible(theme)
        wallRow.rowVisible(!theme)
        photoPickRow.rowVisible(!theme)
        veilRow.rowVisible(!theme && PhotoWallpaper.isPhoto(cfg.wallpaper))
        if (theme) themeSpinner.setSelection(if (cfg.theme == Themes.AUTO) 0 else (Themes.all.indexOfFirst { it.key == cfg.theme } + 1).coerceAtLeast(0))
        wallSpinner.setSelection(Wallpapers.keys.indexOf(cfg.wallpaper).coerceAtLeast(0))
        photoPickRow.setSubtitle(if (PhotoWallpaper.exists(this)) tr("Une photo est enregistrée sur la tablette") else tr("Aucune photo pour l'instant"))
    }

    /** Ouvre le sélecteur de fichiers d'Android pour choisir une image. */
    private fun pickPhoto() {
        try {
            startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), REQ_PHOTO)
        } catch (_: Exception) {
            toast(tr("Aucune application pour choisir une image sur cette tablette : envoyez la photo par la page web."))
            syncBackgroundRows()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PHOTO) return
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) { syncBackgroundRows(); return }
        photoPickRow.setSubtitle(tr("Enregistrement de la photo…"))
        Thread {
            // Lecture et réduction hors du fil principal (une photo de téléphone fait plusieurs Mo).
            val error = try {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
                PhotoWallpaper.save(this, bytes)
            } catch (e: Throwable) { tr("Impossible de lire cette image") }
            runOnUiThread {
                if (error != null) toast(error)
                else { cfg.wallpaperRev = System.currentTimeMillis(); cfg.chooseWallpaper(PhotoWallpaper.KEY); app.notifyConfigChanged() }
                if (!isFinishing) syncBackgroundRows()
            }
        }.start()
    }

    private var motionToggle: android.widget.Switch? = null
    private val REQ_CAMERA = 41

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_CAMERA) return
        val ok = grantResults.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED
        cfg.motionWake = ok
        if (!ok) { motionToggle?.isChecked = false; toast(tr("Autorisation caméra refusée.")) }
        app.notifyConfigChanged()
    }

    override fun onPause() {
        super.onPause()
        app.ha.removeListener(this)
        app.configListeners.remove(onConfigChanged)
        app.updater.listeners.remove(onUpdate)
        // Un code saisi remplace l'ancien en quittant les réglages ; champ vide = inchangé (bouton « Retirer » pour l'enlever).
        // Seulement en les quittant : une alerte de caméra ouverte pendant la saisie enregistrait un code à moitié tapé.
        val p = pinEdit.text.toString().trim()
        if (!isFinishing || p.isEmpty()) return
        if (p.length in 4..12) { cfg.pin = p; toast(tr("Nouveau code PIN enregistré.")) } else toast(tr("Code PIN inchangé : il faut de 4 à 12 chiffres."))
        pinEdit.setText("")
    }

    override fun onDestroy() {
        super.onDestroy()
        app.catalog = null // libère la mémoire de la liste complète
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }

    override fun onHaStatus(status: HaClient.Status) = updateStatus()

    private fun updateStatus() {
        val ha = app.ha
        val (txt, color) = if (ha.demo) tr("Mode démo : maison fictive, aucune connexion à Home Assistant.") to Ui.PINK else when (ha.status) {
            HaClient.Status.IDLE -> tr("Non configuré.") to Ui.GRAY
            HaClient.Status.CONNECTING -> tr("Connexion en cours…") to Ui.ORANGE
            // Connecté, mais une entité mal écrite a été refusée : on la nomme.
            HaClient.Status.CONNECTED -> (tr("Connecté à Home Assistant.") + (ha.lastError?.let { " $it." } ?: "")) to (if (ha.lastError == null) Ui.OK else Ui.ORANGE)
            HaClient.Status.AUTH_FAILED -> tr("Jeton refusé par Home Assistant.") to Ui.BAD
            HaClient.Status.DISCONNECTED -> tr("Impossible de joindre Home Assistant") + (ha.lastError?.let { " ($it)" } ?: "") + "." to Ui.BAD
        }
        statusRow.setSubtitle(txt)
        (statusRow as? LinearLayout)?.getChildAt(0)?.background = roundRect(color, dpf(9))
        statusDot.text = "● " + if (ha.demo) tr("Mode démo") else when (ha.status) {
            HaClient.Status.CONNECTED -> tr("Connecté")
            HaClient.Status.CONNECTING -> tr("Connexion…")
            HaClient.Status.IDLE -> tr("Non configuré")
            else -> tr("Hors ligne")
        }
        statusDot.setTextColor(color)
        if (::mqttRow.isInitialized) updateMqtt()
    }

    private fun saveConnection() {
        var u = Guard.scheme(urlEdit.text.toString()).trimEnd('/')
        // Champ vide = on garde le jeton déjà enregistré
        val t = tokenEdit.text.toString().trim().ifEmpty { cfg.token }
        if (u.isEmpty() || t.isEmpty()) { toast(tr("Indiquez l'adresse et le jeton.")); return }
        tokenEdit.setText("")
        tokenEdit.hint = tr("•••••••• jeton enregistré (laisser vide pour le garder)")
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "http://$u"
        urlEdit.setText(u)
        val broker = cfg.mqttHost
        cfg.url = u
        cfg.token = t
        if (cfg.demo) { app.markDemo(false); recreate() }
        app.catalog = null
        app.ha.setEntities(cfg.allEntityIds())
        app.ha.configure(u, t)
        // Sans adresse à lui, MQTT suit Home Assistant : resté sur l'ancienne machine, il laissait la tablette absente de Home Assistant.
        if (cfg.mqttHost != broker) app.mqtt.restart()
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(urlEdit.windowToken, 0)
    }

    private fun updateMemory() {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val pss = am.getProcessMemoryInfo(intArrayOf(android.os.Process.myPid())).firstOrNull()?.totalPss ?: 0
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        versionText.text = "Version ${About.version(app)}"
        infoCard.removeAllViews()
        for (i in About.info(app)) infoCard.addRow(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            addView(TextView(context).apply { text = i.label; textSize = 15.5f; setTextColor(Ui.TEXT) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(TextView(context).apply { text = i.value; textSize = 15f; setTextColor(Ui.MUTE); gravity = Gravity.END; setTextIsSelectable(true) },
                LinearLayout.LayoutParams(0, WRAP_CONTENT, 1.6f))
        })
        (memAppRow.getChildAt(memAppRow.childCount - 1) as TextView).text = "${pss / 1024} " + tr("Mo")
        (memFreeRow.getChildAt(memFreeRow.childCount - 1) as TextView).text = "${mi.availMem / 1048576} " + tr("Mo")
    }

    // ------------------------------------------------------------ pièces

    private fun refreshRooms() {
        roomsBox.removeAllViews()
        val rooms = cfg.rooms
        if (rooms.isEmpty()) roomsBox.addView(settingRow(R.drawable.ic_home, Ui.GRAY, tr("Aucune pièce pour l'instant."), tr("Ajoutez-en une ou importez les zones de Home Assistant.")))
        rooms.forEachIndexed { i, r ->
            // Chaque ligne = contenu + séparateur, pour que le glisser-déposer compte une vue par pièce.
            val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(62)
                setPadding(0, dp(6), dp(8), dp(6))
                isClickable = true
                background = RippleDrawable(ColorStateList.valueOf(0x22FFFFFF), null, ColorDrawable(Color.WHITE))
                setOnClickListener { editRoom(r) }
            }
            row.addView(dragGrip({ wrap }) { y -> dropRoom(i, y) })
            row.addView(iconBadge(HomeText.roomIcon(r.name), Ui.ROOM_COLORS[i % Ui.ROOM_COLORS.size], 36),
                LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(14) })
            row.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply { text = r.name; textSize = 16.5f; setTextColor(Ui.TEXT) })
                addView(TextView(context).apply {
                    text = if (r.entities.size == 1) tr("1 appareil") else "${r.entities.size} " + tr("appareils")
                    textSize = 13.5f; setTextColor(Ui.MUTE)
                })
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            row.addView(iconButton(R.drawable.ic_up) { if (i > 0) move(i, -1) }.apply { alpha = if (i > 0) 1f else 0.25f })
            row.addView(iconButton(R.drawable.ic_down) { if (i < rooms.size - 1) move(i, 1) }.apply { alpha = if (i < rooms.size - 1) 1f else 0.25f })
            row.addView(iconButton(R.drawable.ic_edit) {
                promptText(tr("Renommer la pièce"), r.name) { n -> if (n.isNotEmpty()) { r.name = n; cfg.saveRooms(); refreshRooms() } }
            })
            row.addView(iconButton(R.drawable.ic_trash, 0xCCFF6961.toInt()) {
                confirm(tr("Supprimer") + " « ${r.name} » ?", tr("La pièce sera retirée du tableau de bord (rien n'est modifié dans Home Assistant)."), tr("Supprimer")) {
                    cfg.rooms.remove(r)
                    cfg.saveRooms()
                    app.ha.setEntities(cfg.allEntityIds())
                    refreshRooms()
                }
            })
            row.addView(android.widget.ImageView(this).apply {
                setImageResource(R.drawable.ic_chevron); imageTintList = ColorStateList.valueOf(0x66FFFFFF)
            }, LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginStart = dp(2) })
            wrap.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            if (i < rooms.size - 1) wrap.addView(View(this).apply { setBackgroundColor(Ui.LINE) },
                LinearLayout.LayoutParams(MATCH_PARENT, 1).apply { marginStart = dp(98) })
            roomsBox.addView(wrap, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
    }

    /** Glisser-déposer : place la pièce i à la ligne située sous la position y. */
    private fun dropRoom(from: Int, y: Float) {
        var to = from
        for (k in 0 until roomsBox.childCount) {
            val c = roomsBox.getChildAt(k)
            if (y >= c.top && y < c.bottom) { to = k; break }
            if (k == roomsBox.childCount - 1 && y >= c.bottom) to = k
            if (k == 0 && y < c.top) to = 0
        }
        to = to.coerceIn(0, cfg.rooms.size - 1)
        if (to != from) {
            val r = cfg.rooms.removeAt(from)
            cfg.rooms.add(to, r)
            cfg.saveRooms()
        }
        refreshRooms()
    }

    private fun move(i: Int, d: Int) {
        Collections.swap(cfg.rooms, i, i + d)
        cfg.saveRooms()
        refreshRooms()
    }

    private fun editRoom(r: Room) {
        startActivity(Intent(this, RoomEditActivity::class.java).putExtra(RoomEditActivity.EXTRA_ROOM, r.id))
    }

    private fun addRoom() {
        promptText(tr("Nouvelle pièce"), "", tr("Ex. Salon")) { n ->
            if (n.isEmpty()) return@promptText
            val r = cfg.newRoom(n)
            cfg.rooms.add(r)
            cfg.saveRooms()
            refreshRooms()
            editRoom(r)
        }
    }

    private fun importAreas() {
        if (app.ha.status != HaClient.Status.CONNECTED) { toast(tr("Connectez-vous d'abord à Home Assistant.")); return }
        confirm(
            tr("Importer les zones"),
            tr("Une pièce sera créée pour chaque zone Home Assistant qui n'existe pas encore ici, avec ses lumières, prises, volets, thermostats, serrures, médias et capteurs principaux. Vous pourrez ensuite tout ajuster."),
            tr("Importer")
        ) {
            val wait = AlertDialog.Builder(this).setMessage(tr("Chargement depuis Home Assistant…")).setCancelable(false).show()
            CatalogLoader.load(app) { cat, err ->
                wait.dismiss()
                if (cat == null) { toast(tr("Échec") + I18n.colon + (err ?: tr("Erreur inconnue"))); return@load }
                val added = CatalogLoader.importAreas(cfg, cat)
                app.ha.setEntities(cfg.allEntityIds())
                refreshRooms()
                toast(if (added == 0) tr("Aucune nouvelle zone à importer.") else "$added " + tr("pièce(s) importée(s)."))
            }
        }
    }
}
