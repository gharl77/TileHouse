package com.homepanel.kiosk

import org.json.JSONObject

/**
 * Ce que la page web peut faire des jetons et des mots de passe gardés par la tablette. Sans code PIN, toute personne sur le
 * Wi-Fi peut ouvrir cette page : elle ne doit pouvoir ni les télécharger, ni les faire envoyer ailleurs.
 */
object Guard {
    /** Une adresse écrite simplement : la machine, peut-être un port, peut-être un chemin. */
    private val PLAIN = Regex("^(?:https?://)?(\\[[0-9a-f:.]+]|[a-z0-9._-]+)(?::\\d{1,5})?(?:/.*)?$")

    /**
     * Machine d'une adresse, en minuscules (« http://192.168.1.10:8123/x » → « 192.168.1.10 ») ; "" si elle est vide, null si elle
     * n'est pas écrite simplement : « http://ailleurs\\@192.168.1.10 » montre une machine à l'œil et une autre au réseau.
     */
    fun host(address: String): String? {
        val a = address.trim().lowercase(java.util.Locale.ROOT)
        return if (a.isEmpty()) "" else PLAIN.matchEntire(a)?.groupValues?.get(1)
    }

    /**
     * Le secret enregistré ([saved]) partirait-il vers une autre machine ? Oui si l'adresse [from] devient [to] sans que le
     * secret soit saisi de nouveau ([given]). Changer de port, ou passer de http à https, n'y change rien.
     */
    fun moves(from: String, to: String, saved: Boolean, given: Boolean): Boolean {
        if (!saved || given || to.isBlank() || to.trim().trimEnd('/') == from.trim().trimEnd('/')) return false
        return host(to).let { it == null || it != host(from) }
    }

    /** La demande [req] de la page ferait-elle partir un secret de [cfg] ailleurs ? */
    fun leaks(cfg: ConfigStore, req: JSONObject): Boolean {
        fun check(address: String, secret: String, from: String, to: String = req.str(address)) =
            req.has(address) && moves(from, to, cfg.hasSecret(secret), req.str(secret).isNotBlank())
        return check("url", "token", cfg.url) || check("mqttHost", "mqttPass", cfg.mqttHost) || check("immichUrl", "immichKey", cfg.immichUrl) ||
            // Sans adresse à lui, Music Assistant suit Home Assistant : vider l'adresse, c'est aussi la changer.
            check("musicUrl", "musicToken", Music.serverUrl(cfg.musicUrl, cfg.url), Music.serverUrl(req.str("musicUrl"), cfg.url))
    }
}
