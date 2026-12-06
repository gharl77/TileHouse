package com.homepanel.kiosk

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable

/**
 * Skins : façons d'afficher l'app (formes, surfaces, couleurs du texte, polices, tuiles, pastilles, tailles).
 * Le thème (fond, motifs, salutation) reste celui choisi ; la skin décide seulement du dessin.
 * Les écrans de réglages de la tablette ne suivent pas la skin.
 *
 * Chaque skin est une [SkinDef] : une seule classe à écrire pour en ajouter une. Les écrans ne connaissent
 * que la façade [Skin] (ex. `Skin.ink`, `Skin.card(…)`, `Skin.tile(…)`) et ne contiennent aucun cas par skin.
 */

/** Apparence d'une tuile d'appareil dans un état donné (lue par [TileView], qui ne fait que dessiner). */
class TileLook(
    val fill: Int,                 // fond (0 = aucun)
    val stroke: Int = 0,           // contour (0 = aucun)
    val strokeDp: Float = 1f,
    val underline: Int = 0,        // ligne fine sous la tuile, à la place d'un fond (0 = aucune)
    val glow: Int = 0,             // lueur intérieure (0 = aucune)
    val iconCircle: Int,           // pastille ronde derrière l'icône (0 = aucune)
    val iconTint: Int,
    val iconScale: Float = 0.56f,  // taille de l'icône par rapport à sa pastille
    val name: Int,
    val status: Int,
    val nameFace: Typeface? = null,
    val statusFace: Typeface? = null,
    /** Interrupteur à bascule dessiné à la place de l'icône, pour les appareils qui s'allument et s'éteignent. */
    val toggle: Boolean = false,
    val dot: Int = 0,              // point à droite quand l'appareil est allumé (0 = aucun)
    val shadow: Int = 0,           // ombre franche décalée en bas à droite, façon bande dessinée (0 = aucune)
    val shadowDp: Float = 0f,
    val iconRing: Int = 0,         // cerne d'encre autour de la pastille de l'icône (0 = aucun)
    val iconBurst: Int = 0,        // étoile de bande dessinée derrière l'icône, à la place de la pastille (0 = aucune)
    /** Rangée : curseur hachuré à droite pour les lumières à intensité variable (fond du curseur, 0 = aucun). */
    val bar: Int = 0,
    val barFill: Int = 0,
    val barInk: Int = 0,
    /** Icône de bande dessinée : cernée de cette encre, avec une petite ombre franche (0 = icône simple). */
    val iconInk: Int = 0,
)

/** Définition d'une skin. Les valeurs par défaut sont celles du style HomeKit. */
open class SkinDef(val key: String, private val frName: String) {
    val name get() = tr(frName)
    protected val tint get() = Skin.tint
    protected fun a(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha shl 24)
    protected fun rr(color: Int, radius: Float, ctx: Context? = null, stroke: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = radius
        if (ctx != null && stroke != 0) setStroke(ctx.dp(1), stroke)
    }

    /** Pastel et Néon : l'accent vient du thème ; [tintFallback] sert quand le fond est gris. */
    open val usesTint = false
    open val tintSaturation = 0.45f
    open val tintFallback = 0xFFFFB300.toInt()

    // ---- tailles
    open val textScale = 1f
    open val tileMinW = 210
    open val tileH = 74
    open val tileGap = 12
    open val iconD = 38
    open val tilePad = 14
    open val nameSize = 15f
    open val statusSize = 13f
    open val tileRadius = 18f
    /** Coins coupés (haut gauche et bas droit) à la place des coins arrondis, en dp ; 0 = arrondis. */
    open val tileCut = 0f
    /** Tableau de bord : cadrans à aiguille dans la carte météo et pastilles en voyants d'alerte. */
    open val gauges = false
    /** Coins des vignettes de caméra et du grand curseur. */
    open val mediaRadius = 18f
    open val sliderRadius = 30f

    /** Nombre de rangées de pastilles dans l'en-tête ; au-delà, une pastille « +N » ouvre la liste complète. */
    open val chipRows = Int.MAX_VALUE
    /** Tuiles étroites : statuts raccourcis (ex. « 20,5° → 21° »). */
    open val shortStatus = false

    // ---- couleurs
    open val ink = Color.WHITE
    /** Transparence réellement utilisée pour un texte secondaire demandé à [alpha]. */
    open fun inkAlpha(alpha: Int) = alpha
    open val mute = 0xFF8E95A3.toInt()
    open val lineAlpha = 0x1A
    open val soft get() = GLASS_LIGHT
    open val accent get() = 0xFFFFB300.toInt()
    open val panel get() = 0xF51C222D.toInt()
    open val panelStroke get() = 0x26FFFFFF
    open val primary get() = WHITE_TILE
    open val onPrimary = 0xFF1C1C1E.toInt()
    open val sliderTrack get() = 0x66808088
    /** Niveau du grand curseur (lumière, volet, volume). */
    open val sliderFill get() = 0x66FFFFFF

    // ---- polices
    open val bold: Typeface get() = Typeface.create("sans-serif", Typeface.BOLD)
    open val medium: Typeface get() = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    /** Grands chiffres (heure, températures). */
    open val light: Typeface get() = Typeface.create("sans-serif-light", Typeface.NORMAL)
    /** Heure de l'écran de veille. */
    open val clockFace: Typeface get() = Typeface.create("sans-serif-thin", Typeface.NORMAL)

    // ---- surfaces
    open fun card(ctx: Context, radius: Float): Drawable = roundRect(GLASS, radius)
    open fun panelRadius(radius: Float) = radius
    open fun panelBg(ctx: Context, radius: Float): Drawable = GradientDrawable().apply {
        setColor(panel); cornerRadius = panelRadius(radius); setStroke(ctx.dp(1), panelStroke)
    }
    open fun softRect(ctx: Context, radius: Float): Drawable = roundRect(soft, radius)
    /** Pastille de l'en-tête selon son niveau (0 neutre, 1 attention, 2 alerte) : fond et couleur du texte. */
    open fun chip(ctx: Context, level: Int): Pair<Drawable, Int> =
        roundRect(when (level) { 2 -> 0xE6FF3B30.toInt(); 1 -> 0xD9FF9F0A.toInt(); else -> GLASS_LIGHT }, ctx.dpf(40)) to Color.WHITE
    /** Pastille personnalisée d'une couleur choisie : fond plein, texte clair ou sombre selon la couleur. */
    open fun chipColored(ctx: Context, color: Int): Pair<Drawable, Int> = rr(a(color, 0xE6), ctx.dpf(40)) to HomeExtras.textOn(color)
    /** Pilule de choix (modes du thermostat, boutons de l'écran vide). */
    open fun pill(ctx: Context, selected: Boolean): Pair<Drawable, Int> =
        if (selected) roundRect(WHITE_TILE, ctx.dpf(40)) to onPrimary else roundRect(GLASS_LIGHT, ctx.dpf(40)) to Color.WHITE
    open fun tile(active: Boolean, accent: Int): TileLook =
        if (active) TileLook(fill = WHITE_TILE, iconCircle = accent, iconTint = Color.WHITE, name = 0xFF1C1C1E.toInt(), status = 0xFF6E6E73.toInt())
        else TileLook(fill = GLASS, iconCircle = 0x2EFFFFFF, iconTint = 0xE6FFFFFF.toInt(), name = Color.WHITE, status = 0xA6FFFFFF.toInt())

    /** Fenêtres de contrôle : posées sur une feuille (vrai) ou flottant sur le voile sombre (faux). */
    open val dialogOnSheet = false
    open val dialogDim = 0.78f

    // ---- fond
    /** Voile posé sur une photo personnelle pour que le texte reste lisible (sombre, ou clair pour Papier). */
    open val photoVeil = 0x73000000
    open fun bgColors(colors: IntArray) = colors
    /** Transparence des motifs du thème sur le fond. */
    open val decorAlpha = 46
    /** Trame de points sur le fond, couleur des points (0 = aucune). */
    open val dots = 0

    // ---- habillage (bande dessinée) : les autres skins n'en dessinent pas
    /** Police du texte ordinaire (null : celle du système). */
    open val regular: Typeface? get() = null
    /** Police des grands titres : titre de l'écran, titres de section, cartouches (null : [bold]). */
    open val titleFace: Typeface? get() = null
    /** Grands titres en capitales (lettrage de bande dessinée). */
    open val titleCaps = false
    /** Couleur des titres de section (0 : l'encre, un peu atténuée). */
    open val sectionColor = 0
    /** Bandeau derrière l'en-tête (null : aucun), et l'encre qui s'y lit. */
    open fun banner(ctx: Context): Drawable? = null
    open val hasBanner = false
    open val bannerInk get() = ink
    /** Cadre du titre de l'écran (null : titre simple) ; [festive] : neige et bonnet de Noël. Son encre et son inclinaison. */
    open fun titleBox(ctx: Context, festive: Boolean): Drawable? = null
    open val titleInk get() = bannerInk
    open val titleTilt = 0f
    /** Fond d'un bouton rond de l'en-tête ([active] : musique en cours, match en direct, minuterie) ; null : comme avant. */
    open fun headerButton(ctx: Context, active: Boolean): Drawable? = null
    open fun headerTint(active: Boolean) = if (active) accent else (bannerInk and 0x00FFFFFF) or (inkAlpha(0xE6) shl 24)
    /**
     * Bouton d'un outil du haut ([kind] : "playing", "scores", "timers", "lists", "music", "morning", "bell") ; par défaut
     * le même pour tous. La bande dessinée donne sa couleur à chacun.
     */
    open fun headerButton(ctx: Context, active: Boolean, kind: String): Drawable? = headerButton(ctx, active)
    open fun headerTint(active: Boolean, kind: String) = headerTint(active)
    /** Icônes du haut cernées d'encre (bande dessinée). */
    open val inkedHeaderIcons = false
    /** Pastille d'alerte (notifications non lues) : fond et couleur du chiffre ; null = pastille rouge habituelle. */
    open fun alertBadge(ctx: Context): Pair<Drawable, Int>? = null
    /** Petit compteur (listes, lecture en cours) : fond et texte. */
    open fun badge(ctx: Context): Pair<Drawable, Int> = roundRect(accent, ctx.dpf(10)) to onPrimary
    /** Cartouche des titres de cartes (null : titre simple), et son encre. */
    open fun caption(ctx: Context): Drawable? = null
    open val captionInk get() = ink
    /** Étiquette (auteur d'un message) : fond et texte ; null : texte simple. */
    open fun tag(ctx: Context): Pair<Drawable, Int>? = null
    /** Onglet du rail des pièces (null : la pièce affichée est surlignée, comme avant), ses couleurs et l'écart entre onglets. */
    open fun railTab(ctx: Context, selected: Boolean): Drawable? = null
    open fun railInk(selected: Boolean) = if (selected) ink else (ink and 0x00FFFFFF) or (inkAlpha(0xB3) shl 24)
    open fun railIcon(selected: Boolean) = if (selected) accent else (ink and 0x00FFFFFF) or (inkAlpha(0xA6) shl 24)
    open val railBg get() = (ink and 0x00FFFFFF) or (inkAlpha(0x0D) shl 24)
    open val railGap = 2
    /** Étoile (bouton « Écrire ! », « Nouveau ! ») ; null : aucune. */
    open fun burst(ctx: Context): Drawable? = null
    /** Contour d'encre du grand curseur (0 : aucun). */
    open val sliderInk = 0
    /** Fond uni (avec la trame de points) à la place du thème et du fond d'écran : le thème ne se voit plus qu'au ruban. 0 = aucun. */
    open val plainBackground = 0
    /** Cartouche des titres de section (encadré crème penché), son encre et son inclinaison en degrés. */
    open fun cartouche(ctx: Context): Drawable? = null
    open val cartoucheInk get() = ink
    open val cartoucheTilt = 0f
    /** Ruban « Édition de Noël » à côté du titre de l'accueil : fond et encre (null = aucun ruban). */
    open fun ribbon(ctx: Context, fill: Int): Drawable? = null
    /** Accueil en couverture de magazine (titre en cartouche, numéro du jour, bulle, avatars, bandeau ATTENTION). */
    open val cover = false
    /** Messages de la famille sur des cartes de la skin, plutôt que sur du papier jaune. */
    open val notesOnCards get() = gauges
}

// ------------------------------------------------------------ les skins

/** Tuiles en verre, allumé = tuile blanche (style d'origine). */
private object HomeKitSkin : SkinDef("homekit", "HomeKit")

/** Comme HomeKit, en plus petit : plus d'appareils par ligne. */
private object CompactSkin : SkinDef("compact", "Compact") {
    override val textScale = 0.9f
    override val tileMinW = 160
    override val tileH = 58
    override val tileGap = 8
    override val iconD = 30
    override val tilePad = 10
    override val nameSize = 13.5f
    override val statusSize = 11.5f
    override val tileRadius = 14f
    override val shortStatus = true
}

/** Comme HomeKit, en très gros et très contrasté : 3 tuiles par ligne. */
private object ConfortSkin : SkinDef("confort", "Grand confort") {
    private const val DARK = 0xB3141418.toInt()
    override val textScale = 1.25f
    override val tileMinW = 300
    override val tileH = 104
    override val tileGap = 16
    override val iconD = 54
    override val tilePad = 20
    override val nameSize = 21f
    override val statusSize = 17f
    override val chipRows = 1
    override fun inkAlpha(alpha: Int) = if (alpha >= 0x80) maxOf(alpha, 0xF0) else alpha
    override val mute = 0xFFC9CED8.toInt()
    override val light: Typeface get() = Typeface.create("sans-serif", Typeface.NORMAL)
    override val photoVeil = 0x80000000.toInt()
    override fun card(ctx: Context, radius: Float): Drawable = rr(DARK, radius)
    override fun chip(ctx: Context, level: Int): Pair<Drawable, Int> =
        if (level == 0) roundRect(0x66FFFFFF, ctx.dpf(40)) to Color.WHITE else super.chip(ctx, level)
    override fun tile(active: Boolean, accent: Int): TileLook =
        if (active) TileLook(fill = WHITE_TILE, iconCircle = accent, iconTint = Color.WHITE, name = 0xFF1C1C1E.toInt(), status = 0xFF3A3A3F.toInt())
        else TileLook(fill = DARK, iconCircle = 0x2EFFFFFF, iconTint = Color.WHITE, name = Color.WHITE, status = 0xE6FFFFFF.toInt())
}

/** Sans tuiles pleines : lignes fines, typographie légère, allumé = icône et point de couleur. */
private object EpureSkin : SkinDef("epure", "Épuré") {
    override val nameSize = 16f
    /** Pas de tuiles pleines : la photo doit être nettement assombrie. */
    override val photoVeil = 0x99000000.toInt()
    override val mediaRadius = 10f
    override val sliderRadius = 18f
    override val soft get() = 0x14FFFFFF
    override val panel get() = 0xF50B0E13.toInt()
    override val panelStroke get() = 0x33FFFFFF
    override val bold: Typeface get() = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    override val medium: Typeface get() = Typeface.create("sans-serif", Typeface.NORMAL)
    override val light: Typeface get() = Typeface.create("sans-serif-thin", Typeface.NORMAL)
    override fun card(ctx: Context, radius: Float): Drawable = rr(0x0DFFFFFF, radius * 0.5f, ctx, 0x2EFFFFFF)
    override fun panelRadius(radius: Float) = radius * 0.55f
    override fun softRect(ctx: Context, radius: Float): Drawable = rr(0x0AFFFFFF, radius, ctx, 0x40FFFFFF)
    override fun chip(ctx: Context, level: Int): Pair<Drawable, Int> {
        val c = when (level) { 2 -> 0xFFFF6B5E.toInt(); 1 -> 0xFFFFB340.toInt(); else -> 0xE6FFFFFF.toInt() }
        return rr(0, ctx.dpf(40), ctx, a(c, 0x66)) to c
    }
    override fun chipColored(ctx: Context, color: Int): Pair<Drawable, Int> = rr(0, ctx.dpf(40), ctx, a(color, 0x99)) to color
    override fun pill(ctx: Context, selected: Boolean): Pair<Drawable, Int> =
        if (selected) rr(Color.WHITE, ctx.dpf(40)) to onPrimary else rr(0, ctx.dpf(40), ctx, 0x59FFFFFF) to Color.WHITE
    override fun tile(active: Boolean, accent: Int): TileLook =
        if (active) TileLook(fill = 0, underline = 0x29FFFFFF, iconCircle = 0, iconTint = accent, iconScale = 0.62f, name = Color.WHITE,
            status = a(accent, 0xE6), nameFace = Typeface.create("sans-serif-medium", Typeface.NORMAL), dot = accent)
        else TileLook(fill = 0, underline = 0x29FFFFFF, iconCircle = 0, iconTint = 0x99FFFFFF.toInt(), iconScale = 0.62f, name = 0xE6FFFFFF.toInt(),
            status = 0x8CFFFFFF.toInt(), nameFace = Typeface.create("sans-serif-light", Typeface.NORMAL))
}

/** Papier chaud et clair teinté par le thème, cartes blanches bordées, titres à empattements. */
private object PapierSkin : SkinDef("papier", "Papier") {
    private const val INK = 0xFF33281F.toInt()
    private const val SHEET = 0xFFFFFCF5.toInt()
    private const val EDGE = 0x2433281F
    override val tileRadius = 10f
    override val mediaRadius = 10f
    override val sliderRadius = 18f
    override val ink = INK
    override val mute = 0xFF8A7765.toInt()
    override val lineAlpha = 0x24
    override val soft get() = 0x1A33281F
    override val accent get() = 0xFFC8742E.toInt()
    override val panel get() = 0xFAFBF6EC.toInt()
    override val panelStroke get() = EDGE
    override val primary get() = INK
    override val onPrimary = 0xFFFBF6EC.toInt()
    override val sliderTrack get() = 0x2633281F
    override val sliderFill get() = a(accent, 0xE6)
    override val bold: Typeface get() = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    override val light: Typeface get() = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
    override val clockFace: Typeface get() = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
    override fun card(ctx: Context, radius: Float): Drawable = rr(SHEET, radius * 0.55f, ctx, EDGE)
    override fun panelRadius(radius: Float) = radius * 0.55f
    override fun chip(ctx: Context, level: Int): Pair<Drawable, Int> = when (level) {
        2 -> rr(0xFFC4452F.toInt(), ctx.dpf(8)) to Color.WHITE
        1 -> rr(0xFFF6D9A6.toInt(), ctx.dpf(8), ctx, 0x40C8742E) to INK
        else -> rr(SHEET, ctx.dpf(8), ctx, EDGE) to INK
    }
    override fun chipColored(ctx: Context, color: Int): Pair<Drawable, Int> = rr(color, ctx.dpf(8)) to HomeExtras.textOn(color)
    override fun pill(ctx: Context, selected: Boolean): Pair<Drawable, Int> =
        if (selected) rr(INK, ctx.dpf(10)) to onPrimary else rr(soft, ctx.dpf(10)) to INK
    override fun tile(active: Boolean, accent: Int): TileLook =
        if (active) TileLook(fill = 0xFFF8E3BC.toInt(), stroke = 0x59C8742E, iconCircle = accent, iconTint = Color.WHITE, name = INK, status = 0xFF8A5A2B.toInt())
        else TileLook(fill = SHEET, stroke = EDGE, iconCircle = 0x1433281F, iconTint = 0xCC33281F.toInt(), name = INK, status = 0xFF8A7765.toInt())
    override val dialogOnSheet = true
    override val dialogDim = 0.45f
    /** Voile de papier clair : la photo reste visible en filigrane sous le texte foncé. */
    override val photoVeil = 0xD1F6EFE2.toInt()
    override fun bgColors(colors: IntArray): IntArray {
        val paper = 0xFFF6EFE2.toInt()
        return intArrayOf(Skin.mix(colors[0], paper, 0.16f), Skin.mix(colors.getOrElse(1) { colors[0] }, paper, 0.10f), Skin.mix(colors.last(), paper, 0.06f))
    }
    override val decorAlpha = 56
}

/** Grandes cartes très arrondies aux tons doux tirés du thème, allumé = tuile pastel. */
private object PastelSkin : SkinDef("pastel", "Pastel") {
    private const val INK = 0xFF1F1A24.toInt()
    /** Surface « tonale » : gris sombre teinté par la couleur du thème. */
    private val tonal get() = Skin.mix(tint, 0xFF1B1D24.toInt(), 0.16f)
    private val on get() = Skin.mix(tint, Color.WHITE, 0.55f)
    override val usesTint = true
    override val tintFallback = 0xFFB8A6FF.toInt()
    override val tileH = 80
    override val tileGap = 14
    override val tilePad = 16
    override val tileRadius = 26f
    override val sliderRadius = 32f
    override val soft get() = a(tint, 0x33)
    override val accent get() = tint
    override val panel get() = a(Skin.mix(tint, 0xFF15171C.toInt(), 0.12f), 0xFA)
    override val panelStroke get() = a(tint, 0x33)
    override val primary get() = on
    override val onPrimary = INK
    override val sliderTrack get() = a(tint, 0x33)
    override val sliderFill get() = a(on, 0xE6)
    override val bold: Typeface get() = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    override val light: Typeface get() = Typeface.create("sans-serif", Typeface.NORMAL)
    override fun card(ctx: Context, radius: Float): Drawable = rr(a(tonal, 0xE6), radius * 1.3f)
    override fun panelRadius(radius: Float) = radius * 1.2f
    override fun chip(ctx: Context, level: Int): Pair<Drawable, Int> = when (level) {
        2 -> rr(0xFFFFB4AB.toInt(), ctx.dpf(10)) to 0xFF410002.toInt()
        1 -> rr(0xFFFFDDB3.toInt(), ctx.dpf(10)) to 0xFF2A1800.toInt()
        else -> rr(a(tonal, 0xE6), ctx.dpf(10), ctx, a(tint, 0x40)) to Color.WHITE
    }
    override fun pill(ctx: Context, selected: Boolean): Pair<Drawable, Int> =
        if (selected) rr(on, ctx.dpf(40)) to INK else rr(soft, ctx.dpf(40)) to Color.WHITE
    override fun tile(active: Boolean, accent: Int): TileLook =
        if (active) TileLook(fill = on, iconCircle = Skin.mix(tint, Color.BLACK, 0.55f), iconTint = on, name = INK, status = a(INK, 0xB3))
        else TileLook(fill = tonal, iconCircle = a(tint, 0x33), iconTint = 0xE6FFFFFF.toInt(), name = Color.WHITE, status = 0xA6FFFFFF.toInt())
}

/** Fond très sombre, tuiles en contour, allumé = lueur de la couleur du thème, chiffres à chasse fixe. */
private object NeonSkin : SkinDef("neon", "Néon") {
    private const val DARK = 0x99040609.toInt()
    override val usesTint = true
    override val tintSaturation = 0.85f
    override val tintFallback = 0xFF35E0FF.toInt()
    override val tileRadius = 14f
    override val mediaRadius = 10f
    override val sliderRadius = 18f
    override val soft get() = a(tint, 0x1F)
    override val accent get() = tint
    override val panel get() = 0xF705070B.toInt()
    override val panelStroke get() = a(tint, 0x80)
    override val primary get() = tint
    override val onPrimary = 0xFF05070B.toInt()
    override val sliderTrack get() = 0x26FFFFFF
    override val sliderFill get() = a(tint, 0xD9)
    override val bold: Typeface get() = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    override val medium: Typeface get() = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
    override val light: Typeface get() = Typeface.MONOSPACE
    override val clockFace: Typeface get() = Typeface.MONOSPACE
    override fun card(ctx: Context, radius: Float): Drawable = rr(DARK, radius * 0.65f, ctx, a(tint, 0x59))
    override fun panelRadius(radius: Float) = radius * 0.55f
    override fun softRect(ctx: Context, radius: Float): Drawable = rr(0, radius, ctx, a(tint, 0x80))
    override fun chip(ctx: Context, level: Int): Pair<Drawable, Int> {
        // Neutre : texte blanc et contour discret de la couleur du thème (pour ne pas ressembler à une alerte)
        val c = when (level) { 2 -> 0xFFFF4D6D.toInt(); 1 -> 0xFFFFC233.toInt(); else -> 0xE6FFFFFF.toInt() }
        return rr(DARK, ctx.dpf(8), ctx, if (level == 0) a(tint, 0x66) else a(c, 0xB3)) to c
    }
    override fun pill(ctx: Context, selected: Boolean): Pair<Drawable, Int> =
        if (selected) rr(tint, ctx.dpf(8)) to onPrimary else rr(0, ctx.dpf(8), ctx, a(tint, 0x80)) to tint
    override fun tile(active: Boolean, accent: Int): TileLook =
        if (active) TileLook(fill = DARK, stroke = a(tint, 0xE6), strokeDp = 1.5f, glow = tint, iconCircle = 0, iconTint = tint, iconScale = 0.6f,
            name = Color.WHITE, status = a(tint, 0xE6))
        else TileLook(fill = DARK, stroke = 0x2EFFFFFF, iconCircle = 0, iconTint = 0x80FFFFFF.toInt(), iconScale = 0.6f,
            name = 0xCCFFFFFF.toInt(), status = 0x80FFFFFF.toInt())
    override fun bgColors(colors: IntArray) =
        intArrayOf(Skin.mix(colors[0], Color.BLACK, 0.30f), Skin.mix(colors.getOrElse(1) { colors[0] }, Color.BLACK, 0.18f), Skin.mix(colors.last(), Color.BLACK, 0.10f))
    override val decorAlpha = 30
    override val photoVeil = 0xBF000000.toInt()
}

/** Trace dans [path] un rectangle dont le coin haut gauche et le coin bas droit sont coupés de [cut] pixels. */
fun cutPath(path: android.graphics.Path, l: Float, t: Float, r: Float, b: Float, cut: Float) {
    val c = minOf(cut, (b - t) / 3f, (r - l) / 3f)
    path.rewind()
    path.moveTo(l + c, t); path.lineTo(r, t); path.lineTo(r, b - c); path.lineTo(r - c, b); path.lineTo(l, b); path.lineTo(l, t + c); path.close()
}

/** Surface à coins coupés (cartes, pastilles et boutons de la skin Cockpit) : fond et contour facultatifs. */
class CutDrawable(private val fill: Int, private val stroke: Int, private val strokePx: Float, private val cutPx: Float) : Drawable() {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val path = android.graphics.Path()
    override fun draw(c: android.graphics.Canvas) {
        val b = bounds
        val i = if (stroke != 0) strokePx / 2f else 0f
        cutPath(path, b.left + i, b.top + i, b.right - i, b.bottom - i, cutPx)
        if (fill != 0) { paint.style = android.graphics.Paint.Style.FILL; paint.color = fill; c.drawPath(path, paint) }
        if (stroke != 0) { paint.style = android.graphics.Paint.Style.STROKE; paint.strokeWidth = strokePx; paint.color = stroke; c.drawPath(path, paint) }
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

/**
 * Case de bande dessinée : fond, contour d'encre et ombre franche décalée en bas à droite. L'ombre est dessinée dans les
 * limites de la vue : la case est plus petite de [shadowPx] à droite et en bas.
 */
/** [centered] : la face est centrée dans la vue (l'ombre mord sur la marge), pour qu'une icône centrée tombe au milieu du rond. */
class InkDrawable(private val fill: Int, private val ink: Int, private val strokePx: Float, private val radiusPx: Float, private val shadowPx: Float = 0f, private val centered: Boolean = false) : Drawable() {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val r = android.graphics.RectF()
    override fun draw(c: android.graphics.Canvas) {
        val b = bounds
        if (shadowPx > 0f) {
            paint.style = android.graphics.Paint.Style.FILL; paint.color = ink
            val o = if (centered) shadowPx else 0f
            r.set(b.left + shadowPx + o, b.top + shadowPx + o, b.right.toFloat(), b.bottom.toFloat()); c.drawRoundRect(r, radiusPx, radiusPx, paint)
        }
        val h = strokePx / 2f
        val o = if (centered) shadowPx else 0f
        r.set(b.left + o + h, b.top + o + h, b.right - shadowPx - h, b.bottom - shadowPx - h)
        if (fill != 0) { paint.style = android.graphics.Paint.Style.FILL; paint.color = fill; c.drawRoundRect(r, radiusPx, radiusPx, paint) }
        if (strokePx > 0f) { paint.style = android.graphics.Paint.Style.STROKE; paint.strokeWidth = strokePx; paint.color = ink; c.drawRoundRect(r, radiusPx, radiusPx, paint) }
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

/** Étoile de bande dessinée (« Écrire ! », « Nouveau ! »), étirée à la taille de la vue. */
class BurstDrawable(private val fill: Int, private val ink: Int, private val strokePx: Float) : Drawable() {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = android.graphics.Paint.Join.ROUND }
    private val path = android.graphics.Path()
    override fun draw(c: android.graphics.Canvas) {
        val b = bounds; val m = strokePx
        val w = b.width() - 2 * m; val h = b.height() - 2 * m
        path.rewind()
        for (i in POINTS.indices step 2) {
            val x = b.left + m + POINTS[i] / 60f * w; val y = b.top + m + POINTS[i + 1] / 60f * h
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        paint.style = android.graphics.Paint.Style.FILL; paint.color = fill; c.drawPath(path, paint)
        paint.style = android.graphics.Paint.Style.STROKE; paint.strokeWidth = strokePx; paint.color = ink; c.drawPath(path, paint)
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    private companion object {
        /** Les pointes de l'étoile, dans un carré de 60 (la même que celle de Harfang). */
        val POINTS = floatArrayOf(58f, 36f, 48f, 40f, 50f, 51f, 39f, 49f, 33f, 59f, 26f, 51f, 16f, 55f, 15f, 44f, 4f, 42f, 9f, 32f,
            2f, 24f, 12f, 20f, 10f, 9f, 21f, 11f, 27f, 1f, 34f, 9f, 44f, 5f, 45f, 16f, 56f, 18f, 51f, 28f)
    }
}

/** Trame de points d'une page de bande dessinée : un point de [color] tous les [stepPx] pixels. */
fun dotsPaint(color: Int, stepPx: Float, radiusPx: Float): android.graphics.Paint {
    val n = maxOf(2, Math.round(stepPx))
    val tile = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.ARGB_8888)
    android.graphics.Canvas(tile).drawCircle(n / 2f, n / 2f, radiusPx, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
    return android.graphics.Paint().apply { shader = android.graphics.BitmapShader(tile, android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT) }
}

/** Poste de pilotage : fond très sombre, surfaces à coins coupés, ambre pour ce qui est allumé, cyan pour le reste, chiffres à chasse fixe. */
private object CockpitSkin : SkinDef("cockpit", "Cockpit") {
    private const val AMBER = 0xFFFFB020.toInt()
    private const val CYAN = 0xFF3FD0E0.toInt()
    private const val INK = 0xFFD6ECF2.toInt()
    private const val DARK = 0xCC0A121C.toInt()
    private const val EDGE = 0xFF2A4A66.toInt()
    private const val NIGHT = 0xFF070B12.toInt()
    private fun cut(ctx: Context, fill: Int, stroke: Int, cutDp: Int = 10, strokeDp: Float = 1f) = CutDrawable(fill, stroke, ctx.dpf(strokeDp), ctx.dpf(cutDp))
    override val tileCut = 10f
    override val gauges = true
    override val mediaRadius = 4f
    override val sliderRadius = 8f
    override val ink = INK
    override val mute = 0xFF7F9CB0.toInt()
    override val lineAlpha = 0x26
    override val soft get() = a(CYAN, 0x26)
    override val accent get() = AMBER
    override val panel get() = 0xF7070B12.toInt()
    override val panelStroke get() = a(CYAN, 0x80)
    override val primary get() = AMBER
    override val onPrimary = 0xFF0A0E14.toInt()
    override val sliderTrack get() = 0x592A4A66
    override val sliderFill get() = a(AMBER, 0xD9)
    override val bold: Typeface get() = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    override val medium: Typeface get() = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
    override val light: Typeface get() = Typeface.MONOSPACE
    override val clockFace: Typeface get() = Typeface.MONOSPACE
    override fun card(ctx: Context, radius: Float): Drawable = cut(ctx, DARK, a(CYAN, 0x59), 12)
    override fun panelBg(ctx: Context, radius: Float): Drawable = cut(ctx, panel, panelStroke, 16)
    override fun softRect(ctx: Context, radius: Float): Drawable = cut(ctx, a(CYAN, 0x14), a(CYAN, 0x80), 8)
    /** Voyants d'alerte : rouge ou ambre allumé, sinon éteint (cadre sombre, texte discret). */
    private fun lamp(ctx: Context, fill: Int, stroke: Int) = GradientDrawable().apply { setColor(fill); cornerRadius = ctx.dpf(3); setStroke(ctx.dp(1.5f), stroke) }
    override fun chip(ctx: Context, level: Int): Pair<Drawable, Int> = when (level) {
        2 -> lamp(ctx, 0xFF4A1212.toInt(), 0xFFFF4D4D.toInt()) to 0xFFFFA3A3.toInt()
        1 -> lamp(ctx, 0xFF3A2A08.toInt(), AMBER) to AMBER
        else -> lamp(ctx, 0xFF0E1824.toInt(), EDGE) to 0xFF8FB3C4.toInt()
    }
    override fun chipColored(ctx: Context, color: Int): Pair<Drawable, Int> = lamp(ctx, Skin.mix(color, NIGHT, 0.28f), color) to Skin.mix(color, Color.WHITE, 0.45f)
    override fun pill(ctx: Context, selected: Boolean): Pair<Drawable, Int> =
        if (selected) cut(ctx, AMBER, 0, 8) to onPrimary else cut(ctx, 0, a(CYAN, 0x99), 8) to CYAN
    override fun tile(active: Boolean, accent: Int): TileLook =
        if (active) TileLook(fill = 0xD92A1E08.toInt(), stroke = AMBER, strokeDp = 1.5f, iconCircle = 0, iconTint = AMBER, iconScale = 0.6f,
            name = 0xFFFFD98A.toInt(), status = AMBER, statusFace = Typeface.MONOSPACE, toggle = true, dot = AMBER)
        else TileLook(fill = DARK, stroke = EDGE, iconCircle = 0, iconTint = a(CYAN, 0xB3), iconScale = 0.6f,
            name = INK, status = a(CYAN, 0xCC), statusFace = Typeface.MONOSPACE, toggle = true)
    override fun bgColors(colors: IntArray) =
        intArrayOf(Skin.mix(colors[0], NIGHT, 0.14f), Skin.mix(colors.getOrElse(1) { colors[0] }, NIGHT, 0.09f), Skin.mix(colors.last(), NIGHT, 0.05f))
    override val decorAlpha = 24
    override val photoVeil = 0xCC000000.toInt()
}

/**
 * Bande dessinée, à la manière du style nocturne de Harfang : cases bleu nuit cernées d'encre avec une ombre franche,
 * bandeau doré, onglets, cartouches crème, étoiles, lettrage de BD (Bangers pour les titres, Comic Neue pour le texte)
 * et trame de points sur la gouttière. Le thème garde son fond, ses motifs et sa salutation : la gouttière garde son
 * dégradé, à peine teinté de bleu nuit.
 */
private object ComicSkin : SkinDef("bd", "Bande dessinée") {
    private const val INK = 0xFF0B0D14.toInt()
    private const val POP = 0xFFEDB84A.toInt()
    private const val POP_INK = 0xFF16181D.toInt()
    private const val SURF = 0xFF28325A.toInt()
    private const val SURF2 = 0xFF222B4F.toInt()
    private const val TEXT = 0xFFF1F3FA.toInt()
    private const val MUTED = 0xFFBCC4DC.toInt()
    private const val CREAM = 0xFFFFF3C4.toInt()
    private const val EDGE = 0xFF8F9BC6.toInt()
    private const val DANGER = 0xFFFF9A90.toInt()
    private const val PAGE = 0xFF1B2340.toInt()
    private const val HI = 0xFF3A4780.toInt()
    private const val ALERT = 0xFFC8102E.toInt()

    /** Polices embarquées (licence SIL OFL) ; celles du système si elles manquent. */
    private fun font(res: Int): Typeface? = try { App.instance.resources.getFont(res) } catch (_: Throwable) { null }
    private val bangers by lazy { font(R.font.bangers) }
    private val comic by lazy { font(R.font.comic_neue) }
    private val comicBold by lazy { font(R.font.comic_neue_bold) }
    private fun ink(ctx: Context, fill: Int, radiusDp: Float, strokeDp: Float, shadowDp: Float = 0f) =
        InkDrawable(fill, INK, ctx.dpf(strokeDp), ctx.dpf(radiusDp), ctx.dpf(shadowDp))

    // Rangées comme dans le tableau de bord « Comic Book » de Home Assistant : deux colonnes, icône ronde, curseur hachuré.
    override val tileRadius = 10f
    override val tileMinW = 430
    override val tileH = 64
    override val tileGap = 14
    override val iconD = 42
    override val mediaRadius = 4f
    override val sliderRadius = 8f
    override val ink = TEXT
    override val mute = MUTED
    override val lineAlpha = 0x26
    override val soft get() = SURF2
    override val accent get() = POP
    override val panel get() = SURF
    override val panelStroke get() = INK
    override val primary get() = POP
    override val onPrimary = POP_INK
    override val sliderTrack get() = SURF2
    override val sliderFill get() = POP
    override val bold: Typeface get() = comicBold ?: super.bold
    override val medium: Typeface get() = comicBold ?: super.medium
    override val light: Typeface get() = bangers ?: super.light
    override val clockFace: Typeface get() = bangers ?: super.clockFace
    override val regular: Typeface? get() = comic
    override val titleFace: Typeface? get() = bangers
    override val titleCaps = true

    override fun card(ctx: Context, radius: Float): Drawable = ink(ctx, SURF, 4f, 3f, 6f)
    override fun panelBg(ctx: Context, radius: Float): Drawable = ink(ctx, SURF, 4f, 3f, 6f)
    override fun softRect(ctx: Context, radius: Float): Drawable = ink(ctx, SURF2, 4f, 2f)
    // Pastilles en cartouches de BD : crème au repos, dorées quand quelque chose est allumé, rouges pour une alerte.
    override fun chip(ctx: Context, level: Int): Pair<Drawable, Int> = when (level) {
        2 -> ink(ctx, ALERT, 3f, 2.5f, 3f) to 0xFFFFFFFF.toInt()
        1 -> ink(ctx, POP, 3f, 2.5f, 3f) to POP_INK
        else -> ink(ctx, CREAM, 3f, 2.5f, 3f) to POP_INK
    }
    override fun chipColored(ctx: Context, color: Int): Pair<Drawable, Int> = ink(ctx, a(color, 0xFF), 4f, 2.5f, 3f) to HomeExtras.textOn(color)
    override fun pill(ctx: Context, selected: Boolean): Pair<Drawable, Int> =
        if (selected) ink(ctx, POP, 9f, 2f, 2f) to POP_INK else ink(ctx, SURF, 9f, 2f) to TEXT
    // La rangée reste bleu nuit ; allumé, l'icône passe dans une étoile dorée (comme le tableau de bord de Home Assistant).
    override fun tile(active: Boolean, accent: Int): TileLook = TileLook(
        fill = SURF, stroke = INK, strokeDp = 2.5f, shadow = INK, shadowDp = 4f,
        iconCircle = if (active) 0 else HI, iconRing = INK, iconBurst = if (active) POP else 0, iconScale = if (active) 0.56f else 0.6f,
        iconTint = if (active) 0xFFFFFFFF.toInt() else CREAM, name = TEXT, status = MUTED,
        bar = PAGE, barFill = POP, barInk = INK, iconInk = INK)

    // Fond de page du tableau de bord : bleu nuit uni sous la trame de points, quel que soit le thème ;
    // le thème (Noël, automne…) se montre par le ruban de l'accueil et la salutation.
    override val plainBackground = PAGE
    override val dots = 0x12FFFFFF
    override val photoVeil = 0xB3000000.toInt()

    // Pas de bandeau plein : comme sur la couverture du tableau de bord de Home Assistant, le titre est un cartouche doré
    // penché sur la page bleu nuit, et l'heure se lit en blanc.
    override val hasBanner = true
    override val bannerInk get() = TEXT
    override fun titleBox(ctx: Context, festive: Boolean): Drawable = TitleBoxDrawable(POP, INK, ctx.dpf(3f), ctx.dpf(4f), festive, ctx.resources.displayMetrics.density)
    override val titleInk get() = POP_INK
    override val titleTilt = -1.5f
    override fun headerButton(ctx: Context, active: Boolean): Drawable = InkDrawable(if (active) POP_INK else CREAM, POP_INK, ctx.dpf(2.5f), ctx.dpf(40f))
    override fun headerTint(active: Boolean) = if (active) POP else POP_INK
    // Chaque icône du haut a la couleur de son objet (cloche dorée, note noire, soleil jaune…), cernée d'encre, sur un
    // bouton crème ; actif (minuterie en cours, musique qui joue, match en direct), le bouton passe au bleu ciel.
    private val TOOL_COLORS = mapOf("playing" to 0xFF2E3340.toInt(), "scores" to 0xFFE8B020.toInt(), "timers" to 0xFFB8C0CC.toInt(),
        "lists" to 0xFF3FAE5A.toInt(), "music" to POP_INK, "morning" to 0xFFFFC61A.toInt(), "bell" to 0xFFD9A21E.toInt())
    private const val ACTIVE_TOOL = 0xFF7EC8F0.toInt()
    override fun headerButton(ctx: Context, active: Boolean, kind: String): Drawable {
        if (kind !in TOOL_COLORS) return headerButton(ctx, active)
        return InkDrawable(if (active) ACTIVE_TOOL else CREAM, POP_INK, ctx.dpf(2.5f), ctx.dpf(40f), ctx.dpf(2.5f), centered = true)
    }
    override fun headerTint(active: Boolean, kind: String): Int = TOOL_COLORS[kind] ?: headerTint(active)
    override val inkedHeaderIcons = true
    /** Pastille rouge cernée d'encre, chiffre blanc (notifications). */
    override fun alertBadge(ctx: Context): Pair<Drawable, Int> = InkDrawable(0xFFC8102E.toInt(), POP_INK, ctx.dpf(2f), ctx.dpf(10f)) to 0xFFFFFFFF.toInt()
    override fun badge(ctx: Context): Pair<Drawable, Int> = InkDrawable(POP_INK, POP_INK, ctx.dpf(2f), ctx.dpf(10f)) to POP
    override fun caption(ctx: Context): Drawable = ink(ctx, CREAM, 0f, 2.5f)
    override val captionInk get() = POP_INK
    override fun tag(ctx: Context): Pair<Drawable, Int> = ink(ctx, POP, 0f, 2f) to POP_INK
    override fun railTab(ctx: Context, selected: Boolean): Drawable = if (selected) ink(ctx, POP, 4f, 2.5f, 3f) else ink(ctx, SURF, 4f, 2.5f)
    override fun railInk(selected: Boolean) = if (selected) POP_INK else TEXT
    override fun railIcon(selected: Boolean) = if (selected) POP_INK else MUTED
    override val railBg get() = 0
    override val railGap = 6
    override val sectionColor = POP
    override fun burst(ctx: Context): Drawable = BurstDrawable(POP, INK, ctx.dpf(2.5f))
    override val sliderInk = INK
    override fun cartouche(ctx: Context): Drawable = ink(ctx, CREAM, 3f, 2.5f, 3f)
    override val cartoucheInk get() = POP_INK
    override val cartoucheTilt = -1.2f
    override fun ribbon(ctx: Context, fill: Int): Drawable = ink(ctx, fill, 0f, 2.5f, 3f)
    override val cover = true
    override val dialogOnSheet = true
    override val notesOnCards get() = true
}

// ------------------------------------------------------------ façade

/** Skin en cours : ce que les écrans utilisent. */
object Skin {
    private val all: List<SkinDef> = listOf(HomeKitSkin, EpureSkin, PapierSkin, PastelSkin, NeonSkin, CockpitSkin, CompactSkin, ConfortSkin, ComicSkin)
    val keys = all.map { it.key }
    val names get() = all.map { it.name }

    private var cur: SkinDef = HomeKitSkin
    val key get() = cur.key

    /** Couleur tirée du thème ou du fond d'écran (accent de Pastel et Néon). */
    var tint = 0xFFFFB300.toInt()
        private set

    /** Ce qui a servi à charger la skin : si ça change, l'écran est reconstruit. */
    var signature = ""
        private set

    private fun def(key: String) = all.firstOrNull { it.key == key } ?: HomeKitSkin
    fun signatureOf(cfg: ConfigStore) = def(cfg.activeSkin).let { cfg.layout + "|" + cfg.homeStyle + "|" + it.key + if (it.usesTint) "|" + cfg.activeTheme + "|" + cfg.wallpaper + "|" + cfg.wallpaperRev else "" }

    fun load(cfg: ConfigStore) {
        cur = def(cfg.activeSkin)
        signature = signatureOf(cfg)
        val theme = Themes.get(cfg.activeTheme)
        val photo = if (cur.usesTint && theme == null && PhotoWallpaper.isPhoto(cfg.wallpaper)) PhotoWallpaper.averageColor(App.instance, cfg.wallpaper) else null
        tint = tintOf(theme?.colors ?: photo?.let { intArrayOf(it) } ?: Wallpapers.colorsOf(cfg.wallpaper))
    }

    /** Couleur vive tirée de la couleur la plus saturée du fond (ou la couleur de secours si le fond est gris). */
    private fun tintOf(colors: IntArray): Int {
        val hsv = FloatArray(3)
        val best = colors.maxByOrNull { Color.colorToHSV(it, hsv); hsv[1] * hsv[2] } ?: return cur.tintFallback
        Color.colorToHSV(best, hsv)
        if (hsv[1] < 0.15f) return cur.tintFallback
        hsv[1] = cur.tintSaturation
        hsv[2] = 1f
        return Color.HSVToColor(hsv)
    }

    /** Mélange opaque de [c] (part [keep]) et de [base]. Calcul direct sur les octets, sans dépendre d'Android. */
    fun mix(c: Int, base: Int, keep: Float): Int {
        fun ch(shift: Int) = (((c shr shift) and 0xFF) * keep + ((base shr shift) and 0xFF) * (1 - keep)).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** Sélectionne une skin par sa clé (tests). */
    internal fun use(key: String) { cur = def(key) }

    // tailles
    val textScale get() = cur.textScale
    val tileMinW get() = cur.tileMinW
    val tileH get() = cur.tileH
    val tileGap get() = cur.tileGap
    val iconD get() = cur.iconD
    val tilePad get() = cur.tilePad
    val nameSize get() = cur.nameSize
    val statusSize get() = cur.statusSize
    val tileRadius get() = cur.tileRadius
    val tileCut get() = cur.tileCut
    val gauges get() = cur.gauges
    val mediaRadius get() = cur.mediaRadius
    val sliderRadius get() = cur.sliderRadius
    val chipRows get() = cur.chipRows
    val shortStatus get() = cur.shortStatus

    // couleurs
    /** Encre du texte et des icônes. */
    val ink get() = cur.ink
    /** Encre avec une transparence (0–255), pour les textes secondaires. */
    fun fg(alpha: Int): Int = (cur.ink and 0x00FFFFFF) or (cur.inkAlpha(alpha) shl 24)
    val mute get() = cur.mute
    val line get() = fg(cur.lineAlpha)
    /** Fond doux des boutons ronds, pilules inactives et pastilles neutres. */
    val soft get() = cur.soft
    /** Couleur d'accent de l'interface (minuteries, sélection). */
    val accent get() = cur.accent
    /** Fond des fenêtres et panneaux (contrôles, notifications, Ce matin…). */
    val panel get() = cur.panel
    /** Bouton principal (OK, Ouvrir les réglages) : fond et texte. */
    val primary get() = cur.primary
    val onPrimary get() = cur.onPrimary
    val sliderTrack get() = cur.sliderTrack
    val sliderFill get() = cur.sliderFill

    // polices
    val bold get() = cur.bold
    val medium get() = cur.medium
    val light get() = cur.light
    val clockFace get() = cur.clockFace

    // surfaces
    fun card(ctx: Context, radius: Float) = cur.card(ctx, radius)
    fun panelBg(ctx: Context, radius: Float): Drawable = cur.panelBg(ctx, radius)
    fun softRect(ctx: Context, radius: Float) = cur.softRect(ctx, radius)
    fun chip(ctx: Context, level: Int) = cur.chip(ctx, level)
    fun chipColored(ctx: Context, color: Int) = cur.chipColored(ctx, color)
    fun pill(ctx: Context, selected: Boolean) = cur.pill(ctx, selected)
    fun tile(active: Boolean, accent: Int) = cur.tile(active, accent)
    val dialogOnSheet get() = cur.dialogOnSheet
    val dialogDim get() = cur.dialogDim

    // fond
    val photoVeil get() = cur.photoVeil

    /** Voile de la skin, renforcé ou allégé par le réglage [level] (0 à 100 ; 50 = tel que prévu par la skin). */
    fun photoVeil(level: Int): Int {
        val base = cur.photoVeil
        val alpha = ((base ushr 24) * (level.coerceIn(0, 100) / 50f)).toInt().coerceIn(0x1F, 0xEB)
        return (base and 0x00FFFFFF) or (alpha shl 24)
    }
    fun bgColors(colors: IntArray) = cur.bgColors(colors)
    val decorAlpha get() = cur.decorAlpha
    val dots get() = cur.dots

    // habillage (bande dessinée)
    val regular get() = cur.regular
    val titleFace get() = cur.titleFace
    val titleCaps get() = cur.titleCaps
    val sectionColor get() = cur.sectionColor
    fun banner(ctx: Context) = cur.banner(ctx)
    /** Encre de l'en-tête (sur le bandeau s'il y en a un) et ses textes secondaires. */
    val bannerInk get() = cur.bannerInk
    val hasBanner get() = cur.hasBanner
    fun headerFg(alpha: Int): Int = (cur.bannerInk and 0x00FFFFFF) or (cur.inkAlpha(alpha) shl 24)
    fun headerButton(ctx: Context, active: Boolean) = cur.headerButton(ctx, active)
    fun headerTint(active: Boolean) = cur.headerTint(active)
    fun headerButton(ctx: Context, active: Boolean, kind: String) = cur.headerButton(ctx, active, kind)
    fun headerTint(active: Boolean, kind: String) = cur.headerTint(active, kind)
    val inkedHeaderIcons get() = cur.inkedHeaderIcons
    fun alertBadge(ctx: Context) = cur.alertBadge(ctx)
    fun badge(ctx: Context) = cur.badge(ctx)
    fun caption(ctx: Context) = cur.caption(ctx)
    val captionInk get() = cur.captionInk
    fun tag(ctx: Context) = cur.tag(ctx)
    fun railTab(ctx: Context, selected: Boolean) = cur.railTab(ctx, selected)
    fun railInk(selected: Boolean) = cur.railInk(selected)
    fun railIcon(selected: Boolean) = cur.railIcon(selected)
    val railBg get() = cur.railBg
    val railGap get() = cur.railGap
    fun burst(ctx: Context) = cur.burst(ctx)
    val sliderInk get() = cur.sliderInk
    val plainBackground get() = cur.plainBackground
    fun cartouche(ctx: Context) = cur.cartouche(ctx)
    val cartoucheInk get() = cur.cartoucheInk
    val cartoucheTilt get() = cur.cartoucheTilt
    fun ribbon(ctx: Context, fill: Int) = cur.ribbon(ctx, fill)
    fun titleBox(ctx: Context, festive: Boolean) = cur.titleBox(ctx, festive)
    val titleInk get() = cur.titleInk
    val titleTilt get() = cur.titleTilt
    val cover get() = cur.cover
    val notesOnCards get() = cur.notesOnCards
    /** Les pastilles vont sous l'en-tête : tableau de bord (voyants pleine largeur) ou bandeau (BD). */
    val chipsBelow get() = cur.gauges || cur.hasBanner
}
