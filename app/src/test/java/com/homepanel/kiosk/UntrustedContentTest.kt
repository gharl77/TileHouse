package com.homepanel.kiosk

import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Notifications, flux de nouvelles et images trop gros, mal formés ou malveillants : l'app les montre ou les refuse, sans se fermer. */
class UntrustedContentTest {
    @Test fun hugeStoredNoticesAreForgotten() {
        fun n(id: Long, raw: String) = JSONObject().put("id", id).put("time", id * 10).put("raw", raw)
        val camera = JSONObject().put("title", "Personne détectée · Entrée").put("kind", "camera").put("imageFile", "/data/user/0/x/files/notices/cam_1.jpg")
            .put("actions", JSONArray().put(JSONObject().put("title", "Verrouiller").put("service", "lock.lock"))).toString()
        val list = NoticeStore.stored(JSONArray().put(n(1, camera)).put(n(2, "x".repeat(NoticeStore.MAX_RAW + 1))).put(n(3, "Bonjour")).toString())
        assertEquals(listOf(1L, 3L), list.map { it.id }); assertEquals(camera, list[0].raw); assertEquals(30L, list[1].time)
        assertTrue(NoticeStore.stored(null).isEmpty()); assertTrue(NoticeStore.stored("[{").isEmpty())
    }

    @Test fun aNoticeNeverFillsTheScreen() {
        val n = Notice.parse(JSONObject().put("title", "t".repeat(5000)).put("message", "m".repeat(9000)).toString())
        assertEquals(200, n.title.length); assertEquals(2000, n.message.length); assertEquals(2000, Notice.parse("a".repeat(9000)).message.length)
        // Des milliers de crochets imbriqués : du texte, pas un plantage.
        assertTrue(Notice.parse("{\"a\":" + "[".repeat(15_000)).message.startsWith("{\"a\":[["))
    }

    @Test fun aButtonThatOpensTheHouseAsksFirst() {
        for (s in listOf("lock.unlock", "lock.open", "Lock.Unlock", "cover.open_cover", "cover.toggle", "valve.open_valve", "alarm_control_panel.alarm_disarm")) assertTrue(s, Notice.opens(s))
        for (s in listOf("lock.lock", "cover.close_cover", "light.turn_on", "alarm_control_panel.alarm_arm_away", "")) assertFalse(s, Notice.opens(s))
        assertEquals("lock.entree", Notice.target(JSONObject().put("entity_id", "lock.entree").put("data", JSONObject().put("entity_id", "lock.autre"))))
        assertEquals("lock.entree", Notice.target(JSONObject().put("data", JSONObject().put("entity_id", "lock.entree")))); assertEquals("", Notice.target(JSONObject()))
    }

    @Test fun anImpossibleCharacterStaysAsText() {
        assertEquals("a &#9999999; &#x110000; é b", Feeds.plain("a &#9999999; &#x110000; &#233; b"))
    }

    @Test(timeout = 20_000) fun brokenMarkupDoesNotTakeForever() {
        assertEquals(20_000, Feeds.plain("<".repeat(20_000)).length)
        // Une image écrite dans la balise, beaucoup plus longue qu'une balise ordinaire.
        assertEquals("Avant après", Feeds.plain("Avant <img src=\"data:image/png;base64," + "A".repeat(60_000) + "\">après"))
    }

    @Test fun aWholeArticleIsCut() {
        val xml = "<rss version=\"2.0\"><channel><item><title>${"Titre ".repeat(200)}</title><description><![CDATA[<p><img class=\"a\" src=\"https://exemple.com/d.jpg\">${"Les Érables. ".repeat(6000)}</p>]]></description></item></channel></rss>"
        val item = Feeds.parse(xml.byteInputStream(Charsets.UTF_8)).single()
        assertEquals(300, item.title.length); assertEquals(2000, item.summary.length); assertEquals("https://exemple.com/d.jpg", item.image)
        // Coupé au milieu d'une image écrite dans sa balise : rien de cette balise ne s'affiche.
        val cut = "<rss version=\"2.0\"><channel><item><title>Titre</title><description><![CDATA[<p>Texte court</p><img src=\"data:image/png;base64,${"A".repeat(60_000)}\">]]></description></item></channel></rss>"
        assertEquals("Texte court", Feeds.parse(cut.byteInputStream(Charsets.UTF_8)).single().summary)
    }

    @Test fun aVeryTallImageIsReduced() {
        for ((w, h) in listOf(500 to 60_000, 30_000 to 400, 4000 to 3000, 320 to 200)) { val s = sampleSize(w, h, 340); assertTrue("$w x $h / $s", s >= 1 && (w / s).toLong() * (h / s) <= 4_000_000L) }
        assertEquals("une image ordinaire garde sa finesse", 2, sampleSize(1280, 720, 560)); assertEquals(0, sampleSize(-1, -1, 340))
    }

    @Test fun theImmichKeyStaysWithImmich() {
        fun ask(url: String) = Request.Builder().url(url).header("x-api-key", "cle").header("Accept", "application/json").build()
        val home = "http://photos.exemple.org:2283/"
        assertEquals("cle", PhotoFrame.withoutKeyElsewhere(ask("https://photos.exemple.org/api/albums"), home).header("x-api-key"))
        val away = PhotoFrame.withoutKeyElsewhere(ask("https://portail.exemple.com/login"), home)
        assertNull(away.header("x-api-key")); assertEquals("application/json", away.header("Accept")); assertNull(PhotoFrame.withoutKeyElsewhere(ask("https://photos.exemple.org/x"), "").header("x-api-key"))
    }

    /** De https vers http, même sur la même machine, la clé voyagerait en clair sur le Wi-Fi. */
    @Test fun theImmichKeyDoesNotTravelInTheClear() {
        fun ask(url: String) = Request.Builder().url(url).header("x-api-key", "cle").build()
        assertNull(PhotoFrame.withoutKeyElsewhere(ask("http://photos.exemple.org/api/albums"), "https://photos.exemple.org").header("x-api-key"))
        assertEquals("cle", PhotoFrame.withoutKeyElsewhere(ask("https://photos.exemple.org/api/albums"), "https://photos.exemple.org").header("x-api-key"))
        assertEquals("cle", PhotoFrame.withoutKeyElsewhere(ask("http://photos.exemple.org:2283/api/albums"), "http://photos.exemple.org:2283").header("x-api-key"))
    }
}
