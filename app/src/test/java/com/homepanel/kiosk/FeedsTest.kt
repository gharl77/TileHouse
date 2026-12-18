package com.homepanel.kiosk

import org.junit.Assert.assertEquals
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
}
