package com.homepanel.kiosk

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.Executors
import kotlin.math.min

/**
 * Client MQTT 3.1.1 minimal (sans bibliothèque) : connexion avec identifiants et
 * « testament » (disponibilité), abonnement, publication QoS 0 (avec retain),
 * keep-alive et reconnexion automatique. Les rappels arrivent sur le thread principal.
 */
class MqttClient(private val listener: Listener) {
    interface Listener {
        fun onMqttConnected()
        fun onMqttDisconnected(error: String?)
        fun onMqttMessage(topic: String, payload: String)
    }

    companion object {
        private const val RETRY_MS = 2000L
        private const val MAX_PACKET = 1_000_000

        /**
         * Attente avant de se reconnecter, d'après la précédente et la durée de la connexion perdue. Elle ne redevient courte qu'après
         * une connexion qui a tenu : deux tablettes au même identifiant (configuration copiée) se chassaient toutes les deux secondes.
         */
        internal fun nextDelay(before: Long, lasted: Long): Long = if (lasted >= 120_000L) RETRY_MS else min(before * 2, 60_000L)

        /**
         * Reste d'un paquet, une fois son type lu ; null s'il est trop gros. On le saute alors, sans couper la connexion : un message
         * gardé par le broker serait revenu à chaque reconnexion, sans fin.
         */
        internal fun readBody(input: DataInputStream): ByteArray? {
            var mult = 1
            var len = 0
            var b: Int
            do {
                b = input.readUnsignedByte()
                len += (b and 0x7F) * mult
                mult *= 128
            } while (b and 0x80 != 0 && mult <= 128 * 128 * 128)
            if (len <= MAX_PACKET) return ByteArray(len).also { input.readFully(it) }
            while (len > 0) {
                val n = input.skipBytes(len)
                if (n > 0) len -= n else { input.readUnsignedByte(); len-- } // fin du flux : lève une exception
            }
            return null
        }
    }

    @Volatile var connected = false
        private set
    @Volatile var lastError: String? = null
        private set

    private val main = Handler(Looper.getMainLooper())
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "mqtt-write").apply { isDaemon = true } }
    /** Une connexion au broker : ce qu'on y écrit, ou ce qu'on en ferme, ne touche qu'elle. */
    private class Link(val socket: Socket, val out: OutputStream)
    @Volatile private var link: Link? = null
    @Volatile private var running = false
    @Volatile private var gen = 0
    private val lock = Any()

    private var host = ""
    private var port = 1883
    private var user = ""
    private var pass = ""
    private var clientId = ""
    private var willTopic = ""

    fun start(host: String, port: Int, user: String, pass: String, clientId: String, willTopic: String) {
        stop()
        this.host = host; this.port = port; this.user = user; this.pass = pass
        this.clientId = clientId; this.willTopic = willTopic
        running = true
        val myGen = synchronized(lock) { ++gen }
        Thread({ loop(myGen) }, "mqtt").apply { isDaemon = true; start() }
    }

    fun stop() {
        running = false
        synchronized(lock) {
            gen++
            connected = false
            link?.let { close(it.socket) }
            link = null
        }
    }

    /** Publication QoS 0 (ignorée si déconnecté). */
    fun publish(topic: String, payload: String, retain: Boolean = false) {
        if (!connected) return
        val body = ByteArrayOutputStream()
        writeString(body, topic)
        body.write(payload.toByteArray(Charsets.UTF_8))
        send(0x30 or (if (retain) 1 else 0), body.toByteArray())
    }

    fun subscribe(topic: String) {
        if (!connected) return
        val body = ByteArrayOutputStream()
        body.write(0); body.write(1) // identifiant de paquet
        writeString(body, topic)
        body.write(0) // QoS 0
        send(0x82, body.toByteArray())
    }

    // ------------------------------------------------------------ interne

    private fun close(s: Socket) { try { s.close() } catch (_: IOException) {} }

    /**
     * Fait [block] si la connexion [myGen] est encore la bonne. Adresse du broker corrigée : l'ancien fil, encore en train d'attendre
     * la mauvaise adresse, coupait la nouvelle connexion en échouant, ou prenait sa place.
     */
    private inline fun ifCurrent(myGen: Int, block: () -> Unit): Boolean = synchronized(lock) { if (myGen == gen) { block(); true } else false }

    private fun loop(myGen: Int) {
        var backoff = RETRY_MS
        while (running && myGen == gen) {
            var since = 0L // moment où le broker a accepté la connexion
            val err: String = try {
                session(myGen) { since = SystemClock.elapsedRealtime() }
                ""
            } catch (e: java.io.EOFException) {
                if (since > 0L) tr("connexion coupée par le broker") else tr("le broker a refusé la connexion (identifiants ?)")
            } catch (e: Exception) {
                e.message ?: e.javaClass.simpleName
            }
            if (!ifCurrent(myGen) { connected = false; link = null; if (err.isNotEmpty()) lastError = err }) return
            main.post { if (myGen == gen) listener.onMqttDisconnected(lastError) }
            if (!running) return
            backoff = nextDelay(backoff, if (since > 0L) SystemClock.elapsedRealtime() - since else 0L)
            try { Thread.sleep(backoff) } catch (_: InterruptedException) { return }
        }
    }

    private fun session(myGen: Int, onAccepted: () -> Unit) {
        val s = Socket()
        try { talk(s, myGen, onAccepted) } finally { close(s) }
    }

    private fun talk(s: Socket, myGen: Int, onAccepted: () -> Unit) {
        s.connect(InetSocketAddress(host, port), 10_000)
        s.soTimeout = 20_000
        s.tcpNoDelay = true
        val l = Link(s, BufferedOutputStream(s.getOutputStream()))
        if (!ifCurrent(myGen) { link = l }) return
        val input = DataInputStream(BufferedInputStream(s.getInputStream()))

        // CONNECT
        val body = ByteArrayOutputStream()
        writeString(body, "MQTT")
        body.write(4) // MQTT 3.1.1
        var flags = 0x02 or 0x04 or 0x20 // session propre, testament, testament retenu
        if (user.isNotEmpty()) flags = flags or 0x80
        // MQTT 3.1.1 : un mot de passe n'est permis qu'avec un nom d'utilisateur.
        if (pass.isNotEmpty() && user.isNotEmpty()) flags = flags or 0x40
        body.write(flags)
        body.write(0); body.write(30) // keep-alive 30 s
        writeString(body, clientId)
        writeString(body, willTopic)
        writeString(body, "offline")
        if (user.isNotEmpty()) writeString(body, user)
        if (pass.isNotEmpty() && user.isNotEmpty()) writeString(body, pass)
        writeNow(l, 0x10, body.toByteArray())

        val type = input.readUnsignedByte()
        val ack = readBody(input)
        if (type and 0xF0 != 0x20 || ack == null || ack.size < 2) throw IOException(tr("réponse inattendue du broker"))
        when (ack[1].toInt()) {
            0 -> {}
            4 -> throw IOException(tr("identifiant ou mot de passe refusé"))
            5 -> throw IOException(tr("accès non autorisé"))
            else -> throw IOException(tr("connexion refusée") + " (code ${ack[1]})")
        }
        if (!ifCurrent(myGen) { connected = true; lastError = null }) return
        onAccepted()
        main.post { if (myGen == gen) listener.onMqttConnected() }

        var idle = 0
        while (running && myGen == gen) {
            // Seul le silence entre deux messages est normal. Une coupure au milieu d'un message ferme la connexion : la suite
            // serait lue de travers.
            val t = try { input.readUnsignedByte() } catch (e: SocketTimeoutException) {
                if (++idle >= 3) throw IOException(tr("le broker ne répond plus"))
                send(0xC0, ByteArray(0)) // PINGREQ
                continue
            }
            idle = 0
            val data = readBody(input)
            if (data != null && t and 0xF0 == 0x30) handlePublish(t, data, myGen)
        }
    }

    private fun handlePublish(header: Int, data: ByteArray, myGen: Int) {
        val tl = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
        val topic = String(data, 2, tl, Charsets.UTF_8)
        var pos = 2 + tl
        val qos = (header shr 1) and 3
        if (qos > 0) {
            val idHi = data[pos]; val idLo = data[pos + 1]
            pos += 2
            if (qos == 1) send(0x40, byteArrayOf(idHi, idLo)) // PUBACK
        }
        // Commande gardée par le broker (« retain ») : il la redonne à chaque connexion. Le même message réapparaissait plein écran
        // à chaque coupure du Wi-Fi. Une commande qui vient d'être envoyée n'a pas cette marque.
        if (header and 1 != 0) return
        val payload = String(data, pos, data.size - pos, Charsets.UTF_8)
        main.post { if (myGen == gen) listener.onMqttMessage(topic, payload) }
    }

    private fun send(type: Int, body: ByteArray) {
        val l = link ?: return
        writer.execute { try { writeNow(l, type, body) } catch (_: IOException) { close(l.socket) } }
    }

    private fun writeNow(l: Link, type: Int, body: ByteArray) {
        val o = l.out
        synchronized(l) {
            o.write(type)
            var len = body.size
            do {
                var b = len % 128
                len /= 128
                if (len > 0) b = b or 0x80
                o.write(b)
            } while (len > 0)
            o.write(body)
            o.flush()
        }
    }

    private fun writeString(o: ByteArrayOutputStream, s: String) {
        val b = s.toByteArray(Charsets.UTF_8)
        o.write(b.size shr 8); o.write(b.size and 0xFF)
        o.write(b)
    }
}
