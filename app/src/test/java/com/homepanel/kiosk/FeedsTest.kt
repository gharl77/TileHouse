package com.homepanel.kiosk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedsTest {
    private fun parse(xml: String) = Feeds.parse(xml.byteInputStream(Charsets.UTF_8))

    @Test fun rss() {
        val items = parse("""<?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/"><channel><title>Journal</title>
            <item><title>Premier titre</title><description><![CDATA[<p>Un <b>résumé</b> court.</p>]]></description>
              <pubDate>Tue, 10 Nov 2026 12:00:00 +0000</pubDate>
              <media:content url="https://exemple.com/a.jpg" medium="image"/></item>
            <item><title>Deuxième</title><enclosure url="https://exemple.com/b.png" type="image/png"/></item>
            </channel></rss>""")
        assertEquals(2, items.size)
        assertEquals("Premier titre", items[0].title)
        assertEquals("Un résumé court.", items[0].summary)
        assertEquals("https://exemple.com/a.jpg", items[0].image)
        assertEquals(1794312000000L, items[0].date)
        assertEquals("https://exemple.com/b.png", items[1].image)
        assertEquals("", items[1].summary)
    }

    @Test fun atom() {
        val items = parse("""<feed xmlns="http://www.w3.org/2005/Atom"><title>Blog</title>
            <entry><title>Une entrée</title><summary>Le résumé</summary><updated>2026-11-10T12:00:00Z</updated>
              <link rel="enclosure" type="image/jpeg" href="https://exemple.com/c.jpg"/></entry></feed>""")
        assertEquals(1, items.size)
        assertEquals("Une entrée", items[0].title)
        assertEquals("Le résumé", items[0].summary)
        assertEquals("https://exemple.com/c.jpg", items[0].image)
        assertEquals(1794312000000L, items[0].date)
    }

    /** Flux réels mal formés : « & » seuls dans les liens d'images (vu sur un grand site de nouvelles). */
    @Test fun toleratesBareAmpersands() {
        val items = parse("""<rss version="2.0" xmlns:media="https://search.yahoo.com/mrss/"><channel>
            <item><title>Titre</title><media:content url="https://exemple.com/i.jpg?impolicy=crop&x=0&y=10" medium="image"/></item>
            </channel></rss>""")
        assertEquals("https://exemple.com/i.jpg?impolicy=crop&x=0&y=10", items.single().image)
    }

    @Test fun imageFromSummaryWhenNoEnclosure() {
        val items = parse("""<rss version="2.0"><channel><item><title>T</title>
            <description><![CDATA[<img src="https://exemple.com/d.jpg"> Texte après l'image]]></description></item></channel></rss>""")
        assertEquals("https://exemple.com/d.jpg", items.single().image)
        assertEquals("Texte après l'image", items.single().summary)
    }

    @Test fun itemsWithoutTitleAreSkippedAndSummaryEqualToTitleIsDropped() {
        val items = parse("""<rss version="2.0"><channel><item><description>Sans titre</description></item>
            <item><title>Même texte</title><description>Même texte</description></item></channel></rss>""")
        assertEquals(1, items.size)
        assertEquals("", items[0].summary)
    }

    @Test fun aWebPageIsNotAFeed() {
        assertThrows(Exception::class.java) { parse("<html><body><p>Bonjour</p></body></html>") }
    }

    @Test fun plainTextDecodesEntitiesAndRemovesTags() {
        assertEquals("L'œuf « dur » & tendre", Feeds.plain("L&apos;&oelig;uf &laquo;&nbsp;dur&nbsp;&raquo; &amp; <i>tendre</i>"))
        assertEquals("é è €", Feeds.plain("&#233; &#xE8; &euro;"))
        assertEquals("Ligne un Ligne deux", Feeds.plain("<p>Ligne un</p><p>Ligne deux</p>"))
        assertEquals("entité inconnue &zzz; gardée", Feeds.plain("entité inconnue &zzz; gardée"))
        assertEquals("", Feeds.plain("   "))
    }

    @Test fun dates() {
        assertEquals(1794312000000L, Feeds.parseDate("Tue, 10 Nov 2026 07:00:00 -0500"))
        assertEquals(1794312000000L, Feeds.parseDate("2026-11-10T07:00:00-05:00"))
        assertEquals(0L, Feeds.parseDate("10 nov. 2026, 16 h 35"))
        assertTrue(Feeds.parseDate("2026-11-10") > 0)
        assertNull(null)
    }

    /** Un flux sans fin ne garde que ses premières nouvelles. */
    @Test fun aFeedKeepsOnlyItsFirstItems() {
        val many = (1..Feeds.MAX_ITEMS + 40).joinToString("") { "<item><title>Nouvelle $it</title></item>" }
        val items = parse("<rss><channel>$many</channel></rss>")
        assertEquals(Feeds.MAX_ITEMS, items.size)
        assertEquals("Nouvelle 1", items.first().title); assertEquals("Nouvelle ${Feeds.MAX_ITEMS}", items.last().title)
    }

    /** L'image d'une nouvelle : jamais une adresse de la maison, sauf sur la machine d'un flux qui s'y trouve lui-même. */
    @Test fun aFeedImageIsNotAnAddressOfTheHouse() {
        fun ip(a: String) = java.net.InetAddress.getByName(a)
        val feeds = setOf("nouvelles.example", "192.168.1.50")
        assertTrue(Feeds.mayFetch(ip("93.184.216.34"), "images.example", feeds))
        assertTrue(Feeds.mayFetch(ip("192.168.1.50"), "192.168.1.50", feeds))
        for ((a, host) in listOf("192.168.1.1" to "192.168.1.1", "127.0.0.1" to "localhost", "10.0.0.2" to "images.example", "192.168.1.10" to "maison.local", "fd00::5" to "fd00::5"))
            assertTrue("$a $host", !Feeds.mayFetch(ip(a), host, feeds))
    }

    /** Le refus arrive avant que la demande parte : la machine visée ne reçoit rien. */
    @Test fun aRefusedImageIsNeverAsked() {
        val server = java.net.ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1"))
        val got = java.util.concurrent.LinkedBlockingQueue<String>()
        Thread {
            repeat(2) {
                try {
                    server.accept().use { s ->
                        s.soTimeout = 1500
                        val line = try { s.getInputStream().bufferedReader().readLine() } catch (_: java.io.IOException) { null }
                        got.add(line ?: "")
                        if (line != null) s.getOutputStream().apply { write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok".toByteArray()); flush() }
                    }
                } catch (_: Exception) {}
            }
        }.apply { isDaemon = true; start() }
        val request = okhttp3.Request.Builder().url("http://127.0.0.1:${server.localPort}/a.jpg").build()
        assertThrows(java.io.IOException::class.java) { Feeds.guarded(okhttp3.OkHttpClient()) { emptySet() }.newCall(request).execute() }
        assertEquals("", got.poll(5, java.util.concurrent.TimeUnit.SECONDS))
        // La machine d'un flux de la maison, elle, répond.
        assertEquals("ok", Feeds.guarded(okhttp3.OkHttpClient()) { setOf("127.0.0.1") }.newCall(request).execute().use { it.body?.string() })
        assertTrue(got.poll(5, java.util.concurrent.TimeUnit.SECONDS).orEmpty().startsWith("GET /a.jpg"))
        server.close()
    }

    /** L'adresse d'une image n'a pas à faire des milliers de caractères : celle-là n'est pas gardée, les autres nouvelles oui. */
    @Test fun anEndlessImageAddressIsNotKept() {
        val long = "https://exemple.com/a.jpg?x=" + "a".repeat(5_000)
        val items = parse("""<rss><channel><item><title>T</title><enclosure url="$long" type="image/jpeg"/></item>
            <item><title>U</title><enclosure url="https://exemple.com/b.jpg" type="image/jpeg"/></item></channel></rss>""")
        assertEquals(listOf("T", "U"), items.map { it.title }); assertNull(items[0].image); assertEquals("https://exemple.com/b.jpg", items[1].image)
    }

    /** Petite machine de la maison : note la première ligne de chaque demande reçue ("" si rien n'est arrivé) et répond ce que dit [answer]. */
    private fun machine(times: Int, answer: (String) -> String): Pair<java.net.ServerSocket, java.util.concurrent.LinkedBlockingQueue<String>> {
        val server = java.net.ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1"))
        val got = java.util.concurrent.LinkedBlockingQueue<String>()
        Thread {
            repeat(times) {
                try {
                    server.accept().use { s ->
                        s.soTimeout = 1500
                        val line = try { s.getInputStream().bufferedReader().readLine() } catch (_: java.io.IOException) { null }
                        got.add(line ?: "")
                        if (line != null) s.getOutputStream().apply { write(answer(line).toByteArray()); flush() }
                    }
                } catch (_: Exception) {}
            }
        }.apply { isDaemon = true; start() }
        return server to got
    }
    private val ok = "HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok"
    private fun java.util.concurrent.LinkedBlockingQueue<String>.next() = poll(5, java.util.concurrent.TimeUnit.SECONDS)

    /** Un flux d'Internet ne profite pas d'une redirection pour faire appeler la maison ; un flux de la maison, lui, peut y rester. */
    @Test fun aFeedFromTheInternetIsNotRedirectedIntoTheHouse() {
        val internet = Feeds.Origin()
        assertTrue(internet.mayReach(atHome = false)); assertTrue(internet.mayReach(atHome = false)); assertFalse(internet.mayReach(atHome = true)); assertFalse(internet.home)
        val local = Feeds.Origin()
        assertTrue(local.mayReach(atHome = true)); assertTrue(local.mayReach(atHome = true)); assertTrue(local.mayReach(atHome = false)); assertTrue(local.home)
    }

    /** La redirection refusée n'est jamais demandée ; celle d'un flux de la maison est suivie. */
    @Test fun aRefusedRedirectionIsNeverAsked() {
        val (server, got) = machine(3) { if (it.startsWith("GET /rss ")) "HTTP/1.1 302 Found\r\nLocation: /ailleurs\r\nContent-Length: 0\r\nConnection: close\r\n\r\n" else ok }
        val http = Feeds.followed(okhttp3.OkHttpClient())
        fun ask(origin: Feeds.Origin) = okhttp3.Request.Builder().url("http://127.0.0.1:${server.localPort}/rss").tag(Feeds.Origin::class.java, origin).build()
        // Un flux d'Internet (sa première machine était dehors) renvoyé vers la maison : rien ne part.
        val internet = Feeds.Origin().apply { mayReach(atHome = false) }
        assertThrows(java.io.IOException::class.java) { http.newCall(ask(internet)).execute() }
        assertEquals("", got.next())
        // Un flux de la maison suit sa propre redirection, et on sait qu'il est de la maison.
        val local = Feeds.Origin()
        assertEquals("ok", http.newCall(ask(local)).execute().use { it.body?.string() })
        assertTrue(local.home); assertTrue(got.next().orEmpty().startsWith("GET /rss")); assertTrue(got.next().orEmpty().startsWith("GET /ailleurs"))
        server.close()
    }

    /** Seul un flux de la maison montre des images de la maison, et seulement celles de sa propre machine. */
    @Test fun onlyAFeedOfTheHouseShowsImagesOfItsOwnMachine() {
        fun feed(home: Boolean, vararg images: String) = Feeds.Feed(images.map { Feeds.Item("t", "", 0L, it) }, null, 0L, home)
        val allowed = Feeds.homeImages(mapOf(
            "http://192.168.1.50:8080/rss" to feed(true, "http://192.168.1.50:8080/img/a.jpg", "http://192.168.1.1/cm?cmnd=Power%20On", "https://images.example/b.jpg"),
            "https://nouvelles.example/rss" to feed(false, "http://nouvelles.example/cm?cmnd=Power%20On", "http://192.168.1.50:8080/admin?x=1")))
        assertEquals(mapOf("http://192.168.1.50:8080/img/a.jpg" to "192.168.1.50"), allowed)
    }

    /** Un flux d'Internet qui vise la machine d'un flux de la maison n'obtient rien ; l'image que ce flux montre lui-même est servie. */
    @Test fun anImageOfTheHouseIsOnlyForItsOwnFeed() {
        val (server, got) = machine(2) { ok }
        val base = "http://127.0.0.1:${server.localPort}"
        val home = mapOf("$base/img/a.jpg" to "127.0.0.1")
        val http = Feeds.guarded(okhttp3.OkHttpClient(), Feeds::homeOf)
        assertThrows(java.io.IOException::class.java) { http.newCall(Feeds.imageRequest("$base/admin?x=1", home).build()).execute() }
        assertEquals("", got.next())
        assertEquals("ok", http.newCall(Feeds.imageRequest("$base/img/a.jpg", home).build()).execute().use { it.body?.string() })
        assertTrue(got.next().orEmpty().startsWith("GET /img/a.jpg"))
        server.close()
    }
}
