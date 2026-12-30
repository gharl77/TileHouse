package com.homepanel.kiosk

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Ce que l'app accepte des notifications et des demandes venues du réseau. */
class OutsideDataTest {
    @Test fun onlyOurOwnCapturesAreDeleted() {
        val files = File(System.getProperty("java.io.tmpdir"), "tilehouse-" + System.nanoTime()); val dir = File(files, "notices").apply { mkdirs() }
        assertTrue(NoticeStore.isCapture(File(dir, "1.jpg").path, dir))
        for (p in listOf("../shared_prefs/config.xml", "../backups/a.json", "sous/1.jpg", "..")) assertFalse(p, NoticeStore.isCapture(File(dir, p).path, dir))
        assertFalse(NoticeStore.isCapture("/etc/hosts", dir))
        files.deleteRecursively()
    }

    @Test fun aNoticeFromTheNetworkCarriesNoFile() {
        val n = JSONObject(NoticeStore.outside("""{"title":"Colis","imageF\u0069le":"/data/x","tag":"a"}"""))
        assertFalse(n.has("imageFile")); assertEquals("Colis", n.getString("title")); assertEquals("a", n.getString("tag"))
        assertEquals("Bonjour", NoticeStore.outside("Bonjour"))
    }

    @Test fun aCameraTokenIsNeverShown() {
        val token = "a1".repeat(32)
        assertFalse(Guard.readableText("access_token", token)); assertFalse("sans nom parlant", Guard.readableText("divers", token))
        assertFalse(Guard.readableText("entity_picture", "/api/camera_proxy/camera.entree?token=$token"))
        assertFalse(Guard.readableText("texte", "Voir /api/camera_proxy/camera.entree?token=$token"))
        assertTrue(Guard.readableText("resume", "Bonjour les Érables, il fera beau toute la journée."))
    }

    @Test fun onlyRealEntityIds() {
        for (id in listOf("light.cuisine", "sensor.temp_2")) assertTrue(id, EntityId.valid(id))
        for (id in listOf("", "../config", "light", "Light.cuisine", "light._x", "light.a__b", "light.a/b", "light.a?b")) assertFalse(id, EntityId.valid(id))
    }

    /** Ce que le lecteur de notifications lira comme un objet, le nettoyage le lit aussi : une espace insécable devant ne cache pas le fichier. */
    @Test fun aSpaceInFrontDoesNotHideTheFile() {
        for (front in listOf("\u00a0", "\u2003 ", " \n", "\u000b")) {
            val n = Notice.parse(NoticeStore.outside(front + """{"message":"Colis","imageFile":"/data/x"}"""))
            assertNull(front.map { it.code }.toString(), n.imageFile); assertEquals("Colis", n.message)
        }
    }
}
