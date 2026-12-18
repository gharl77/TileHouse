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
 * Écran principal, en deux modes :
 *  - accueil (roomIndex = -1) : salutation, vue d'ensemble, météo, agenda, pièces par palier ;
 *  - pièce : appareils de la pièce, flèche ‹ pour revenir à l'accueil.
 */
class MainActivity : Activity(), HaClient.Listener {
    companion object {
        internal const val HOME = -1
        internal const val AUTO_HOME_MS = 3 * 60_000L
        /** L'écran qu'on reconstruit (skin de nuit, réglage) dormait : le nouveau se rendort aussitôt, au lieu d'éclairer la pièce. */
        private var asleep = false
    }

    internal val app get() = App.instance
    internal val cfg get() = app.config

    internal lateinit var root: FrameLayout
    internal lateinit var backBtn: ImageView
    internal lateinit var titleView: TextView
    internal lateinit var subtitleView: TextView
    internal lateinit var chipsView: FlowLayout
    internal var lastChips: List<Present.Chip> = emptyList()
    internal lateinit var clockView: TextView
    internal lateinit var dateView: TextView
    internal lateinit var batteryView: BatteryView
    internal val batteryReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: android.content.Intent) = onBattery(i)
    }

    internal fun onBattery(i: android.content.Intent) {
        val scale = i.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val lvl = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) * 100 / scale
        val st = i.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
        batteryView.set(lvl, st == android.os.BatteryManager.BATTERY_STATUS_CHARGING || st == android.os.BatteryManager.BATTERY_STATUS_FULL)
    }
    internal lateinit var statusView: TextView
    internal lateinit var scroll: ScrollView
    internal lateinit var content: LinearLayout
    internal lateinit var demoPill: TextView
    internal lateinit var emptyBox: LinearLayout
    internal lateinit var emptyText: TextView
    internal lateinit var dimView: DimScreen

    internal val tiles = Views<Pair<TileView, RoomEntity>>()
    internal val roomTiles = HashMap<Int, TileView>()
    internal var weatherCard: WeatherCard? = null
    internal var calendarCard: CalendarCard? = null
    internal var forecast: JSONArray? = null
    internal var events: List<CalendarCard.Event>? = null
    internal var homeDataAt = 0L
    internal var roomIndex = HOME
    internal var dialog: ControlDialog? = null

    internal val handler = Handler(Looper.getMainLooper())
    internal var lastTouch = 0L
    /** Fenêtres ouvertes par-dessus l'écran (tenues à jour par [SheetDialog]). */
    internal val openSheets = LinkedHashSet<android.app.Dialog>()
    internal var dimmed = false
    internal var swallow = false
    internal var swiping = false
    internal var downX = 0f
    internal var downY = 0f

    internal val timeFmt get() = SimpleDateFormat("HH:mm", I18n.locale)
    internal val dateFmt get() = SimpleDateFormat(if (I18n.english) "EEEE, MMMM d" else "EEEE d MMMM", I18n.locale)
    internal val tick = object : Runnable {
        override fun run() {
            updateClock()
            checkDim()
            // Retour automatique à l'accueil après quelques minutes sans toucher.
            if (roomIndex != HOME && !dimmed && dialog?.isShowing != true &&
                SystemClock.uptimeMillis() - lastTouch > AUTO_HOME_MS) goHome()
            if (roomIndex == HOME && System.currentTimeMillis() - homeDataAt > 15 * 60_000L) loadHomeData()
            // Thème automatique : à minuit le fond et la salutation suivent la nouvelle date. Photo Immich du jour : vérifiée ici aussi.
            if (cfg.theme == Themes.AUTO && cfg.activeTheme != shownTheme) {
                setBackdrop()
                if (roomIndex == HOME) updateHomeHeader()
                app.mqtt.publishSettings()
            }
            app.refreshImmichWallpaper()
            // Skin de nuit : on change de dessin à l'heure dite, mais pas sous le doigt ni pendant une fenêtre ouverte.
            if (Skin.signatureOf(cfg) != Skin.signature && !inUse() &&
                SystemClock.uptimeMillis() - lastTouch > 15_000) { recreate(); return }
            // Icône « Ce matin » : apparaît / disparaît à l'heure choisie ; pastille de pointe (« en cours ») à jour.
            updateMorningButton()
            if (roomIndex == HOME && peaks.isNotEmpty()) { headerSoon(); if (Skin.gauges && cfg.weatherEntity.isNotEmpty()) weatherCard?.update(app.ha.states[cfg.weatherEntity]) }
            // Une serrure muette passe de « vérification » à « sans réponse » sans qu'aucun état ne change : on relit les pastilles.
            if (app.ha.states.values.any { it.domain == "lock" && it.silent }) {
                if (roomIndex == HOME) headerSoon() else cfg.rooms.getOrNull(roomIndex)?.let { updateChips(it) }
            }
            expireNew()
            if (onoWatched == null) watchHouse()
            checkPeakReminder()
            checkReminders()
            followMoment()
            // Messages pour la famille : ceux qui sont échus (minuit) s'effacent ; l'heure affichée suit.
            if (!FamilyNotes.prune(this@MainActivity) && roomIndex == HOME && notesBox != null && Calendar.getInstance().get(Calendar.MINUTE) == 0) updateFamilyNotes()
            app.backupTick()
            handler.postDelayed(this, 10_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Skin.load(cfg)
        buildUi()
    }

    internal fun buildUi() {
        root = FrameLayout(this)
        val side = cfg.sideNav
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(if (side) 18 else 28), dp(26), dp(28), 0)
        }

        // En-tête : [‹] titre + sous-titre + pastilles, heure, menu
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP }
        // Bande dessinée : l'en-tête est un bandeau doré cerné d'encre ; ses textes et ses boutons prennent l'encre du bandeau.
        Skin.banner(this)?.let { header.background = it; header.gravity = Gravity.CENTER_VERTICAL; header.setPadding(dp(18), dp(8), dp(18 + 5), dp(8 + 5)) }
        backBtn = ImageView(this).apply {
            setImageResource(R.drawable.ic_back)
            imageTintList = android.content.res.ColorStateList.valueOf(if (Skin.headerButton(this@MainActivity, false) != null) Skin.headerTint(false) else Skin.bannerInk)
            background = Skin.headerButton(this@MainActivity, false) ?: oval(Skin.soft)
            setPadding(dp(8), dp(8), dp(10), dp(8))
            setOnClickListener { goHome() }
            visibility = View.GONE
        }
        header.addView(backBtn, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(16); topMargin = dp(2) })
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val boxed = Skin.titleBox(this, false) != null
        titleView = label(34f, if (boxed) Skin.titleInk else Skin.bannerInk, true).apply {
            Skin.titleFace?.let { typeface = it; isAllCaps = Skin.titleCaps; letterSpacing = 0.06f; textSize = 42f * Skin.textScale; includeFontPadding = false }
        }
        subtitleView = label(16f, Skin.headerFg(0xCC), Skin.hasBanner)
        chipsView = FlowLayout(this)
        ribbonView = null; issueRow = null
        if (boxed) {
            // Bande dessinée : le titre dans un cartouche doré penché, le ruban de l'édition à côté, la ligne du numéro dessous.
            titleView.apply { rotation = Skin.titleTilt; setPadding(dp(20), dp(7), dp(20 + 4), dp(3 + 4)); textSize = 40f * Skin.textScale; letterSpacing = 0.08f }
            titleView.setOnClickListener { if (roomIndex == HOME) kapow() }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; clipChildren = false; setPadding(dp(4), dp(4), 0, dp(6)) }
            row.addView(titleView, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            ribbonView = bangers(17f * Skin.textScale, Skin.ink, "").apply { rotation = -5f; setPadding(dp(11), dp(5), dp(11 + 3), dp(3 + 3)); visibility = View.GONE }
            row.addView(ribbonView, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(16) })
            titles.clipChildren = false; header.clipChildren = false
            titles.addView(row)
            issueRow = buildIssueRow().also { titles.addView(it, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(6); bottomMargin = dp(10) }) }
        } else titles.addView(titleView)
        titles.addView(subtitleView)
        // Tableau de bord : les voyants occupent toute la largeur, sous l'en-tête ; bande dessinée : sous le bandeau.
        if (!Skin.chipsBelow) titles.addView(chipsView, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) })
        header.addView(titles, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))

        val clockBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
        clockView = ClockText(this).apply { textSize = if (Skin.titleFace != null) 40f else 30f; setTextColor(Skin.bannerInk); typeface = Skin.light; letterSpacing = if (Skin.titleFace != null) 0.06f else 0f }
        dateView = label(14f, Skin.headerFg(0xB3), Skin.hasBanner).apply { gravity = Gravity.END }
        // Heure, avec la batterie de la tablette à sa gauche (selon les réglages)
        batteryView = BatteryView(this)
        val heureRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL or Gravity.END }
        // Minuteries : icône toujours visible, temps restant de la plus proche quand une tourne.
        timerButton = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), 0, dp(6), 0)
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_timer)
                tintHeaderIcon(this, false, "timers")
            }, LinearLayout.LayoutParams(dp(30), dp(30)))
            timerText = label(17f, Skin.bannerInk, true).apply { setPadding(dp(6), 0, 0, 0); visibility = View.GONE }
            Skin.headerButton(context, false, "timers")?.let { background = it }
            addView(timerText)
            isClickable = true
            setOnClickListener { openTimers() }
        }
        // Les outils restent en haut, à côté de l'heure, dans les deux dispositions.
        val timeRow = heureRow
        cautionView = label(13f, 0xFFFFD0D0.toInt(), true, tr("Alerte").uppercase(I18n.locale)).apply {
            letterSpacing = 0.1f; gravity = Gravity.CENTER; setPadding(dp(12), 0, dp(12), 0); visibility = View.GONE
            background = android.graphics.drawable.GradientDrawable().apply { setColor(0xFFB3261E.toInt()); cornerRadius = dpf(4); setStroke(dp(1.5f), 0xFFFF6B60.toInt()) }
            contentDescription = tr("Alerte"); isClickable = true
            setOnClickListener { cautionAcked = cautionReds; updateCaution(cautionReds) }
        }
        timeRow.addView(cautionView, LinearLayout.LayoutParams(WRAP_CONTENT, dp(34)).apply { marginEnd = dp(12) })
        scoresButton = ScoresButton(this).apply { setOnClickListener { showScores() } }
        timeRow.addView(scoresButton, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(8) })
        headerPlaying = NowPlayingChip(this)
        timeRow.addView(headerPlaying, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(8) })
        timeRow.addView(timerButton, LinearLayout.LayoutParams(WRAP_CONTENT, dp(42)).apply { marginEnd = dp(8) })
        todoButton = TodoButton(this).apply { setOnClickListener { openTodos() } }
        timeRow.addView(todoButton, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(8) })
        musicButton = MusicButton(this).apply { setOnClickListener { openMusic() } }
        timeRow.addView(musicButton, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(8) })
        morningButton = HomeExtras.MorningButton(this).apply { setOnClickListener { openMorning() } }
        timeRow.addView(morningButton, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(8) })
        bellView = BellView(this).apply { setOnClickListener { openCenter() } }
        timeRow.addView(bellView, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(12) })
        heureRow.addView(batteryView, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(14) })
        heureRow.addView(clockView)
        // Appui long sur l'heure ou la date : nettoyage de l'écran (tactile gelé 30 secondes).
        for (v in listOf(clockView, dateView)) v.setOnLongClickListener { startCleaning(); true }
        clockBox.addView(heureRow)
        clockBox.addView(dateView)
        header.addView(clockBox)

        val menu = ImageView(this).apply {
            setImageResource(R.drawable.ic_more)
            imageTintList = android.content.res.ColorStateList.valueOf(Skin.headerFg(0xB3))
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setOnClickListener { openSettings() }
        }
        header.addView(menu, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(12) })
        col.addView(header)
        if (Skin.chipsBelow) col.addView(chipsView, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(if (Skin.hasBanner) 14 else 8) })

        statusView = label(14f, Skin.ink).apply {
            setPadding(dp(14), dp(6), dp(14), dp(6))
            visibility = View.GONE
        }
        col.addView(statusView, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(10) })

        scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER }
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(28)) }
        scroll.addView(content)
        col.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = dp(14) })
        railBox = null
        if (side) {
            // Rail des pièces : toujours là, à gauche. L'accueil, dix pièces par page, puis une flèche vers la page suivante.
            val rail = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; weightSum = (RAIL_PAGE + 2).toFloat()
                setPadding(dp(8), dp(14), dp(8), dp(10)); setBackgroundColor(Skin.railBg)
            }
            railBox = rail
            val outer = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            outer.addView(rail, LinearLayout.LayoutParams(dp(96), MATCH_PARENT))
            outer.addView(col, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
            stage = outer
        } else stage = col
        root.addView(stage, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        emptyBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        emptyText = label(20f, Skin.ink).apply { gravity = Gravity.CENTER }
        emptyBox.addView(emptyText, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        emptyBox.addView(pill(tr("Ouvrir les réglages"), true) { openSettings() }.apply {
            (layoutParams as LinearLayout.LayoutParams).apply { topMargin = dp(20); marginEnd = 0 }
        })
        demoPill = pill(tr("Essayer la démo"), false) { app.setDemo(true) }.apply {
            (layoutParams as LinearLayout.LayoutParams).apply { topMargin = dp(12); marginEnd = 0 }
        }
        emptyBox.addView(demoPill)
        root.addView(emptyBox, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER))

        dimView = DimScreen(this)
        root.addView(dimView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        setContentView(root)
    }

    /** Le tableau de bord, et son fond : masqués pendant la veille, qui les recouvre (sinon ils seraient redessinés sous elle). */
    private lateinit var stage: View
    private var backdrop: android.graphics.drawable.Drawable? = null
    private fun setBackdrop() {
        backdrop = Themes.background(this, cfg); shownTheme = cfg.activeTheme
        root.background = if (dimmed) null else backdrop
    }

    internal var railBox: LinearLayout? = null
    /** Page du rail affichée, et la pièce pour laquelle elle a été choisie (pour suivre la navigation sans défaire un toucher sur la flèche). */
    internal var railPage = 0
    internal var railRoom = Int.MIN_VALUE

    /**
     * Rail des pièces (navigation latérale) : l'accueil, puis [RAIL_PAGE] pièces par page, celle qui est affichée mise
     * en évidence. S'il y en a plus, une flèche en bas passe à la page suivante (et revient à la première après la dernière).
     */
    internal fun updateRail() {
        val box = railBox ?: return
        box.removeAllViews()
        fun item(icon: Int, name: String, selected: Boolean, room: Boolean = false, go: () -> Unit): View = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setPadding(dp(2), 0, dp(2), 0)
            // Bande dessinée : chaque pièce est un onglet cerné d'encre, celle qui est affichée en or.
            val tab = Skin.railTab(this@MainActivity, selected)
            if (tab != null) background = tab else if (selected) background = roundRect(Skin.soft, dpf(14))
            // Bande dessinée : les pièces sont illustrées en couleur (sans teinte), un peu plus grandes.
            val art = Skin.cover && room
            addView(ImageView(context).apply {
                setImageResource(if (art) HomeText.roomArt(name, cfg.persons.mapNotNull { app.ha.states[it]?.let { e -> HomeText.personName(e) } }.toSet()) else icon)
                imageTintList = if (art) null else android.content.res.ColorStateList.valueOf(Skin.railIcon(selected))
            }, LinearLayout.LayoutParams(dp(if (art) 34 else 24), dp(if (art) 34 else 24)))
            if (name.isNotEmpty()) addView(label(11f, Skin.railInk(selected), selected || tab != null, name).apply {
                gravity = Gravity.CENTER; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END; setLineSpacing(0f, 0.9f); includeFontPadding = false
                setPadding(0, dp(2), 0, 0)
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            isClickable = true
            setOnClickListener { go() }
        }
        val lp = { LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply { bottomMargin = dp(Skin.railGap) } }
        box.addView(item(R.drawable.ic_home, tr("Accueil"), roomIndex == HOME) { goHome() }.apply { contentDescription = tr("Accueil") }, lp())
        if (!cfg.isConfigured) return
        val pages = Rail.pages(cfg.rooms.size)
        // On arrive dans une pièce d'une autre page (balayage, retour automatique) : le rail la suit.
        if (roomIndex != railRoom) { railRoom = roomIndex; if (roomIndex != HOME) railPage = Rail.pageOf(roomIndex) }
        railPage = railPage.coerceIn(0, pages - 1)
        for (i in Rail.range(railPage, cfg.rooms.size)) {
            val room = cfg.rooms[i]
            box.addView(item(HomeText.roomIcon(room.name), room.name, roomIndex == i, room = true) { if (roomIndex != i) openRoom(i) }.apply { contentDescription = room.name }, lp())
        }
        if (pages > 1) {
            val last = railPage == pages - 1
            // Des cases vides gardent la flèche tout en bas sur une page incomplète.
            repeat(RAIL_PAGE - Rail.range(railPage, cfg.rooms.size).count()) { box.addView(View(this), lp()) }
            box.addView(item(if (last) R.drawable.ic_up else R.drawable.ic_down, "", false) { railPage = (railPage + 1) % pages; updateRail() }.apply {
                contentDescription = if (last) tr("Premières pièces") else tr("Pièces suivantes")
            }, lp())
        }
    }

    /** Appelé quand la configuration change (page web, paliers HA). */
    internal val onConfigChanged: () -> Unit = {
        // Nouvelle skin : on reconstruit tout l'écran avec le nouveau dessin (le nouvel écran fera le reste). Une fenêtre est
        // ouverte : on attend, [tick] le fera dès que plus personne ne s'en sert.
        val newSkin = Skin.signatureOf(cfg) != Skin.signature
        if (newSkin && !inUse()) recreate()
        else if (!newSkin) {
            homeDataAt = 0L // météo/calendriers peuvent avoir changé : on recharge
            if (!dimmed) applyBrightness() else { shownDimStyle = ""; updateDimScreen() }
            updateMotion()
            setBackdrop()
            rebuild()
            updateStatus(app.ha.status)
        }
    }

    /** On se sert de l'écran : une fenêtre, un panneau ou une carte est ouvert. Le reconstruire ferait perdre ce qu'on lit ou ce qu'on tape. */
    private fun inUse() = dialog?.isShowing == true || safetyDialog != null || notice?.showing == true || cleanBox != null || openSheets.any { it.isShowing } ||
        musicPanel?.showing == true || todoPanel?.showing == true || timerPanel?.showing == true || morningPanel?.showing == true || center?.showing == true

    private fun hidePanels() { musicPanel?.hide(); todoPanel?.hide(); timerPanel?.hide(); morningPanel?.hide(); center?.hide() }

    /** Ferme ce qu'on a laissé ouvert. L'alarme de sécurité et la carte d'une minuterie finie restent : elles attendent une réponse. */
    private fun closeWindows() {
        hidePanels()
        dialog?.dismiss(); dialog = null
        for (d in openSheets.toList()) d.dismiss()
    }

    override fun onResume() {
        super.onResume()
        // On revient d'un autre écran (réglages, caméra) : quelqu'un est là, le nouvel écran n'a pas à se rendormir.
        if (Skin.signatureOf(cfg) != Skin.signature) { dimmed = false; recreate(); return }
        val sleepAgain = asleep; asleep = false
        hideSystemUi()
        setBackdrop()
        app.ha.setEntities(cfg.allEntityIds())
        app.ha.addListener(this)
        app.configListeners.add(onConfigChanged)
        app.mqtt.onScreenOff = { off -> if (off && !dimmed) dim() else if (!off && dimmed) undim() }
        app.mqtt.onHome = { goHome() }
        app.onNotice = { showNotice(it) }
        app.onNoticeCleared = { tag -> notice?.let { if (it.showing && tag.isNotEmpty() && it.shownTag == tag) it.close() } }
        if (onNoticesChanged !in app.notices.listeners) app.notices.listeners.add(onNoticesChanged)
        if (onTimers !in KitchenTimers.listeners) KitchenTimers.listeners.add(onTimers)
        app.onTimerDone = { showTimerDone(it) }
        app.safety.onChange = { syncSafety() }
        app.onHomePreview = { m -> previewHome(m) }
        app.onLaunchPreview = { id -> if (isFinishing) false else { onMotion(); maybeLaunch(id, preview = true); true } }
        if (onNotes !in FamilyNotes.listeners) FamilyNotes.listeners.add(onNotes)
        handler.post { syncSafety() }
        // Minuterie finie pendant que cet écran était caché ou reconstruit : la carte (et son bouton d'arrêt) revient, même si une notification est affichée.
        app.ringingTimer?.let { t -> handler.post { if (notice?.showing != true || !timerCard) showTimerDone(t) } }
        onTimers()
        onNoticesChanged()
        app.pendingNotice?.let { id -> app.pendingNotice = null; app.notices.find(id)?.let { n -> handler.post { showNotice(n) } } }
        app.ha.ensureConnected()
        lastTouch = SystemClock.uptimeMillis()
        if (!sleepAgain) undim()
        rebuild()
        updateStatus(app.ha.status)
        if (sleepAgain) dim()
        // Home Assistant voit toujours le vrai état : l'interrupteur « Écran en veille » restait allumé après une reconstruction.
        if (app.mqtt.screenOff != dimmed) app.mqtt.setScreenOff(dimmed)
        handler.removeCallbacks(tick)
        handler.post(tick)
        updateMotion()
        registerReceiver(batteryReceiver, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))?.let { onBattery(it) }
    }

    // ------------------------------------------------------------ réveil par mouvement

    internal var motion: MotionWake? = null

    /** Démarre ou arrête la caméra avant selon le réglage (et l'autorisation). */
    internal fun updateMotion() {
        val want = cfg.motionWake && MotionWake.hasFrontCamera(this) && MotionWake.hasPermission(this) && !app.ha.demo
        if (want && motion == null) motion = MotionWake(this) { onMotion() }.also { it.start() }
        else if (!want) { motion?.stop(); motion = null }
    }

    internal fun onMotion() {
        lastTouch = SystemClock.uptimeMillis()
        if (dimmed) undim()
    }

    override fun onPause() {
        super.onPause()
        // Écran reconstruit : ses fenêtres se ferment maintenant, tant qu'elles existent encore.
        if (isChangingConfigurations) { asleep = dimmed; closeWindows() }
        blinkCaution(false)
        motion?.stop(); motion = null
        try { unregisterReceiver(batteryReceiver) } catch (_: Exception) {}
        app.ha.removeListener(this)
        app.configListeners.remove(onConfigChanged)
        app.mqtt.onScreenOff = null
        app.mqtt.onHome = null
        app.onNotice = null
        app.onTimerDone = null
        app.safety.onChange = null
        app.onLaunchPreview = null
        app.onHomePreview = null
        FamilyNotes.listeners.remove(onNotes)
        stopCleaning()
        handler.removeCallbacks(nightSummary)
        safetyDialog?.dismiss(); safetyDialog = null
        app.onNoticeCleared = null
        app.notices.listeners.remove(onNoticesChanged)
        // Sans ceci, chaque écran reconstruit (changement de skin) restait en mémoire et recevait encore les minuteries.
        KitchenTimers.listeners.remove(onTimers)
        handler.removeCallbacks(headerUpdate); headerPending = false
        handler.removeCallbacks(tick)
        handler.removeCallbacks(snapshotTick)
        dialog?.dismiss()
        dialog = null
    }

    /**
     * Un écran reconstruit ne laisse rien derrière lui : ses boucles (photos de la veille, minuteries) le gardaient en mémoire
     * pour toujours, et le compte à rebours d'une fenêtre déjà retirée par Android fermait l'application.
     */
    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        hidePanels()
        if (::dimView.isInitialized) { dimView.visibility = View.GONE; dimView.onShown(false) }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUi()
    }

    @Deprecated("Kiosque : le bouton retour ramène à l'accueil")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (timerPanel?.showing == true) { timerPanel?.hide(); return }
        if (todoPanel?.showing == true) { todoPanel?.hide(); return }
        if (musicPanel?.showing == true) { musicPanel?.hide(); return }
        if (morningPanel?.showing == true) { morningPanel?.hide(); return }
        if (center?.showing == true) { center?.hide(); return }
        if (roomIndex != HOME) goHome()
    }

    @Suppress("DEPRECATION")
    internal fun hideSystemUi() {
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)
    }

    // ------------------------------------------------------------ navigation

    internal fun rebuild() {
        houseCache = null; homeCache = null
        updateTodoButton()
        updateMusicButton()
        updateHeaderPlaying()
        updateScoresButton()
        timerButton.visibility = if (cfg.shows("timers")) View.VISIBLE else View.GONE
        refreshMorningDot()
        onNoticesChanged()
        clockView.visibility = if (cfg.showClock) View.VISIBLE else View.GONE
        dateView.visibility = clockView.visibility
        batteryView.visibility = if (cfg.showBattery) View.VISIBLE else View.GONE
        if (!cfg.isConfigured || cfg.rooms.isEmpty()) {
            emptyBox.visibility = View.VISIBLE
            demoPill.visibility = if (cfg.isConfigured) View.GONE else View.VISIBLE
            val msg = if (!cfg.isConfigured) tr("Bienvenue !\nConnectez Home Assistant dans les réglages.")
            else tr("Aucune pièce pour l'instant.\nAjoutez des pièces et des appareils dans les réglages.")
            val web = app.web.url()
            emptyText.text = if (web != null) "$msg\n\n" + tr("Ou, plus simple, depuis un ordinateur ou un téléphone :") + "\n$web" else msg
            titleView.text = tr("Maison")
            subtitleView.visibility = View.GONE
            backBtn.visibility = View.GONE
            updateChips(null)
            clearContent()
            updateRail()
            return
        }
        emptyBox.visibility = View.GONE
        if (roomIndex != HOME && roomIndex !in cfg.rooms.indices) roomIndex = HOME
        if (roomIndex == HOME) showHome() else showRoom()
    }

    internal fun clearContent() {
        content.removeAllViews()
        tiles.clear()
        roomTiles.clear()
        cameraTiles.clear()
        weatherCard = null
        calendarCard = null
        nowPlayingBox = null
        homePreviewBox = null
        coverBox = null; roomLineView = null; nextView = null
        coverAlert = null
        onoWatched = null
        notesBox = null
        attentionBox = null; infoLine = null; priorityRefresh.clear(); priorityLayout.clear(); priorityKey = ""; handler.removeCallbacks(priorityLater)
        birthdayBox = null
        trackerViews.clear()
        handler.removeCallbacks(snapshotTick)
    }

    internal fun openRoom(i: Int) {
        roomIndex = i
        app.mqtt.setCurrentScreen(cfg.rooms[i].name)
        showRoom()
        scroll.scrollTo(0, 0)
    }

    internal fun goHome() {
        if (roomIndex == HOME) return
        roomIndex = HOME
        app.mqtt.setCurrentScreen(null)
        showHome()
        scroll.scrollTo(0, 0)
    }

    // ------------------------------------------------------------ accueil

    /** Pièce virtuelle regroupant toutes les entités, pour la vue d'ensemble. */
    /** Thème affiché lors du dernier dessin du fond (pour repérer le changement de date en mode automatique). */
    internal var shownTheme = ""
    private var headerPending = false
    internal val headerUpdate = Runnable { headerPending = false; if (roomIndex == HOME) updateHomeHeader() }

    /**
     * Plusieurs capteurs changent souvent en rafale : un seul recalcul de l'en-tête pour le lot, sans jamais repousser celui qui
     * attend (des messages rapprochés l'empêchaient de partir). En veille, on ne le voit pas : toutes les 30 secondes suffisent.
     */
    internal fun headerSoon() {
        if (headerPending) return
        headerPending = true
        handler.postDelayed(headerUpdate, if (dimmed) 30_000L else 120L)
    }
    internal var houseCache: Room? = null
    private var homeCache: Room? = null

    /** Toutes les entités de la maison, une seule fois chacune (recalculé quand la configuration change). */
    internal fun wholeHouse(): Room = houseCache ?: Room("__home", tr("Maison")).also { r ->
        val seen = HashSet<String>()
        for (room in cfg.rooms) for (e in room.entities) if (seen.add(e.id)) r.entities.add(e)
        houseCache = r
    }

    /**
     * La maison pour les pastilles de l'accueil : sans les appareils décochés dans les réglages (« Vue d'ensemble »),
     * ni ceux décochés d'office (porte du réfrigérateur…) tant qu'on ne les a pas recochés. La même tant que sa liste ne change
     * pas : les pastilles se croyaient sinon toujours dans une autre pièce et se reconstruisaient à chaque message, sous le doigt.
     */
    internal fun homeRoom(): Room {
        val list = Choices.counted(wholeHouse().entities, app.ha.states, cfg.summaryHidden.toSet(), cfg.summaryShown.toSet())
        homeCache?.let { if (it.entities == list) return it }
        return Room("__home", tr("Maison")).also { it.entities.addAll(list); homeCache = it }
    }

    /** Consommation d'aujourd'hui du premier capteur d'énergie, quand c'est un compteur cumulatif (pastille de l'accueil). */
    internal var energyToday: Energy.Recent? = null

    /** Pastilles « Recyclage / Ordures aujourd'hui ou demain », d'après les calendriers et mots clés choisis. */
    internal var collectChips: List<Present.Chip> = emptyList()

    internal var peaks: List<HomeExtras.Peak> = emptyList()
    /** Piles faibles de la maison (pastille de l'accueil), redemandées avec les autres données de l'accueil. */
    internal var lowBatteries: List<Health.Battery> = emptyList()
    /** Pièces d'usure des aspirateurs à remplacer (pastille « Entretien »). */
    internal var wear: List<Health.Wear> = emptyList()
    /** Cartes des appareils suivis de la pièce affichée, et le dernier état « au travail » de chacun (notification de fin). */
    internal val trackerViews = ArrayList<TrackerView>()
    internal val trackerActive = HashMap<String, Boolean>()
    /** Rangée des messages pour la famille, en haut de l'accueil (null hors de l'accueil ou si la section est masquée). */
    internal var notesBox: LinearLayout? = null
    /** Accueil par priorité : zone « À voir maintenant », pastilles discrètes, carte du soir et moment affiché. */
    internal var attentionBox: LinearLayout? = null
    internal var infoLine: FlowLayout? = null
    /** Cartes de l'accueil par priorité qui se rafraîchissent à chaque changement d'état (nuit, énergie, musique). */
    internal val priorityRefresh = ArrayList<() -> Unit>()
    /** Puis, une fois leur contenu à jour : celles qu'on montre ou qu'on masque, et la place qu'elles laissent. */
    internal val priorityLayout = ArrayList<() -> Unit>()
    /** Une carte devait paraître ou disparaître pendant qu'on touchait l'écran : on le fait un peu plus tard. */
    internal val priorityLater = Runnable { if (roomIndex == HOME && priorityHome) refreshPriorityCards() }
    /** Premier moment où chaque type d'alerte a été vu : délai des types sans appareil daté. */
    internal val prioritySeen = HashMap<String, Long>()
    internal var shownMoment = ""
    /** Moment montré en aperçu (page web), jusqu'à [previewUntil] ; vide hors aperçu. */
    internal var previewMoment = ""
    internal var previewUntil = 0L
    internal var priorityKey = ""
    internal var priorityTickAt = 0L
    /** Anniversaires d'aujourd'hui (titres des événements) et leur bannière en haut de l'accueil. */
    internal var birthdays: List<String> = emptyList()
    internal var birthdayBox: LinearLayout? = null
    /** Nettoyage de l'écran en cours : le panneau central, le voile, les secondes restantes. */
    internal var cleanBox: LinearLayout? = null
    internal var cleanVeil: View? = null
    internal var cleanLeft = 0
    internal var cleanDownX = 0f
    internal var cleanDownY = 0f
    internal val cleanHold = Runnable { stopCleaning() }
    /** Nom du raccourci qui vient d'être touché : titre de la fenêtre de vérification. */
    internal var summaryTitle = ""
    /** Dernière activation connue de chaque raccourci, et moment du dernier toucher sur la tablette (voir [checkShortcutsRun]). */
    private val shortcutMarks = HashMap<String, String>()
    internal val shortcutTapped = HashMap<String, Long>()
    /** Un raccourci suivi de la vérification vient d'être lancé ailleurs (téléphone, voix, automatisation) : la fenêtre s'ouvre aussi. */
    private fun checkShortcutsRun(ids: Set<String>) {
        for (id in cfg.shortcuts) if (id in ids) {
            val e = app.ha.states[id] ?: continue
            val mark = HomeCare.activation(id, e)
            // Une marque inconnue (Home Assistant redémarre) ne remplace pas la dernière connue : son retour ne passe pas pour un lancement.
            if (mark.isEmpty() || !HomeCare.activated(shortcutMarks.put(id, mark), mark)) continue
            // Touché sur la tablette à l'instant : la fenêtre est déjà prévue.
            if (android.os.SystemClock.uptimeMillis() - (shortcutTapped[id] ?: -60_000L) < 20_000L) continue
            if (cfg.checksAfter(id, e.name)) { summaryTitle = e.name; handler.removeCallbacks(nightSummary); handler.postDelayed(nightSummary, 10_000) }
        }
    }
    internal val nightSummary = Runnable { showNightSummary(summaryTitle) }
    internal val onNotes: () -> Unit = { updateFamilyNotes() }
    /** Écran rouge de l'alarme fumée / monoxyde, tant qu'elle sonne. */
    internal var safetyDialog: android.app.Dialog? = null
    /** Dernier état connu des capteurs de présence qui réveillent l'écran. */
    internal val wakeState = HashMap<String, Boolean>()

    /** Vrai quand les lumières de la pièce de la tablette (réglage) sont toutes éteintes : l'écran baisse sa luminosité. */
    internal fun roomDark(): Boolean {
        val known = cfg.ambientLights.mapNotNull { app.ha.states[it] }.filter { it.state != "unavailable" && it.state != "unknown" }
        return known.isNotEmpty() && known.none { it.state == "on" }
    }
    internal lateinit var todoButton: TodoButton
    internal var todoPanel: TodoPanel? = null
    internal lateinit var musicButton: MusicButton
    internal var musicPanel: MusicPanel? = null
    /** Carte(s) « En lecture » de la pièce affichée, et ce qu'elles montrent (pour ne redessiner que si ça change). */
    internal var nowPlayingBox: LinearLayout? = null
    internal var nowPlayingKey = ""
    /** Aperçus des outils sur l'accueil (navigation latérale), et les articles des listes gardés pour eux. */
    internal var homePreviewBox: LinearLayout? = null
    internal var homePreviewKey = ""
    internal val todoPreview = HashMap<String, List<Todos.Item>>()
    /** Navigation latérale : les lecteurs sont dans une colonne à droite de la caméra (un par rangée). */
    internal var playersBesideCamera = false
    internal val lastPlaying = HashMap<String, Long>()
    /** Moment où chaque lecteur s'est mis à jouer (vignette du bandeau : le dernier lancé). */
    internal val playStart = HashMap<String, Long>()
    internal lateinit var headerPlaying: NowPlayingChip
    internal lateinit var scoresButton: ScoresButton
    internal lateinit var morningButton: HomeExtras.MorningButton
    /** Voyant d'alerte principal (tableau de bord) : clignote tant qu'une alerte rouge n'a pas été vue ; un toucher l'acquitte. */
    internal lateinit var cautionView: TextView
    internal var cautionReds: Set<String> = emptySet()
    /** Couverture de l'accueil (bande dessinée) et son bandeau « Attention ! », avec ce qu'ils montrent. */
    internal var coverBox: LinearLayout? = null
    /** En-tête de la bande dessinée : ruban de l'édition, ligne du numéro, onomatopées du titre. */
    internal var ribbonView: TextView? = null
    internal var issueRow: LinearLayout? = null
    internal var kapowCount = 0
    /** Onomatopées géantes : derniers états vus, coups de sonnette déjà montrés, dernière fois de chaque mot. */
    internal val onoLast = HashMap<String, String>()
    internal var onoRingSeen = -1L
    internal var onoWatched: Set<String>? = null
    internal val onoShown = HashMap<String, Long>()
    /** Bande dessinée : appareils touchés ici (leur changement n'est pas une nouvelle) et tuiles « Nouveau ! », avec l'heure. */
    internal val touchedAt = HashMap<String, Long>()
    internal val newAt = HashMap<String, Long>()
    /** Arrivées et buts, et ceux qui attendent que l'écran se réveille pour être annoncés. */
    internal val arrivals = Comic.Arrivals()
    internal val goals = Comic.Goals()
    internal val story = ArrayList<StoryBeat>()
    /** « Dans le prochain épisode : … », au bas de l'accueil, et les collectes de demain. */
    internal var nextView: TextView? = null
    internal var collectTomorrow: List<String> = emptyList()
    /** Alertes rouges de la couverture et ce qu'ouvre un toucher, gardées pour y ajouter portes oubliées et colis. */
    internal var coverReds: List<Present.Chip> = emptyList()
    internal var coverOpen: (Present.Chip) -> Unit = {}
    internal var coverKey = ""
    internal var coverAlert: LinearLayout? = null
    internal var coverAlertKey = ""
    /** Bande dessinée : cartouche « Pendant ce temps… » du haut de la pièce affichée. */
    internal var roomLineView: TextView? = null
    internal var cautionAcked: Set<String> = emptySet()
    internal fun updateCaution(reds: Set<String>) {
        cautionReds = reds
        val (on, still) = Present.caution(reds, cautionAcked)
        cautionAcked = still
        if (on == (cautionView.visibility == View.VISIBLE)) return
        cautionView.visibility = if (on) View.VISIBLE else View.GONE
        blinkCaution(on)
    }
    /** Deux dessins par battement : une animation sans fin redessinait l'en-tête soixante fois par seconde, pendant des heures. */
    private val cautionBlink = object : Runnable {
        override fun run() {
            cautionView.alpha = if (cautionView.alpha < 1f) 1f else 0.3f
            handler.postDelayed(this, 650)
        }
    }
    private fun blinkCaution(on: Boolean) {
        handler.removeCallbacks(cautionBlink)
        cautionView.alpha = 1f
        if (on && !dimmed && cautionView.visibility == View.VISIBLE) handler.postDelayed(cautionBlink, 650)
    }
    internal val morningReady get() = ::morningButton.isInitialized

    internal val reminded = HashSet<Long>()

    internal var morningPanel: MorningPanel? = null

    // ------------------------------------------------------------ pièce

    // ------------------------------------------------------------ caméras

    internal val cameraTiles = Views<CameraTileView>()

    /** Rafraîchit les snapshots de la pièce affichée toutes les 60 s (pas en veille). */
    internal val snapshotTick = object : Runnable {
        override fun run() {
            // Chaque groupe de caméras de la page lance cette boucle : une seule doit tourner.
            handler.removeCallbacks(this)
            if (!dimmed) refreshSnapshots()
            handler.postDelayed(this, 60_000)
        }
    }

    internal val reshowRoom = Runnable { if (roomIndex != HOME && roomIndex in cfg.rooms.indices) showRoom() }

    // ------------------------------------------------------------ pastilles

    /** Rafraîchit la fenêtre de détail d'une pastille ouverte (null si aucune). */
    internal var chipDetailRefresh: (() -> Unit)? = null
    private var detailPending = false
    private val detailUpdate = Runnable { detailPending = false; chipDetailRefresh?.invoke() }
    /** La fenêtre suit les messages de Home Assistant par lots, sans repousser le rafraîchissement qui attend. */
    private fun detailSoon() {
        if (detailPending || chipDetailRefresh == null) return
        detailPending = true
        handler.postDelayed(detailUpdate, 200)
    }

    internal var chipsRoom: Room? = null

    // ------------------------------------------------------------ tuiles d'appareils

    // ------------------------------------------------------------ mises à jour HA

    override fun onHaEntities(ids: Set<String>) {
        detailSoon()
        // Une caméra qui perd le lien, une pile qui baisse, un nouvel événement : la vignette le dit tout de suite.
        for ((id, v) in cameraTiles.all()) if (id in ids || CameraResolver.cached(id)?.health?.any { it in ids } == true) v.invalidate()
        checkTrackers(ids)
        checkShortcutsRun(ids)
        checkOnomatopoeia(ids)
        checkStory(ids)
        // Capteur de présence : quelqu'un approche, l'écran sort de veille (le premier état reçu ne compte pas).
        for (id in cfg.wakeSensors) if (id in ids && MotionWake.arrived(id, app.ha.states[id]?.state, wakeState)) onMotion()
        // Lumières de la pièce : la luminosité de l'écran suit.
        if (cfg.ambientLights.any { it in ids }) { if (dimmed) applyDimBrightness() else applyBrightness() }
        // On note quand un lecteur joue, même si sa pièce n'est pas à l'écran : la carte « En lecture » sait ainsi
        // qu'une pause est récente quand on ouvre la pièce ensuite.
        for (id in ids) if (id.startsWith("media_player.") && app.ha.states[id]?.state == "playing") lastPlaying[id] = SystemClock.uptimeMillis()
        // Vignette du bandeau : visible sur l'accueil comme dans les pièces, donc mise à jour avant tout le reste.
        val media = ids.any { it.startsWith("media_player.") }
        if (media) {
            for (id in ids) if (id.startsWith("media_player.")) {
                if (app.ha.states[id]?.state == "playing") { if (id !in playStart) playStart[id] = SystemClock.uptimeMillis() } else playStart.remove(id)
            }
            updateHeaderPlaying()
            // Le relevé note ce qui joue dans les pièces, que son affiche soit à l'écran ou non.
            for ((e, _) in playersInRooms()) if (e.id in ids) PlayLog.note(e)
        }
        if (cfg.sportSensors.any { it in ids }) { updateScoresButton(); updateHomePreviews() }
        if (cfg.todoLists.any { it in ids }) { updateTodoButton(); todoPanel?.onEntities(ids); if (homePreviewBox != null) loadTodoPreviews() }
        if (cfg.musicPlayers.any { it in ids }) { updateMusicButton(); musicPanel?.onEntities(ids) }
        // Une source de « Ce matin » a changé (ex. résumé publié à 5 h) : l'icône réapparaît avec son point.
        val ms = cfg.morningSources
        if ((0 until ms.length()).any { ms.optJSONObject(it)?.optString("entity") in ids }) updateMorningButton()
        if (roomIndex == HOME) {
            // Le cadran de puissance du tableau de bord suit aussi le capteur d'électricité.
            if (ids.contains(cfg.weatherEntity) || (Skin.gauges && cfg.weatherEntity.isNotEmpty() && cfg.energySensors.any { it in ids })) weatherCard?.update(app.ha.states[cfg.weatherEntity])
            headerSoon()
            // Favoris et caméras de l'accueil (navigation latérale).
            for (id in ids) for ((t, re) in tiles[id]) bindTile(t, re, HOME_SHELF)
            return
        }
        val room = cfg.rooms.getOrNull(roomIndex) ?: return
        var touched = false
        // Un capteur d'en-tête dont l'état vient d'arriver ne doit pas rester en tuile.
        if (ids.any { it in tiles && Present.isHeaderSensor(it, app.ha.states[it]) }) {
            handler.removeCallbacks(reshowRoom)
            handler.post(reshowRoom)
        }
        for (id in ids) for ((t, re) in tiles[id]) { bindTile(t, re, room); touched = true }
        for (id in ids) for (v in cameraTiles[id]) room.find(id)?.let { v.name = Present.displayName(it, app.ha.states[id], room.name) }
        if (touched || ids.any { room.find(it) != null }) updateChips(room)
        if (media) updateNowPlaying()
    }

    override fun onHaStatus(status: HaClient.Status) {
        updateStatus(status)
        // La fenêtre ouverte (détail, vérification) et l'accueil par priorité ne doivent rien affirmer sans Home Assistant.
        chipDetailRefresh?.invoke()
        if (roomIndex == HOME && priorityHome) updateHomeHeader()
        if (status == HaClient.Status.CONNECTED && roomIndex == HOME) loadHomeData()
        val room = cfg.rooms.getOrNull(roomIndex) ?: return
        for ((_, tile) in tiles.all()) bindTile(tile.first, tile.second, room)
    }

    internal fun updateStatus(s: HaClient.Status) {
        if (!cfg.isConfigured) { statusView.visibility = View.GONE; return }
        // Hors ligne : les tuiles montrent le dernier état connu, en grisé pour ne pas faire croire qu'il est à jour.
        content.alpha = if (s == HaClient.Status.CONNECTED || s == HaClient.Status.IDLE || app.ha.demo) 1f else 0.55f
        val (text, color) = when (s) {
            HaClient.Status.CONNECTED, HaClient.Status.IDLE -> { statusView.visibility = View.GONE; return }
            HaClient.Status.CONNECTING -> tr("Connexion à Home Assistant…") to 0x99FF9F0A.toInt()
            HaClient.Status.DISCONNECTED -> tr("Hors ligne · nouvelle tentative…") to 0xB3FF3B30.toInt()
            HaClient.Status.AUTH_FAILED -> tr("Jeton refusé · vérifiez les réglages") to 0xB3FF3B30.toInt()
        }
        statusView.text = text
        statusView.background = roundRect(color, dpf(20))
        statusView.visibility = View.VISIBLE
    }

    // ------------------------------------------------------------ gestes, veille

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        lastTouch = SystemClock.uptimeMillis()
        // Nettoyage de l'écran : aucun toucher n'atteint le tableau de bord.
        if (cleanBox != null) { cleanTouch(ev); return true }
        val action = ev.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            if (dimmed) { undim(); swallow = true; return true }
            swallow = false
            swiping = false
            TileView.anySliding = false
            downX = ev.rawX
            downY = ev.rawY
        }
        if (swallow) return true
        // Dans une pièce, balayer à gauche/droite passe à la pièce suivante/précédente.
        if (action == MotionEvent.ACTION_MOVE && !swiping && !TileView.anySliding && roomIndex != HOME && cfg.rooms.size > 1) {
            val dx = ev.rawX - downX
            val dy = ev.rawY - downY
            if (abs(dx) > dp(48) && abs(dx) > abs(dy) * 1.8f) {
                swiping = true
                val cancel = MotionEvent.obtain(ev)
                cancel.action = MotionEvent.ACTION_CANCEL
                super.dispatchTouchEvent(cancel)
                cancel.recycle()
            }
        }
        if (swiping) {
            if (action == MotionEvent.ACTION_UP) {
                val n = cfg.rooms.size
                openRoom(if (ev.rawX < downX) (roomIndex + 1) % n else (roomIndex - 1 + n) % n)
            }
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    internal fun updateClock() {
        val now = Date()
        val t = timeFmt.format(now)
        clockView.putText(t)
        dateView.putText(dateFmt.format(now).replaceFirstChar { it.uppercase() })
        if (dimmed) updateDimScreen()
        if (roomIndex == HOME) { titleView.putText(homeTitle()); updateCover() }
    }

    internal fun checkDim() {
        val m = cfg.dimMinutes
        if (m <= 0 || dimmed || dialog?.isShowing == true || safetyDialog != null) return
        // Un aperçu demandé depuis la page web reste à l'écran jusqu'au bout.
        if (previewMoment.isNotEmpty() && SystemClock.uptimeMillis() < previewUntil) return
        noteTyping()
        if (SystemClock.uptimeMillis() - lastTouch > m * 60_000L) dim()
    }

    /** Empreinte du texte en cours de saisie, à la dernière vérification (null : on n'écrit pas). */
    private var typed: Int? = null
    /** Le clavier d'Android ne passe pas par nos écrans : un mot qui s'allonge compte comme un toucher, sinon la veille fermait la note en cours. */
    private fun noteTyping() {
        val field = (openSheets.lastOrNull { it.isShowing }?.currentFocus ?: currentFocus) as? EditText
        val now = field?.text?.toString()?.hashCode()
        if (now != null && now != typed) lastTouch = SystemClock.uptimeMillis()
        typed = now
    }

    internal fun dim() {
        dimmed = true
        // Un panneau ou une fenêtre laissé ouvert restait dessiné par-dessus l'écran de veille toute la nuit.
        closeWindows()
        blinkCaution(false)
        dimView.visibility = View.VISIBLE
        dimView.bringToFront()
        stage.visibility = View.INVISIBLE
        root.background = null
        shownDimStyle = ""
        updateDimScreen()
        dimView.onShown(true)
        motion?.rebaseline() // l'écran qui s'assombrit change l'éclairage de la pièce
        updateClock()
        app.mqtt.setScreenOff(true)
    }

    /** Écran de veille : noir (luminosité minimale) ou heure + météo (luminosité choisie). */
    internal fun applyDimBrightness() {
        val lit = cfg.effectiveDimStyle != "black"
        val level = if (roomDark()) minOf(cfg.dimBrightness, cfg.darkBrightness) else cfg.dimBrightness
        window.attributes = window.attributes.apply { screenBrightness = if (lit) level / 100f else 0.01f }
    }

    internal var shownDimStyle = ""

    /** Écran de veille ; passe tout seul au noir au début des heures calmes (et revient après). */
    internal fun updateDimScreen() {
        val style = cfg.effectiveDimStyle
        if (style != shownDimStyle) { shownDimStyle = style; applyDimBrightness() }
        // Avec l'heure et la météo : le pointage des matchs suivis et ce qui joue (à plusieurs, tour à tour).
        val playing = playersInRooms().map { it.first }.filter { it.state == "playing" }.sortedByDescending { playStart[it.id] ?: 0L }
        dimView.update(style, app.ha.states[cfg.weatherEntity].takeIf { cfg.weatherEntity.isNotEmpty() }, activeGames().filter { it.state != "PRE" || it.startsAt - System.currentTimeMillis() < 3 * 3_600_000L }, playing)
    }

    /** Luminosité normale : réglage de l'app (HA / page web), sinon celle du système. */
    internal fun applyBrightness() {
        // Pièce sombre : la luminosité choisie pour le noir, sans jamais dépasser celle demandée par ailleurs.
        val b = if (roomDark()) (if (cfg.brightness > 0) minOf(cfg.brightness, cfg.darkBrightness) else cfg.darkBrightness) else cfg.brightness
        window.attributes = window.attributes.apply {
            screenBrightness = if (b > 0) b / 100f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
    }

    internal fun undim() {
        val was = dimmed
        dimmed = false
        applyBrightness()
        if (was) app.mqtt.setScreenOff(false)
        stage.visibility = View.VISIBLE
        root.background = backdrop
        dimView.visibility = View.GONE
        dimView.onShown(false)
        if (was) motion?.rebaseline()
        blinkCaution(true)
        // Ce qui a changé sans être dessiné pendant la veille : l'en-tête et les minuteries.
        if (was && headerPending) { handler.removeCallbacks(headerUpdate); headerUpdate.run() }
        if (was) onTimers()
        if (cameraTiles.isNotEmpty()) refreshSnapshots()
        // Quelqu'un est arrivé ou l'équipe a marqué pendant la veille : on le dit maintenant.
        if (was && story.isNotEmpty()) handler.postDelayed({ tellStory() }, 700)
    }

    // ------------------------------------------------------------ messages de HA

    internal var notice: NotificationCard? = null
    /** La carte affichée est celle d'une minuterie finie : elle seule, en se fermant, arrête la sonnerie. */
    internal var timerCard = false
    internal var center: NotificationCenter? = null

    // ------------------------------------------------------------ minuteries

    internal lateinit var timerButton: LinearLayout
    internal lateinit var timerText: TextView
    internal var timerPanel: TimerPanel? = null

    /** Temps restant affiché dans l'en-tête : vide sans minuterie, null tant que le bouton n'a pas été dessiné. */
    private var timersShown: String? = null

    /** Rappelé chaque seconde tant qu'une minuterie tourne. En veille, rien de tout cela ne se voit : [undim] remet à jour. */
    internal val onTimers: () -> Unit = { if (!dimmed) showTimers() }

    private fun showTimers() {
        val next = KitchenTimers.list.minByOrNull { it.remaining() }
        val text = next?.let { KitchenTimers.format(it.remaining()) + if (KitchenTimers.list.size > 1) "  +${KitchenTimers.list.size - 1}" else "" } ?: ""
        val before = timersShown
        timersShown = text
        if (text != before) {
            timerText.visibility = if (next == null) View.GONE else View.VISIBLE
            timerText.text = text
        }
        // Le fond et les teintes ne changent qu'avec la première minuterie et après la dernière.
        if (before == null || before.isEmpty() != text.isEmpty()) {
            timerButton.background = Skin.headerButton(this, next != null, "timers") ?: if (next == null) null else roundRect(0x33FFB300, dpf(18))
            if (Skin.hasBanner) {
                timerText.setTextColor(if (Skin.inkedHeaderIcons) 0xFF0B0D14.toInt() else Skin.headerTint(next != null, "timers"))
                (timerButton.getChildAt(0) as? ImageView)?.let { tintHeaderIcon(it, next != null, "timers") }
            }
        }
        if (roomIndex == HOME) updateHomePreviews()
    }

    internal lateinit var bellView: BellView
    internal val onNoticesChanged: () -> Unit = {
        bellView.setCount(app.notices.count, app.notices.historyCount > 0)
        // Cloche masquée dans les réglages : les notifications s'affichent toujours, seule l'icône disparaît.
        if (!cfg.shows("bell")) bellView.visibility = View.GONE
    }

    // ------------------------------------------------------------ réglages

    internal fun openSettings() {
        val pin = cfg.pin
        if (pin.isEmpty()) { startActivity(Intent(this, SettingsActivity::class.java)); return }
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            hint = tr("Code PIN")
        }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(tr("Réglages"))
            .setView(FrameLayout(this).apply { setPadding(dp(24), dp(8), dp(24), 0); addView(input) })
            .setPositiveButton("OK") { _, _ ->
                // Comme sur la page web : après cinq erreurs il faut attendre, de plus en plus longtemps. Sinon les dix mille codes de
                // quatre chiffres s'essayaient à la main en une soirée, et le code ouvre aussi l'export des jetons.
                val wait = app.tabletPin.attempt("tablet", input.text.toString() == pin, SystemClock.elapsedRealtime())
                when {
                    wait == 0L -> startActivity(Intent(this, SettingsActivity::class.java))
                    wait == PinTries.WRONG -> Toast.makeText(this, tr("Code incorrect"), Toast.LENGTH_SHORT).show()
                    else -> Toast.makeText(this, ((wait + 59_999) / 60_000).let { min -> if (min <= 1) tr("Trop d'essais. Patientez une minute.") else tr("Trop d'essais. Réessayez dans") + " $min min." }, Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton(tr("Annuler"), null)
            .show().let { d -> openSheets.add(d); d.setOnDismissListener { openSheets.remove(d) } }
    }
}
