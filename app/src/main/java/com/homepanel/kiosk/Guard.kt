package com.homepanel.kiosk

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONException
import org.json.JSONObject
import java.util.Locale

/**
 * Ce que la page web peut faire des jetons et des mots de passe gardés par la tablette. Sans code PIN, toute personne sur le
 * Wi-Fi peut ouvrir cette page : elle ne doit pouvoir ni les télécharger, ni les faire envoyer ailleurs.
 */
object Guard {
    /** Une adresse écrite simplement : la machine, peut-être un port, peut-être un chemin. « http:// » en minuscules seulement : voir [scheme]. */
    private val PLAIN = Regex("^(?:https?://)?(\\[[0-9A-Fa-f:.]+]|[A-Za-z0-9._-]+)(?::\\d{1,5})?(?:/.*)?$")
    private val SCHEME = Regex("^https?://", RegexOption.IGNORE_CASE)

    /**
     * L'adresse telle que l'app s'en sert : « Http://maison » (première majuscule mise par un clavier) devient « http://maison ». Sinon
     * l'app ne reconnaît pas le début, en ajoute un second, et « http://HTTP://maison » désigne une machine nommée « http ».
     */
    fun scheme(address: String): String = SCHEME.replace(address.trim()) { it.value.lowercase(Locale.ROOT) }

    /**
     * Machine d'une adresse, en minuscules (« http://192.168.1.10:8123/x » → « 192.168.1.10 ») ; "" si elle est vide, null si elle
     * n'est pas écrite simplement : « http://ailleurs\\@192.168.1.10 » montre une machine à l'œil et une autre au réseau.
     */
    fun host(address: String): String? {
        val a = address.trim()
        return if (a.isEmpty()) "" else PLAIN.matchEntire(a)?.groupValues?.get(1)?.lowercase(Locale.ROOT)
    }

    /** Début d'une adresse (« http://maison.local:8123 »), sûr à écrire dans un en-tête ; "" si le réseau ne saurait pas la lire. */
    fun origin(address: String): String {
        val u = address.trim().toHttpUrlOrNull() ?: return ""
        // Un « ; » ou un saut de ligne glissé dans le nom ajouterait ses propres règles, ou un script, à la page.
        if (!SAFE_HOST.matches(u.host)) return ""
        return u.scheme + "://" + (if (':' in u.host) "[${u.host}]" else u.host) + (if (u.port != HttpUrl.defaultPort(u.scheme)) ":${u.port}" else "")
    }
    private val SAFE_HOST = Regex("[A-Za-z0-9.:_-]+")

    /** Noms qu'on ne peut pas acheter sur Internet : adresse en chiffres, nom sans point, ou fin réservée aux réseaux privés. */
    private val LOCAL = Regex("^(?:\\[[0-9a-f:.]+]|\\d{1,3}(?:\\.\\d{1,3}){3}|[a-z0-9_-]+|[a-z0-9._-]+\\.(?:local|lan|home|home\\.arpa|internal|localdomain))\\.?(?::\\d+)?$")

    /**
     * La page est-elle demandée par une adresse de la maison ([header] : l'en-tête « Host ») ? Un site Internet peut faire pointer son
     * propre nom vers la tablette : le navigateur le laisse alors lire et changer les réglages. Le nom de Home Assistant ([ha]) compte aussi.
     */
    fun localHost(header: String?, ha: String = ""): Boolean {
        val h = header.orEmpty().trim().lowercase(Locale.ROOT)
        return h.isEmpty() || LOCAL.matches(h) || host(h)?.let { it == host(ha) } == true
    }

    /**
     * Le secret enregistré ([saved]) partirait-il vers une autre machine ? Oui si l'adresse [from] devient [to] sans que le
     * secret soit saisi de nouveau ([given]). Changer de port, ou passer de http à https, n'y change rien ; de https à http, si : le
     * secret voyagerait en clair sur le Wi-Fi.
     */
    fun moves(from: String, to: String, saved: Boolean, given: Boolean): Boolean {
        if (!saved || given || to.isBlank() || to.trim().trimEnd('/') == from.trim().trimEnd('/')) return false
        if (from.trim().startsWith("https://", true) && !to.trim().startsWith("https://", true)) return true
        return host(to).let { it == null || it != host(from) }
    }

    /**
     * Un chemin de Home Assistant bâti avec un nom venu d'ailleurs (image d'une notification, calendrier choisi sur la page) reste-t-il
     * où on le croit ? « camera.x/../../autre » ferait lire à la tablette, avec son jeton, n'importe quelle adresse de Home Assistant.
     * Aucun caractère invisible non plus : le lecteur d'adresses retire tabulations et sauts de ligne avant de chercher les « .. », et
     * « .<tab>. » en devenait un pour lui sans en être un pour nous.
     */
    fun plainPath(path: String): Boolean {
        if (!path.startsWith("/") || path.startsWith("//") || '\\' in path || path.any { it < ' ' || it == '\u007f' }) return false
        return path.substringBefore('?').substringBefore('#').split('/').none { seg -> seg.replace("%2e", ".", ignoreCase = true).let { it == "." || it == ".." } }
    }

    /**
     * Adresse de la maison ou de la tablette elle-même (réseau privé, boucle locale, lien local), jamais celle d'un site Internet. Un
     * flux de nouvelles ne doit pas pouvoir faire appeler le routeur ou Home Assistant en les donnant comme image.
     */
    fun privateAddress(a: java.net.InetAddress): Boolean {
        if (a.isAnyLocalAddress || a.isLoopbackAddress || a.isLinkLocalAddress || a.isSiteLocalAddress || a.isMulticastAddress) return true
        val b = a.address
        // 100.64.0.0/10 (réseau partagé d'un fournisseur ou d'un VPN) et fc00::/7 (adresses privées en IPv6).
        return if (b.size == 4) (b[0].toInt() and 0xFF) == 100 && (b[1].toInt() and 0xC0) == 0x40 else (b[0].toInt() and 0xFE) == 0xFC
    }

    private val SECRET_NAME = Regex("token|password|secret|entity_picture|api_?key", RegexOption.IGNORE_CASE)

    /**
     * L'attribut [name] d'une entité est-il un long texte à lire (« Ce matin »), qu'on peut montrer dans la page ? Jamais le jeton
     * d'une caméra (« access_token », ou l'adresse de son image) : avec lui, n'importe qui sur le Wi-Fi regarderait la caméra.
     */
    fun readableText(name: String, value: String): Boolean =
        value.length >= 40 && !SECRET_NAME.containsMatchIn(name) && "token=" !in value && value.trim().any { it.isWhitespace() }

    /** La demande [req] de la page ferait-elle partir un secret de [cfg] ailleurs ? */
    fun leaks(cfg: ConfigStore, req: JSONObject): Boolean {
        fun check(address: String, secret: String, from: String, to: String = req.str(address)) =
            req.has(address) && moves(from, to, cfg.hasSecret(secret), req.str(secret).isNotBlank())
        return check("url", "token", cfg.url, scheme(req.str("url"))) || check("mqttHost", "mqttPass", cfg.mqttHost) || check("immichUrl", "immichKey", cfg.immichUrl, scheme(req.str("immichUrl"))) ||
            // Sans adresse à lui, Music Assistant suit Home Assistant : vider l'adresse, c'est aussi la changer.
            check("musicUrl", "musicToken", Music.serverUrl(cfg.musicUrl, cfg.url), Music.serverUrl(scheme(req.str("musicUrl")), cfg.url))
    }

    /**
     * Notification envoyée à la page web, sans ce qu'un inconnu ne doit pas y mettre : jamais de fichier de la tablette et, sans code PIN
     * ([known] faux), pas de boutons, qui lancent une action de la maison (déverrouiller la porte). Ceux de Home Assistant arrivent par MQTT.
     */
    fun notice(message: String, known: Boolean): String {
        val o = try { JSONObject(message.trim()) } catch (_: JSONException) { return message }
        o.remove("imageFile")
        if (!known) o.remove("actions")
        return o.toString()
    }

    /**
     * Code PIN à enregistrer quand la page envoie [typed] ("" : plus de code), ou null s'il est refusé : avec moins de quatre chiffres, il
     * se devine en quelques minutes. Un code plus court déjà en place ([current]) continue de servir.
     */
    fun newPin(typed: String, current: String): String? {
        val code = typed.filter { it.isDigit() }.take(12)
        return code.takeIf { typed.isBlank() || it.length >= 4 || (it.isNotEmpty() && it == current) }
    }
}

/**
 * Essais du code PIN, comptés par appareil : un inconnu ne peut pas fermer la page aux autres. Après cinq erreurs il faut attendre une
 * minute, puis le double à chaque fois (une heure au plus) : sinon, les dix mille codes de quatre chiffres y passaient en un jour et demi.
 * Les erreurs de tout le monde comptent aussi ensemble, contre qui changerait d'adresse ; un appareil déjà entré n'attend pas pour elles.
 */
class PinTries {
    private class Count { var wrong = 0; var locks = 0; var until = 0L; var last = 0L; var known = false }

    private val devices = object : LinkedHashMap<String, Count>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Count>?): Boolean = size > 50
    }
    private val everyone = Count()

    /** Un essai de l'appareil [who] : 0 si le code est bon, [WRONG] s'il est faux, sinon le temps qu'il reste à attendre (l'essai ne compte pas). */
    @Synchronized fun attempt(who: String, good: Boolean, now: Long): Long {
        val c = devices.getOrPut(who) { Count() }
        val wait = maxOf(c.until, if (c.known) 0L else everyone.until) - now
        if (wait > 0) return wait
        if (good) { c.wrong = 0; c.locks = 0; c.known = true; return 0L }
        miss(c, 5, now)
        if (!c.known) miss(everyone, 30, now)
        return WRONG
    }

    private fun miss(c: Count, max: Int, now: Long) {
        if (now - c.last > 24 * 3_600_000L) { c.wrong = 0; c.locks = 0 }
        c.last = now
        if (++c.wrong < max) return
        c.wrong = 0
        c.until = now + minOf(60_000L shl minOf(c.locks, 6), 3_600_000L)
        c.locks++
    }

    companion object { const val WRONG = -1L }
}
