package com.homepanel.kiosk

import android.os.Handler
import android.os.Looper
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.min

/** État d'un appareil que Home Assistant ne joint pas. */
fun isSilent(state: String) = state == "unknown" || state == "unavailable"

/** [changed] : moment du dernier changement d'état selon Home Assistant, en millisecondes ; 0 s'il est inconnu (mode démo). */
class EntityState(val id: String, var state: String, var attrs: JSONObject, var changed: Long = 0L) {
    val domain: String = id.substringBefore('.')
    /** L'appareil ne répond pas : son état est inconnu ou indisponible. */
    val silent: Boolean get() = isSilent(state)
    /** Dernier état connu d'un appareil qui ne répond plus (« unlocked »), "" tant qu'il répond ou si on ne l'a jamais su. */
    var known: String = ""
    val name: String get() = attrs.str("friendly_name").ifEmpty { id }
}

/**
 * Client WebSocket Home Assistant minimaliste.
 * Utilise `subscribe_entities` filtré : seules les entités affichées sont transmises,
 * sous forme compressée (diffs), ce qui limite fortement la mémoire et le CPU.
 * Toutes les méthodes publiques s'appellent depuis le thread principal.
 */
class HaClient {
    enum class Status { IDLE, CONNECTING, CONNECTED, AUTH_FAILED, DISCONNECTED }

    interface Listener {
        fun onHaStatus(status: Status) {}
        fun onHaEntities(ids: Set<String>) {}
    }

    private val main = Handler(Looper.getMainLooper())
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        // Un serveur figé accepte la connexion sans jamais répondre. Une fois le WebSocket ouvert, OkHttp lève cette limite lui-même.
        .readTimeout(20, TimeUnit.SECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    val states = HashMap<String, EntityState>()
    var status = Status.IDLE
        private set
    /** Version de Home Assistant annoncée à la connexion. */
    @Volatile var haVersion: String? = null
    /** Nom donné à la maison dans Home Assistant (titre de la couverture en bande dessinée). */
    @Volatile var locationName: String? = null
        private set
    var lastError: String? = null
        private set

    private val listeners = ArrayList<Listener>()
    private var url = ""
    private var token = ""
    private var ws: WebSocket? = null
    private var gen = 0
    private var msgId = 1
    private val callbacks = HashMap<Int, (JSONObject) -> Unit>()
    private var entityIds: Set<String> = emptySet()
    /** Abonnement aux états des entités [ids] ; [first] : son premier envoi, leur état complet, n'est pas encore arrivé. */
    private class Subscription(val ids: List<String>) { var first = true }
    /** Abonnements en cours, par identifiant de message : un seul d'habitude, plusieurs quand une liste a dû être coupée (voir [follow]). */
    private val subs = HashMap<Int, Subscription>()
    private val retrySubscribe = Runnable { if (status == Status.CONNECTED && !demo) subscribe() }
    private var retryDelay = 2000L
    private var stopped = true
    private val reconnectRunnable = Runnable { connect() }

    fun addListener(l: Listener) { if (l !in listeners) listeners.add(l) }
    fun removeListener(l: Listener) { listeners.remove(l) }

    /** Mode démo : maison fictive, aucune connexion réseau. */
    var demo = false
        private set

    fun configureDemo() {
        disconnect()
        stopped = true
        demo = true
        url = ""; token = ""
        lastError = null
        states.clear()
        for (e in Demo.states()) states[e.id] = e
        setStatus(Status.CONNECTED)
        notifyEntities(states.keys.toSet())
    }

    /** Les états connus sont-ils à jour ? Non si la connexion est perdue : ce sont alors les derniers reçus. */
    val reachable: Boolean get() = demo || status == Status.CONNECTED

    fun notifyEntities(ids: Set<String>) { if (ids.isNotEmpty()) for (l in listeners.toList()) l.onHaEntities(ids) }

    fun configure(url: String, token: String) {
        if (demo) { demo = false; status = Status.IDLE }
        this.url = Guard.scheme(url).trimEnd('/')
        this.token = token.trim()
        stopped = false
        disconnect()
        states.clear()
        retryDelay = 2000
        connect()
    }

    /** Relance immédiatement une connexion perdue (ex. au retour au premier plan). */
    fun ensureConnected() {
        if (!stopped && status == Status.DISCONNECTED) {
            main.removeCallbacks(reconnectRunnable)
            connect()
        }
    }

    private var requestedIds: Set<String> = emptySet()
    private var extraIds: Set<String> = emptySet()

    /** Entités affichées par l'écran courant. */
    fun setEntities(ids: Set<String>) { requestedIds = HashSet(ids); resubscribe() }

    /** Entités suivies en permanence en plus de l'écran (ex. détecteurs de personne des caméras). */
    fun setExtraEntities(ids: Set<String>) { extraIds = HashSet(ids); resubscribe() }

    /** Entités de la couverture en bande dessinée : personnes dont on prend la photo et piles de leurs téléphones. */
    fun setCoverEntities(ids: Set<String>) { if (ids != coverIds) { coverIds = HashSet(ids); resubscribe() } }
    private var coverIds: Set<String> = emptySet()

    private fun resubscribe() {
        // Un identifiant mal écrit dans un réglage (« laveuse ») ferait refuser toute la liste, détecteurs de fumée compris : on l'écarte.
        val all = (requestedIds + extraIds + coverIds).filterTo(HashSet()) { EntityId.valid(it) }
        if (all == entityIds) return
        entityIds = all
        if (status == Status.CONNECTED && !demo) subscribe()
    }

    fun callService(domain: String, service: String, entityId: String, data: JSONObject? = null) {
        if (demo) {
            main.post { Demo.apply(states, domain, service, entityId, data)?.let { notifyEntities(setOf(it)) } }
            return
        }
        val msg = JSONObject()
            .put("type", "call_service")
            .put("domain", domain)
            .put("service", service)
        if (entityId.isNotEmpty()) msg.put("target", JSONObject().put("entity_id", entityId))
        if (data != null) msg.put("service_data", data)
        send(msg, null)
    }

    /** Abonnements ponctuels (gabarits) : identifiant du message → suite à donner au premier événement. */
    private val eventCallbacks = HashMap<Int, (JSONObject?) -> Unit>()

    /**
     * Fait calculer un gabarit par Home Assistant, une seule fois (l'abonnement est refermé dès la réponse).
     * [cb] reçoit le résultat en texte (du JSON si le gabarit rend une liste), ou null si c'est impossible.
     */
    fun renderTemplate(template: String, cb: (String?) -> Unit) {
        if (demo) { main.post { cb(Demo.template(template)) }; return }
        var id = -1
        var done = false
        var giveUp: Runnable? = null
        fun finish(text: String?) {
            if (done) return
            done = true
            eventCallbacks.remove(id)
            giveUp?.let { main.removeCallbacks(it) }
            cb(text)
        }
        id = send(JSONObject().put("type", "render_template").put("template", template)) { res ->
            if (!res.optBoolean("success", false)) finish(null)
        }
        if (id <= 0 || done) return
        eventCallbacks[id] = { ev ->
            if (ev != null) unsubscribe(id)
            finish(ev?.opt("result")?.toString())
        }
        // Un gabarit qui échoue pendant son calcul n'envoie jamais d'événement : sans limite, l'attente (et l'écran qu'elle retient)
        // restait en mémoire. Tant que rien n'a répondu, la connexion est la même : sa coupure répond à toutes les attentes.
        giveUp = Runnable { if (!done) { unsubscribe(id); finish(null) } }.also { main.postDelayed(it, 30_000) }
    }

    fun request(type: String, cb: (JSONObject) -> Unit) = send(JSONObject().put("type", type), cb)
    fun request(msg: JSONObject, cb: (JSONObject) -> Unit) = send(msg, cb)

    // ---------------------------------------------------------------- interne

    private fun wsUrl(): String {
        var u = url
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "http://$u"
        return u.replaceFirst("http", "ws") + "/api/websocket"
    }

    private fun setStatus(s: Status) {
        if (s == status) return
        status = s
        for (l in listeners.toList()) l.onHaStatus(s)
    }

    private fun connect() {
        main.removeCallbacks(reconnectRunnable)
        if (url.isEmpty() || token.isEmpty()) { setStatus(Status.IDLE); return }
        val myGen = ++gen
        setStatus(Status.CONNECTING)
        val req = try {
            Request.Builder().url(wsUrl()).build()
        } catch (e: IllegalArgumentException) {
            lastError = tr("Adresse invalide")
            setStatus(Status.DISCONNECTED)
            return
        }
        ws = http.newWebSocket(req, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                // Le décodage JSON se fait hors du thread principal. Les grosses réponses
                // (liste de toutes les entités) sont lues au fil de l'eau et allégées.
                val msg = try {
                    // La réponse d'un service (bibliothèque de Music Assistant) est gardée entière, même longue.
                    if (text.length > 50_000 && text.indexOf("\"type\":\"result\"").let { it in 0..120 } && text.indexOf("\"response\":").let { it !in 0..400 }) CompactJson.parse(text)
                    else JSONObject(text)
                } catch (_: Throwable) { return } // mémoire insuffisante comprise : ce message est perdu, pas l'application
                main.post { if (myGen == gen) handle(webSocket, msg) }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                main.post { if (myGen == gen) { lastError = t.message ?: t.javaClass.simpleName; onSocketClosed() } }
            }

            /** Home Assistant s'arrête et le dit. OkHttp attend notre réponse pour fermer : sans elle, on se croyait connecté 25 à 50 s de plus. */
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                main.post { if (myGen == gen) onSocketClosed() }
            }
        })
        // Connexion acceptée mais jamais établie (serveur figé, puis relancé) : rien d'autre ne relancerait la tablette.
        main.postDelayed({
            if (myGen == gen && status == Status.CONNECTING) {
                gen++ // ignore la fermeture qui suit
                try { ws?.close(1000, null) } catch (_: Exception) {}
                lastError = tr("Home Assistant ne répond pas")
                onSocketClosed()
            }
        }, 45_000)
    }

    private fun handle(sock: WebSocket, msg: JSONObject) {
        when (msg.optString("type")) {
            "auth_required" -> sock.send(JSONObject().put("type", "auth").put("access_token", token).toString())
            "auth_ok" -> {
                haVersion = msg.optString("ha_version").ifEmpty { null }
                retryDelay = 2000
                lastError = null
                msgId = 1
                subs.clear()
                setStatus(Status.CONNECTED)
                subscribe()
                request("get_config") { r -> r.optJSONObject("result")?.optString("location_name")?.trim()?.takeIf { it.isNotEmpty() }?.let { locationName = it } }
            }
            "auth_invalid" -> {
                lastError = tr("Jeton refusé")
                gen++ // ignore la fermeture qui suit
                sock.close(1000, null)
                ws = null
                failPending()
                setStatus(Status.AUTH_FAILED)
            }
            "result" -> callbacks.remove(msg.optInt("id"))?.invoke(msg)
            "event" -> {
                val sub = subs[msg.optInt("id")]
                if (sub != null) msg.optJSONObject("event")?.let { applyEntities(it, sub) }
                else eventCallbacks[msg.optInt("id")]?.invoke(msg.optJSONObject("event") ?: JSONObject())
            }
        }
    }

    private fun onSocketClosed() {
        ws = null
        subs.clear()
        failPending()
        setStatus(Status.DISCONNECTED)
        if (!stopped) {
            main.postDelayed(reconnectRunnable, retryDelay)
            retryDelay = min(retryDelay * 2, 30_000L)
        }
    }

    private fun disconnect() {
        gen++
        main.removeCallbacks(reconnectRunnable)
        // Fermeture propre (trame de fermeture), pas cancel() : couper la connexion pendant qu'OkHttp écrit
        // dessus pouvait faire planter son fil d'écriture, et l'app avec lui. Les rappels de cette ancienne
        // connexion sont ignorés (gen a changé) ; sans réponse du serveur, OkHttp la ferme lui-même après 60 s.
        try { ws?.close(1000, null) } catch (_: Exception) {}
        ws = null
        subs.clear()
        failPending()
    }

    private fun failPending() {
        // Les gabarits en attente n'auront pas de réponse sur cette connexion.
        if (eventCallbacks.isNotEmpty()) { val evs = eventCallbacks.values.toList(); eventCallbacks.clear(); for (cb in evs) cb(null) }
        if (callbacks.isEmpty()) return
        val err = JSONObject().put("success", false)
            .put("error", JSONObject().put("message", tr("Connexion perdue")))
        val cbs = callbacks.values.toList()
        callbacks.clear()
        for (cb in cbs) cb(err)
    }

    private fun send(msg: JSONObject, cb: ((JSONObject) -> Unit)?): Int {
        if (demo) {
            if (cb != null) main.post { cb(Demo.respond(states, msg)) }
            return 0
        }
        val sock = ws
        if (sock == null || status != Status.CONNECTED) {
            cb?.invoke(JSONObject().put("success", false)
                .put("error", JSONObject().put("message", tr("Non connecté à Home Assistant"))))
            return -1
        }
        val id = msgId++
        msg.put("id", id)
        if (cb != null) callbacks[id] = cb
        if (!sock.send(msg.toString())) {
            callbacks.remove(id)
            cb?.invoke(JSONObject().put("success", false).put("error", JSONObject().put("message", tr("Envoi impossible"))))
        }
        return id
    }

    private fun unsubscribe(id: Int) { send(JSONObject().put("type", "unsubscribe_events").put("subscription", id), null) }

    private fun subscribe() {
        main.removeCallbacks(retrySubscribe)
        lastError = null
        val old = subs.keys.toList()
        subs.clear()
        for (id in old) unsubscribe(id)
        states.keys.retainAll(entityIds)
        follow(entityIds.toList())
    }

    /**
     * Suit l'état des entités [ids]. Home Assistant accepte ou refuse la liste entière : pour un seul identifiant qui ne lui plaît
     * pas, plus aucun état n'arrivait (tuiles figées, détecteurs de fumée sourds) et rien ne le disait. Une liste refusée est donc
     * coupée en deux, jusqu'à isoler l'identifiant fautif : tous les autres restent suivis.
     */
    private fun follow(ids: List<String>) {
        if (ids.isEmpty()) return
        var id = -1
        id = send(JSONObject().put("type", "subscribe_entities").put("entity_ids", JSONArray(ids))) { res ->
            // Déjà remplacé par un autre abonnement, ou connexion perdue : ce refus ne concerne plus personne.
            if (!res.optBoolean("success", false) && subs.remove(id) != null) {
                val err = res.optJSONObject("error")
                if (err?.optString("code") != "invalid_format") {
                    // Rien à voir avec la liste (Home Assistant démarre…) : la couper n'y changerait rien, on la redemande un peu plus tard.
                    lastError = err?.optString("message").orEmpty().ifEmpty { tr("Réponse inattendue de Home Assistant") }
                    main.removeCallbacks(retrySubscribe)
                    main.postDelayed(retrySubscribe, 30_000)
                } else if (ids.size > 1) {
                    follow(ids.subList(0, ids.size / 2))
                    follow(ids.subList(ids.size / 2, ids.size))
                } else lastError = tr("Entité refusée par Home Assistant") + I18n.colon + ids[0]
                android.util.Log.w("TileHouse", "abonnement refusé (${ids.size} entités) : $err")
            }
        }
        if (id > 0) subs[id] = Subscription(ids)
    }

    companion object {
        /**
         * Entités de [asked] que Home Assistant ne connaît plus : absentes de [sent], le premier envoi d'un abonnement, qui est complet.
         * Elles gardaient leur dernier état (« Verrouillée ») comme s'il était à jour ; elles deviennent injoignables. On ne les
         * retire pas : le retrait d'un détecteur arrêterait son alarme en cours.
         */
        internal fun markMissing(states: MutableMap<String, EntityState>, asked: List<String>, sent: JSONObject, now: Long): List<String> {
            val gone = asked.filter { !sent.has(it) && states[it]?.silent == false }
            for (id in gone) states[id]?.let { old -> states[id] = EntityState(id, "unavailable", old.attrs, now).also { it.known = old.state } }
            return gone
        }
    }

    /** Applique le format compressé de subscribe_entities : a = ajouts, c = changements, r = retraits. */
    private fun applyEntities(ev: JSONObject, sub: Subscription) {
        val changed = HashSet<String>()
        if (sub.first) {
            sub.first = false
            ev.optJSONObject("a")?.let { changed.addAll(markMissing(states, sub.ids, it, System.currentTimeMillis())) }
        }
        ev.optJSONObject("a")?.let { a ->
            for (k in a.keys()) {
                val o = a.optJSONObject(k) ?: continue
                val old = states[k]
                states[k] = EntityState(k, o.optString("s"), o.optJSONObject("a") ?: JSONObject(), (o.optDouble("lc", 0.0) * 1000).toLong())
                    .also { n -> if (n.silent && old != null) n.known = if (old.silent) old.known else old.state }
                changed.add(k)
            }
        }
        ev.optJSONObject("c")?.let { c ->
            for (k in c.keys()) {
                val e = states[k] ?: continue
                val d = c.optJSONObject(k) ?: continue
                d.optJSONObject("+")?.let { plus ->
                    if (plus.has("s")) { val ns = plus.optString("s"); e.known = if (!isSilent(ns)) "" else if (e.silent) e.known else e.state; e.state = ns; e.changed = if (plus.has("lc")) (plus.optDouble("lc", 0.0) * 1000).toLong() else System.currentTimeMillis() }
                    plus.optJSONObject("a")?.let { na -> for (ak in na.keys()) e.attrs.put(ak, na.get(ak)) }
                }
                d.optJSONObject("-")?.optJSONArray("a")?.let { arr ->
                    for (i in 0 until arr.length()) e.attrs.remove(arr.optString(i))
                }
                changed.add(k)
            }
        }
        ev.optJSONArray("r")?.let { r ->
            for (i in 0 until r.length()) {
                val id = r.optString(i)
                states.remove(id)
                changed.add(id)
            }
        }
        if (changed.isNotEmpty()) for (l in listeners.toList()) l.onHaEntities(changed)
    }
}
