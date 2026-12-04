package com.homepanel.kiosk

import android.content.ContextWrapper
import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** En démo, le centre de notifications ne montre jamais les vraies (elles peuvent contenir des images des caméras). */
class DemoNoticesTest {
    private class Prefs : SharedPreferences, SharedPreferences.Editor {
        val m = HashMap<String, Any?>()
        override fun getAll(): MutableMap<String, *> = m
        override fun getString(k: String, d: String?) = m[k] as String? ?: d
        @Suppress("UNCHECKED_CAST") override fun getStringSet(k: String, d: MutableSet<String>?) = m[k] as MutableSet<String>? ?: d
        override fun getInt(k: String, d: Int) = m[k] as Int? ?: d
        override fun getLong(k: String, d: Long) = m[k] as Long? ?: d
        override fun getFloat(k: String, d: Float) = m[k] as Float? ?: d
        override fun getBoolean(k: String, d: Boolean) = m[k] as Boolean? ?: d
        override fun contains(k: String) = k in m
        override fun edit(): SharedPreferences.Editor = this
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun putString(k: String, v: String?) = apply { m[k] = v }
        override fun putStringSet(k: String, v: MutableSet<String>?) = apply { m[k] = v }
        override fun putInt(k: String, v: Int) = apply { m[k] = v }
        override fun putLong(k: String, v: Long) = apply { m[k] = v }
        override fun putFloat(k: String, v: Float) = apply { m[k] = v }
        override fun putBoolean(k: String, v: Boolean) = apply { m[k] = v }
        override fun remove(k: String) = apply { m.remove(k) }
        override fun clear() = apply { m.clear() }
        override fun commit() = true
        override fun apply() {}
    }

    private val prefs = Prefs()
    private fun store() = NoticeStore(object : ContextWrapper(null) { override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs })
    private fun raw(title: String, tag: String = "") = """{"title":"$title","tag":"$tag"}"""

    @Test fun theDemoShowsOnlyItsOwnNotices() {
        val s = store()
        s.add(raw("Colis réel")); s.add(raw("Caméra réelle", "cam"))
        assertEquals(2, s.count)
        var calls = 0; s.listeners.add { calls++ }
        s.demo = true
        assertTrue("l'écran est prévenu", calls > 0)
        assertTrue(s.unread.none { "réel" in it.raw }); assertEquals(Demo.notices(0L).size, s.count); assertEquals(2, s.realCount)
        // Une vraie notification qui arrive pendant la démo est gardée avec les vraies, sans se montrer.
        s.add(raw("Arrivée pendant la démo")); assertEquals(3, s.realCount); assertTrue(s.unread.none { "démo" in it.raw })
        // Tout lire dans la démo ne touche pas aux vraies ; « effacer » une étiquette, si (c'est Home Assistant qui le demande).
        s.markAllRead(); assertEquals(0, s.count); assertEquals(3, s.realCount)
        s.clearTag("cam"); assertEquals(2, s.realCount)
        // En sortant de la démo, on retrouve les vraies, et elles ont été enregistrées.
        s.demo = false
        assertEquals(listOf("Arrivée pendant la démo", "Colis réel"), s.unread.map { it.notice.title })
        assertEquals(2, store().count)
        assertTrue("les exemples ne sont jamais enregistrés", (prefs.getString("unread", "") ?: "").let { "Doorbell" !in it && "Sonnette" !in it })
    }

    /** Changer de langue pendant la démo traduit aussi les exemples, comme le reste de la maison de démonstration. */
    @Test fun theExamplesFollowTheLanguage() {
        try {
            I18n.apply("fr")
            val s = store()
            s.add(raw("Colis réel"))
            s.demo = true
            assertTrue(s.unread.any { "Sonnette" in it.raw })
            I18n.apply("en"); s.loadDemo()
            assertTrue(s.unread.any { "Doorbell" in it.raw }); assertTrue(s.unread.none { "Sonnette" in it.raw })
            assertEquals(Demo.notices(0L).size, s.count)
            // Hors démo, recharger ne touche à rien : les vraies restent.
            s.demo = false; s.loadDemo()
            assertEquals(listOf("Colis réel"), s.unread.map { it.notice.title })
        } finally { I18n.apply("fr") }
    }
}
