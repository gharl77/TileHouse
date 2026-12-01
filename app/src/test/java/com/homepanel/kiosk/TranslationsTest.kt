package com.homepanel.kiosk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Aucun texte ne reste en français quand l'interface est en anglais, et aucune clé du dictionnaire ne dit deux choses. */
class TranslationsTest {
    private val sources = File("src/main/java/com/homepanel/kiosk").listFiles()!!.filter { it.name.endsWith(".kt") && it.name != "I18n.kt" }
    private val page = File("src/main/assets/config.html").readText()
    private val script = Regex("<script>(.*?)</script>", RegexOption.DOT_MATCHES_ALL).findAll(page).joinToString("\n") { it.groupValues[1] }
    /** Pareils dans les deux langues. */
    private val same = setOf("Version", "Skin", "Navigation", "GitHub", "GitHub Issues", "TileHouse", "English", "recycl", "ordure")
    private val quoted = "\"((?:[^\"\\\\]|\\\\.)*)\""

    private fun plain(s: String) = s.replace("\\\"", "\"").replace("\\'", "'").replace("\\n", "\n").replace("\\$", "$").replace("\\\\", "\\")
    private fun unescape(s: String) = s.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
    private fun needsWords(k: String) = Regex("\\p{L}{2,}").containsMatchIn(k) && !k.startsWith("http") && !Regex("\\d+ min").matches(k)
    private fun missing(keys: Iterable<String>) = keys.filter { needsWords(it) && it !in I18n.EN && it.trim() !in I18n.EN && it.trim() !in same }.toSortedSet()

    @Test fun everyTextOfTheAppHasAnEnglishVersion() {
        val keys = sources.flatMap { f -> Regex("\\btr\\(\\s*$quoted").findAll(f.readText()).map { plain(it.groupValues[1]) } }
        assertTrue("trop peu de textes lus", keys.size > 800)
        assertEquals(emptySet<String>(), missing(keys))
    }

    /** `tr(if (…) "A" else "B")` : chacun des textes possibles compte. */
    @Test fun everyConditionalTextOfTheAppHasAnEnglishVersion() {
        val keys = sources.flatMap { f ->
            val t = f.readText()
            Regex("\\btr\\((?=\\s*(?:if|when)\\b)").findAll(t).flatMap { m ->
                var i = m.range.last + 1; var depth = 1; var inText = false; val from = i
                while (depth > 0) { val c = t[i]; if (inText) { if (c == '\\') i++ else if (c == '"') inText = false } else when (c) { '"' -> inText = true; '(' -> depth++; ')' -> depth-- }; i++ }
                Regex(quoted).findAll(t.substring(from, i - 1)).map { plain(it.groupValues[1]) }
            }.toList()
        }.filter { !Regex("[a-z_]+").matches(it) } // « light », « lock » : des types, pas des textes
        assertTrue("trop peu de textes lus", keys.size > 8); assertEquals(emptySet<String>(), missing(keys))
    }

    @Test fun everyTextOfThePageHasAnEnglishVersion() {
        val html = page.substringAfter("<body").replace(Regex("<(script|style)[^>]*>.*?</\\1>", RegexOption.DOT_MATCHES_ALL), "").replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
        val texts = html.substringAfter('>').split(Regex("<[^>]*>")).map { unescape(it).trim() }.filter { it.isNotEmpty() }
        val attrs = Regex("(?:placeholder|title|aria-label)=\"([^\"]*)\"").findAll(html).map { unescape(it.groupValues[1]).trim() }.toList()
        val calls = Regex("\\bt\\(\\s*$quoted").findAll(script).map { plain(it.groupValues[1]) }.toList()
        assertTrue("trop peu de textes lus", texts.size > 300 && calls.size > 200)
        assertEquals(emptySet<String>(), missing(texts + attrs + calls))
    }

    /** Tout ce qui ressemble à du texte dans le script, même passé par une fonction (`ask("…")`, `line("…")`) ou rangé dans une liste. */
    @Test fun everyReadableStringOfTheScriptHasAnEnglishVersion() {
        val names = setOf("Content-Type", "Enter", "Escape", "use strict", "Version", "Conflit", "Journal de Montréal", "Journal de Québec", "La Presse · Actualités", "Radio-Canada", "Radio-Canada · Sports", "Radio-Canada · À la une")
        // Les mots de recherche des icônes ne s'affichent pas.
        val code = script.replace(Regex("(?m)^\\s*//.*$"), "").replace(Regex("const CHIP_ICONS = \\[.*?\\];", RegexOption.DOT_MATCHES_ALL), "")
        val word = Regex("^[A-ZÀ-Ý][a-zà-ÿ]{2,}|[à-ÿÀ-Ý]|[a-zà-ÿ]{2,}[' ][a-zà-ÿ]{2,}"); val markup = Regex("[<>{}=#;]|^\\.|^/|https?:|px|^[A-Z][a-z]+[A-Z]|^\\w+\\.\\w+|data-|:scope|^(?:mini|sline)\\b")
        val keys = Regex("\"((?:[^\"\\\\\n]|\\\\.)*)\"").findAll(code).map { plain(it.groupValues[1]) }.filter { k -> k.trim().let { word.containsMatchIn(it) && !markup.containsMatchIn(it) && it !in names } }.toList()
        assertTrue("trop peu de textes lus", keys.size > 300); assertEquals(emptySet<String>(), missing(keys))
    }

    /** Un message affiché (bandeau, avertissement, confirmation) passe toujours par t("…"), même si son texte est au dictionnaire. */
    @Test fun noMessageOfThePageSkipsTheTranslation() {
        assertEquals(emptyList<String>(), Regex("\\b(?:flash|alert|confirm|prompt)\\(\"([\\p{L}✓][^\"]*)\"").findAll(script).map { it.groupValues[1] }.toList())
    }

    /** Les listes de noms du script (cartes, conditions, types…) sont traduites au moment de s'en servir. */
    @Test fun everyNameListOfThePageHasAnEnglishVersion() {
        val blocks = Regex("const (HP_[A-Z_]+|LEADS) = (\\{.*?\\}|\\[.*?\\]);", RegexOption.DOT_MATCHES_ALL).findAll(script).map { it.groupValues[2] }.toList()
        assertTrue("listes introuvables", blocks.size >= 7)
        val names = blocks.flatMap { b -> Regex(":\\s*$quoted|,\\s*$quoted\\]").findAll(b).map { plain(it.groupValues[1].ifEmpty { it.groupValues[2] }) } }
        assertTrue(names.size > 50); assertEquals(emptySet<String>(), missing(names))
    }

    @Test fun noKeyOfTheDictionaryIsWrittenTwice() {
        val keys = Regex("$quoted\\s+to\\s+\"").findAll(File("src/main/java/com/homepanel/kiosk/I18n.kt").readText()).map { it.groupValues[1] }.toList()
        assertEquals(emptySet<String>(), keys.groupBy { it }.filter { it.value.size > 1 }.keys); assertEquals(keys.size, I18n.EN.size)
    }
}
