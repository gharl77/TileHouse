package com.homepanel.kiosk

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Flux de nouvelles (RSS 2.0, RSS 1.0/RDF ou Atom) lus directement par la tablette à partir d'un lien XML.
 * Titre, résumé (texte sans HTML), date et image (enclosure, media:content, media:thumbnail ou 1re image du résumé).
 * Les flux sont gardés en mémoire 20 min ; les images, réduites, dans un petit cache.
 */
object Feeds {
    class Item(val title: String, val summary: String, val date: Long, val image: String?)
    /** [home] : l'adresse du flux a répondu depuis la maison (lecteur de nouvelles local), et non depuis Internet. */
    class Feed(val items: List<Item>, val error: String?, val at: Long, val home: Boolean = false)

    private val main = Handler(Looper.getMainLooper())
    /**
     * Les derniers flux lus, les moins récemment consultés d'abord. Leur nombre est borné : la page web peut en essayer autant qu'elle
     * veut, et chacun restait en mémoire jusqu'à l'arrêt de l'app.
     */
    private val cache = object : LinkedHashMap<String, Feed>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Feed>?): Boolean = size > MAX_FEEDS
    }
    /** Images que les flux de la maison montrent de leur propre machine (adresse de l'image → machine) : voir [homeImages]. */
    @Volatile private var imagesAtHome: Map<String, String> = emptyMap()
    private val loading = HashSet<String>()
    private val waiting = HashMap<String, MutableList<(Feed) -> Unit>>()
    private val base by lazy {
        App.instance.ha.http.newBuilder().readTimeout(20, TimeUnit.SECONDS).pingInterval(0, TimeUnit.SECONDS).build()
    }
    /** Pour les flux : leurs redirections sont surveillées ([Origin]). */
    private val http by lazy { followed(base) }
    /**
     * Pour les images. Un flux venu d'Internet pouvait donner comme image une adresse de la maison (le routeur, Home Assistant…) et la
     * faire appeler par la tablette. Vérifié sur la connexion elle-même, donc aussi après une redirection.
     */
    private val imageHttp by lazy { guarded(base, ::homeOf) }

    /**
     * Une lecture de flux et les machines qu'elle joint, l'une après l'autre. La première est l'adresse écrite par le propriétaire, où
     * qu'elle soit : un lecteur de nouvelles peut être à la maison. Les suivantes sont des redirections : un flux d'Internet ne peut pas
     * s'en servir pour faire appeler le routeur ou un autre appareil de la maison.
     */
    internal class Origin {
        @Volatile private var first = true
        /** L'adresse du flux a répondu depuis la maison. */
        @Volatile var home = false
            private set
        /** Une machine a été jointe : [home] est connu. */
        val reached get() = !first
        /** La machine jointe ([atHome] : à la maison) peut-elle recevoir la demande ? */
        @Synchronized fun mayReach(atHome: Boolean): Boolean {
            if (first) { first = false; home = atHome; return true }
            return home || !atHome
        }
    }

    /** [client], pour lire un flux : chaque machine jointe passe par [Origin.mayReach], vérifié sur la connexion elle-même. */
    internal fun followed(client: okhttp3.OkHttpClient): okhttp3.OkHttpClient = client.newBuilder().addNetworkInterceptor { chain ->
        // La connexion est ouverte, rien n'est encore envoyé : on voit l'adresse réellement jointe, quel que soit le nom donné.
        val to = chain.connection()?.socket()?.inetAddress
        val origin = chain.request().tag(Origin::class.java)
        if (to != null && origin != null && !origin.mayReach(Guard.privateAddress(to))) throw java.io.IOException("local address refused")
        chain.proceed(chain.request())
    }.build()

    /** [client], qui n'appelle plus les adresses de la maison ; [hosts] : les machines permises à la demande, relues à chaque fois. */
    internal fun guarded(client: okhttp3.OkHttpClient, hosts: (Request) -> Set<String>): okhttp3.OkHttpClient = client.newBuilder().addNetworkInterceptor { chain ->
        // La connexion est ouverte, rien n'est encore envoyé : on voit l'adresse réellement jointe, quel que soit le nom donné.
        val to = chain.connection()?.socket()?.inetAddress
        if (to != null && !mayFetch(to, chain.request().url.host, hosts(chain.request()))) throw java.io.IOException("local address refused")
        chain.proceed(chain.request())
    }.build()

    /** L'image servie par [address] (machine [host]) peut-elle être demandée ? Oui sur Internet, et sur une machine permise ([hosts]). */
    internal fun mayFetch(address: java.net.InetAddress, host: String, hosts: Set<String>): Boolean =
        !Guard.privateAddress(address) || host.lowercase(Locale.ROOT) in hosts

    /** Machine de la maison que la demande d'une image peut joindre : celle du flux qui la montre. Elle suit la demande dans ses redirections. */
    internal class Home(val host: String)
    internal fun homeOf(r: Request): Set<String> = setOfNotNull(r.tag(Home::class.java)?.host)

    /** Demande de l'image [url] ; [home] : ce que les flux de la maison montrent de leur propre machine ([homeImages]). */
    internal fun imageRequest(url: String, home: Map<String, String>): Request.Builder = Request.Builder().url(url).tag(Home::class.java, home[url]?.let { Home(it) })

    /**
     * Les images que la tablette peut demander à une adresse de la maison : celles qu'un flux de la maison ([Feed.home]) montre de sa
     * propre machine. C'est l'adresse jointe qui décide, pas le nom : un flux d'Internet dont le nom désignerait soudain une adresse de
     * la maison n'y gagne rien, et il ne peut pas non plus viser la machine d'un autre flux.
     */
    internal fun homeImages(feeds: Map<String, Feed>): Map<String, String> {
        val out = HashMap<String, String>()
        for ((url, feed) in feeds) {
            val host = url.toHttpUrlOrNull()?.host?.takeIf { feed.home } ?: continue
            for (i in feed.items) i.image?.let { if (it.toHttpUrlOrNull()?.host == host) out[it] = host }
        }
        return out
    }

    private const val TTL = 20 * 60_000L
    private const val MAX_FEEDS = 24
    /** Nouvelles gardées par flux : on en montre une dizaine. */
    internal const val MAX_ITEMS = 100
    private const val MAX_FEED = 3 * 1024 * 1024
    private const val MAX_IMAGE = 6 * 1024 * 1024
    /** Adresse d'une image : au-delà, ce n'en est pas une, et cent par flux rempliraient la mémoire. */
    private const val MAX_ADDRESS = 2_000

    /** Lit au plus [max] octets : un lien qui renvoie un fichier énorme ne doit pas remplir la mémoire. */
    private fun limited(input: java.io.InputStream, max: Int): java.io.InputStream {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > max) throw java.io.IOException("too large")
        }
        return java.io.ByteArrayInputStream(out.toByteArray())
    }

    /** Dernière version connue (peut être vieille ou null). */
    fun cached(url: String): Feed? = cache[url]

    /** Charge le flux (depuis le cache s'il est récent, sauf [force]). [cb] est appelé sur le fil principal. */
    fun load(url: String, force: Boolean = false, cb: (Feed) -> Unit) {
        val c = cache[url]
        if (!force && c != null && System.currentTimeMillis() - c.at < TTL) { cb(c); return }
        if (url.startsWith("demo:")) { val f = Feed(demoItems(), null, System.currentTimeMillis()); cache[url] = f; cb(f); return }
        waiting.getOrPut(url) { ArrayList() }.add(cb)
        if (!loading.add(url)) return
        val origin = Origin()
        val req = try {
            Request.Builder().url(url).tag(Origin::class.java, origin).header("User-Agent", "TileHouse/" + App.instance.updater.installed)
                .header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*").build()
        } catch (_: Exception) { null }
        if (req == null) { finish(url, Feed(emptyList(), tr("Lien invalide"), System.currentTimeMillis())); return }
        // Dernières nouvelles connues, lues ici (fil principal) : un flux en panne garde ses nouvelles.
        val old = c?.items ?: emptyList()
        // De la maison ou d'Internet : su dès la première machine jointe ; si la panne arrive avant elle, comme la dernière fois.
        fun home() = if (origin.reached) origin.home else c?.home == true
        http.newCall(req).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                main.post { finish(url, Feed(old, e.message ?: tr("réseau"), System.currentTimeMillis(), home())) }
            }
            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                val feed = response.use { r ->
                    if (!r.isSuccessful) Feed(old, "HTTP ${r.code}", System.currentTimeMillis(), home())
                    else try {
                        val items = parse(limited(r.body!!.byteStream(), MAX_FEED))
                        Feed(items, if (items.isEmpty()) tr("Aucune nouvelle dans ce flux") else null, System.currentTimeMillis(), home())
                    } catch (_: Throwable) { // mémoire insuffisante comprise
                        Feed(old, tr("Ce lien n'est pas un flux RSS ou Atom"), System.currentTimeMillis(), home())
                    }
                }
                main.post { finish(url, feed) }
            }
        })
    }

    /** Nouvelles fictives du mode démo (aucune requête réseau). */
    private fun demoItems(): List<Item> {
        val now = System.currentTimeMillis()
        val en = I18n.english
        fun i(t: String, f: String, s: String, fs: String, min: Int) = Item(if (en) t else f, if (en) s else fs, now - min * 60_000L, null)
        return listOf(
            i("Farmers' market opens on Saturday", "Le marché public ouvre samedi", "Forty local producers will be on site from 9 a.m., with a hot cider stand and activities for kids.", "Une quarantaine de producteurs seront sur place dès 9 h, avec un kiosque de cidre chaud et des activités pour les enfants.", 35),
            i("Main Street roadwork this week", "Travaux sur la rue Principale cette semaine", "One lane will be closed between 9 a.m. and 3 p.m. until Friday. Plan a few extra minutes.", "Une voie sera fermée de 9 h à 15 h jusqu'à vendredi. Prévoyez quelques minutes de plus.", 95),
            i("Library extends its opening hours", "La bibliothèque prolonge ses heures", "The branch will now close at 9 p.m. on weeknights, starting next Monday.", "La succursale fermera désormais à 21 h en semaine, dès lundi prochain.", 180),
            i("First snow expected this weekend", "Première neige attendue ce week-end", "Up to 5 cm could fall Sunday night. Time to think about winter tires.", "Jusqu'à 5 cm pourraient tomber dimanche soir. C'est le temps de penser aux pneus d'hiver.", 300),
            i("Hockey: the local team wins in overtime", "Hockey : l'équipe locale gagne en prolongation", "A goal in the final minute of overtime sealed a 3-2 win.", "Un but dans la dernière minute de la prolongation a scellé une victoire de 3 à 2.", 600),
            i("New bike path along the river", "Nouvelle piste cyclable le long de la rivière", "The 4 km path will connect the two main parks by next summer.", "La piste de 4 km reliera les deux grands parcs d'ici l'été prochain.", 1300))
    }

    private fun finish(url: String, f: Feed) {
        loading.remove(url)
        cache[url] = f
        imagesAtHome = homeImages(cache)
        waiting.remove(url)?.forEach { it(f) }
    }

    // ------------------------------------------------------------ lecture XML

    internal fun parse(input: java.io.InputStream): List<Item> {
        // Beaucoup de flux ne sont pas du XML strict (« & » seuls dans les liens d'images) : on les corrige avant la lecture.
        val bytes = input.readBytes()
        val head = String(bytes, 0, minOf(bytes.size, 200), Charsets.ISO_8859_1)
        val cs = Regex("encoding=[\"']([\\w-]+)").find(head)?.groupValues?.get(1)?.let { try { charset(it) } catch (_: Exception) { null } } ?: Charsets.UTF_8
        val xml = String(bytes, cs).trimStart('\uFEFF').replace(Regex("&(?!#?[A-Za-z0-9]+;)"), "&amp;")
        val p = org.xmlpull.v1.XmlPullParserFactory.newInstance().newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        try { p.setFeature("http://xmlpull.org/v1/doc/features.html#relaxed", true) } catch (_: Exception) {}
        p.setInput(java.io.StringReader(xml))
        val out = ArrayList<Item>()
        var inItem = false
        var title = ""; var summary = ""; var content = ""; var date = 0L; var image: String? = null
        var sawFeed = false
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType == XmlPullParser.START_TAG) {
                val n = p.name.lowercase(Locale.ROOT)
                when {
                    n == "rss" || n == "feed" || n == "rdf:rdf" -> sawFeed = true
                    n == "item" || n == "entry" -> { inItem = true; title = ""; summary = ""; content = ""; date = 0L; image = null }
                    !inItem -> {}
                    n == "title" -> title = text(p)
                    n == "description" || n == "summary" -> summary = text(p)
                    n == "content" || n == "content:encoded" -> content = text(p)
                    n == "pubdate" || n == "published" || n == "updated" || n == "dc:date" -> { if (date == 0L || n != "updated") date = parseDate(text(p)) }
                    n == "media:thumbnail" -> p.getAttributeValue(null, "url")?.let { if (image == null) image = it }
                    n == "media:content" || n == "enclosure" -> {
                        val url = p.getAttributeValue(null, "url")
                        val type = p.getAttributeValue(null, "type").orEmpty()
                        val medium = p.getAttributeValue(null, "medium").orEmpty()
                        if (url != null && image == null && (type.startsWith("image") || medium == "image" || Regex("\\.(jpe?g|png|webp)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(url))) image = url
                    }
                    n == "link" && p.getAttributeValue(null, "rel") == "enclosure" -> {
                        if (image == null && p.getAttributeValue(null, "type").orEmpty().startsWith("image")) image = p.getAttributeValue(null, "href")
                    }
                }
            } else if (p.eventType == XmlPullParser.END_TAG) {
                val n = p.name.lowercase(Locale.ROOT)
                if (inItem && (n == "item" || n == "entry")) {
                    inItem = false
                    // Beaucoup de flux donnent l'article entier : on en montre deux lignes, inutile de tout nettoyer ni de tout garder.
                    val raw = beginning(summary.ifBlank { content }, 20_000)
                    if (image == null) image = Regex("<img[^<>]+src=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.get(1)
                    val t = plain(title.take(2_000)).take(300)
                    if (t.isNotEmpty()) out.add(Item(t, plain(raw).take(2_000).let { if (it == t) "" else it }, date, image?.replace("&amp;", "&")?.takeIf { it.length <= MAX_ADDRESS }))
                    if (out.size >= MAX_ITEMS) break
                }
            }
        }
        if (!sawFeed) throw IllegalArgumentException("not a feed")
        return out
    }

    /** Début de [s], au plus [max] caractères. Une balise coupée en deux (une image écrite dedans) s'afficherait comme du texte : on l'enlève. */
    private fun beginning(s: String, max: Int): String {
        if (s.length <= max) return s
        val open = s.lastIndexOf('<', max - 1)
        return s.substring(0, if (open > s.lastIndexOf('>', max - 1)) open else max)
    }

    /** Texte d'un élément, y compris s'il contient d'autres balises (Atom type="xhtml"). */
    private fun text(p: XmlPullParser): String {
        val sb = StringBuilder()
        var depth = 1
        while (depth > 0) {
            when (p.next()) {
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> sb.append(p.text)
                XmlPullParser.START_TAG -> { depth++; if (p.name.equals("img", true)) p.getAttributeValue(null, "src")?.let { sb.append("<img src=\"").append(it).append("\">") } }
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> return sb.toString()
            }
        }
        return sb.toString().trim()
    }

    private val ENTITIES = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ",
        "laquo" to "«", "raquo" to "»", "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”",
        "hellip" to "…", "ndash" to "–", "mdash" to "—", "euro" to "€", "deg" to "°", "copy" to "©",
        "agrave" to "à", "acirc" to "â", "auml" to "ä", "ccedil" to "ç", "eacute" to "é", "egrave" to "è",
        "ecirc" to "ê", "euml" to "ë", "icirc" to "î", "iuml" to "ï", "ocirc" to "ô", "ouml" to "ö",
        "ugrave" to "ù", "ucirc" to "û", "uuml" to "ü", "oelig" to "œ", "aelig" to "æ",
        "Agrave" to "À", "Acirc" to "Â", "Ccedil" to "Ç", "Eacute" to "É", "Egrave" to "È", "Ecirc" to "Ê",
        "Icirc" to "Î", "Ocirc" to "Ô", "Ugrave" to "Ù", "Ucirc" to "Û", "OElig" to "Œ")

    /** Texte simple d'un fragment HTML : sans balises ni images, entités décodées, espaces regroupés. */
    internal fun plain(s: String): String {
        if (s.isBlank()) return ""
        // Balises de longueur bornée : un texte rempli de « < » jamais fermés serait relu en entier à chacun d'eux. La seconde passe
        // retire les très longues (une image écrite dans la balise).
        val noTags = s.replace(Regex("<(br|/p|/div|/li)[^>]{0,200}>", RegexOption.IGNORE_CASE), " ").replace(Regex("<[^>]{0,500}>"), "").replace(Regex("<[^<>]*>"), "")
        val decoded = Regex("&(#[xX]?[0-9a-fA-F]+|[A-Za-z]+);").replace(noTags) { m ->
            val e = m.groupValues[1]
            when {
                // Un numéro qui n'est pas un caractère (« &#9999999; ») lève une exception : ouvrir l'événement fermait l'app.
                e.startsWith("#x") || e.startsWith("#X") -> e.substring(2).toIntOrNull(16)?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) }
                e.startsWith("#") -> e.substring(1).toIntOrNull()?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) }
                else -> ENTITIES[e]
            } ?: m.value
        }
        return decoded.replace('\u00A0', ' ').replace(Regex("\\s+"), " ").trim()
    }

    private val DATE_FORMATS = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm:ss zzz", "dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm Z",
        "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd")

    internal fun parseDate(s: String): Long {
        val v = s.trim()
        for (f in DATE_FORMATS) try {
            val fmt = SimpleDateFormat(f, Locale.US)
            if (f.endsWith("'Z'")) fmt.timeZone = java.util.TimeZone.getTimeZone("UTC")
            return fmt.parse(v)?.time ?: continue
        } catch (_: Exception) {}
        return 0L
    }

    // ------------------------------------------------------------ images

    private val images = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val imgWaiting = HashMap<String, MutableList<(Bitmap?) -> Unit>>()

    /** Vignette réduite à environ [px] pixels de large. */
    fun image(url: String, px: Int, cb: (Bitmap?) -> Unit) {
        images.get(url)?.let { cb(it); return }
        val list = imgWaiting[url]
        if (list != null) { list.add(cb); return }
        imgWaiting[url] = arrayListOf(cb)
        val req = try { imageRequest(url, imagesAtHome).header("User-Agent", "TileHouse/" + App.instance.updater.installed).build() } catch (_: Exception) { null }
        fun done(b: Bitmap?) { if (b != null) images.put(url, b); imgWaiting.remove(url)?.forEach { it(b) } }
        if (req == null) { done(null); return }
        imageHttp.newCall(req).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: java.io.IOException) { main.post { done(null) } }
            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                val bytes = try { response.use { if (it.isSuccessful) it.body?.byteStream()?.let { s -> limited(s, MAX_IMAGE).readBytes() } else null } } catch (_: Throwable) { null }
                val bmp = bytes?.let {
                    try {
                        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(it, 0, it.size, o)
                        val s = sampleSize(o.outWidth, o.outHeight, px)
                        if (s == 0) null else BitmapFactory.decodeByteArray(it, 0, it.size, BitmapFactory.Options().apply { inSampleSize = s })
                    } catch (_: Throwable) { null }
                }
                main.post { done(bmp) }
            }
        })
    }
}
