package com.homepanel.kiosk

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Un appareil qui ne répond pas n'est jamais dit « en ordre » : ni dans les vérifications, ni sur le radar, ni dans les pastilles. */
class SilentDevicesTest {
    private val now = 1_800_000_000_000L
    private fun st(id: String, state: String, dc: String = "", changed: Long = 0L, name: String = "", known: String = "") =
        id to EntityState(id, state, JSONObject().put("device_class", dc).put("friendly_name", name), changed).also { it.known = known }
    private fun room(name: String, vararg ids: String) = Room(name, name).apply { for (id in ids) entities.add(RoomEntity(id)) }
    private fun scan(rooms: List<Room>, states: Map<String, EntityState>, hidden: List<String> = emptyList(), shown: List<String> = emptyList(), normalOn: Set<String> = emptySet(), online: Boolean = true) =
        Radar.scan(rooms, states, hidden, shown, normalOn, online, now)
    private fun texts(s: Radar.Scan) = Radar.lines(s).map { it.first }

    @Test fun aLockThatDoesNotAnswerIsNeverLocked() {
        val r = room("Entrée", "lock.a", "lock.b")
        fun night(a: Pair<String, EntityState>, b: Pair<String, EntityState>) = HomeCare.night(r, mapOf(a, b), now)
        val locked = st("lock.b", "locked")
        val ok = night(st("lock.a", "locked"), locked); assertTrue(ok.clear && ok.calm && ok.locked)
        // Muette depuis longtemps, ou depuis un moment inconnu : sans réponse.
        for (changed in listOf(0L, now - 60_000L, now - 3_600_000L)) {
            val n = night(st("lock.a", "unknown", changed = changed), locked)
            assertEquals(listOf("lock.a"), n.mute.map { it.id }); assertTrue(n.settling.isEmpty()); assertFalse(n.locked); assertFalse(n.clear); assertTrue(n.calm); assertFalse(n.fixable)
        }
        // Muette depuis moins d'une minute (elle vient de bouger) : en vérification, pas encore « verrouillée ».
        for (state in listOf("unknown", "unavailable")) {
            val n = night(st("lock.a", state, changed = now - 23_000L), locked)
            assertEquals(listOf("lock.a"), n.settling.map { it.id }); assertTrue(n.mute.isEmpty()); assertFalse(n.locked); assertFalse(n.clear)
        }
        // Déverrouillée : c'est une chose à régler, quoi que fasse l'autre.
        val n = night(st("lock.a", "unlocked"), st("lock.b", "unavailable")); assertEquals(listOf("lock.a"), n.locks.map { it.id }); assertEquals(listOf("lock.b"), n.mute.map { it.id }); assertTrue(n.fixable)
    }

    @Test fun aDoorWhoseSensorDoesNotAnswerIsNeverClosed() {
        val r = room("Entrée", "binary_sensor.porte", "binary_sensor.fenetre", "light.a")
        val n = HomeCare.night(r, mapOf(st("binary_sensor.porte", "unavailable", "door"), st("binary_sensor.fenetre", "off", "window"), st("light.a", "unavailable")), now)
        assertEquals(listOf("binary_sensor.porte"), n.blind.map { it.id }); assertFalse(n.closed); assertTrue(n.calm)
        // Une lumière injoignable est le plus souvent coupée à l'interrupteur : elle ne compte pas.
        assertTrue(n.lights.isEmpty() && n.mute.isEmpty())
    }

    @Test fun theLastKnownStateIsSaid() {
        assertEquals("Sans réponse · dernier état connu : déverrouillée", HomeCare.muteText(st("lock.a", "unknown", known = "unlocked").second))
        assertEquals("Sans réponse · dernier état connu : verrouillée", HomeCare.muteText(st("lock.a", "unavailable", known = "locked").second))
        assertEquals("Sans réponse · dernier état connu : bloquée", HomeCare.muteText(st("lock.a", "unknown", known = "jammed").second))
        assertEquals("Sans réponse", HomeCare.muteText(st("lock.a", "unknown").second)); assertEquals("Sans réponse", HomeCare.muteText(null))
        // Elle vient de bouger : on vérifie, quel que soit son dernier état.
        assertEquals("Vérification en cours…", HomeCare.muteText(st("lock.a", "unknown", changed = now - 20_000L, known = "unlocked").second, now))
        assertEquals("Sans réponse · dernier état connu : verrouillée", HomeCare.muteText(st("lock.a", "unknown", changed = now - 61_000L, known = "locked").second, now))
        assertTrue(isSilent("unknown") && isSilent("unavailable")); assertFalse(isSilent("off") || isSilent("locked"))
    }

    @Test fun theLockChipWaitsBeforeItAlerts() {
        val r = room("Entrée", "lock.a")
        fun chip(changed: Long) = Present.chips(r, mapOf(st("lock.a", "unknown", changed = changed)), emptySet(), now).first { it.kind == "lock" }
        assertEquals(0, chip(now - 20_000L).level); assertEquals("Vérification de la serrure…", chip(now - 20_000L).text)
        assertEquals(1, chip(now - 90_000L).level); assertEquals("Serrure sans réponse", chip(now - 90_000L).text); assertEquals(1, chip(0L).level)
    }

    @Test fun radarAffirmsOnlyWhatItKnows() {
        val house = listOf(room("Entrée", "lock.a", "binary_sensor.porte"), room("Salon", "light.a"))
        fun states(lock: String, changed: Long = 0L, door: String = "off") = mapOf(st("lock.a", lock, changed = changed), st("binary_sensor.porte", door, "door"), st("light.a", "off"))
        assertEquals(listOf("Serrures verrouillées"), texts(scan(house, states("locked"))))
        // Sans réponse : signalée, en rouge sur sa pièce, et jamais « verrouillée ».
        val mute = scan(house, states("unknown"))
        assertEquals(listOf("Serrure sans réponse" to 2), Radar.lines(mute)); assertEquals(listOf("Entrée"), mute.blips.map { it.name }); assertTrue(mute.blips[0].alert)
        // Elle vient de bouger : on ne dit rien d'elle, ni que tout est calme.
        assertTrue(texts(scan(house, states("unknown", now - 20_000L))).isEmpty())
        assertEquals(listOf("1 serrure déverrouillée"), texts(scan(house, states("unlocked"))))
        // Un capteur muet : la serrure est verrouillée, mais on ne dit pas que tout est calme ; sans serrure, on le signale.
        assertEquals(listOf("Serrures verrouillées"), texts(scan(house, states("locked", door = "unavailable"))))
        assertEquals(listOf("1 capteur sans réponse" to 1), Radar.lines(scan(listOf(room("Entrée", "binary_sensor.porte")), states("locked", door = "unavailable"))))
        assertEquals(listOf("Tout est calme"), texts(scan(listOf(room("Salon", "light.a")), states("locked"))))
        // Sans Home Assistant, on n'affirme rien.
        val off = scan(house, states("locked"), online = false)
        assertEquals(listOf("Home Assistant ne répond pas" to 2), Radar.lines(off)); assertTrue(off.blips.isEmpty())
    }

    @Test fun radarCountsWhatTheChipsCount() {
        val house = listOf(room("Cuisine", "light.a", "binary_sensor.frigo", "binary_sensor.porte"), room("Salon", "light.b", "light.a"))
        val states = mapOf(st("light.a", "on"), st("light.b", "on"), st("binary_sensor.frigo", "on", "door", name = "Porte du réfrigérateur"), st("binary_sensor.porte", "on", "door", name = "Porte patio"))
        // La porte d'un électroménager est décochée d'office ; un appareil rangé dans deux pièces ne compte qu'une fois.
        val s = scan(house, states); assertEquals(2, s.lights); assertEquals(1, s.open); assertEquals(listOf("Cuisine", "Salon"), s.blips.map { it.name })
        assertEquals(2, scan(house, states, shown = listOf("binary_sensor.frigo")).open)
        val hidden = scan(house, states, hidden = listOf("binary_sensor.porte", "light.b")); assertEquals(0, hidden.open); assertEquals(1, hidden.lights); assertFalse(hidden.blips.any { it.alert })
        // L'état normal choisi ne se signale pas.
        val normal = scan(house, states, normalOn = setOf("light", "door")); assertEquals(0, normal.lights); assertEquals(0, normal.open); assertTrue(normal.blips.isEmpty())
        assertEquals(listOf("Tout est calme"), texts(normal))
    }

    @Test fun theChipWindowListsWhatTheChipCounts() {
        val on = st("light.a", "on").second; val off = st("light.a", "off").second; val gone = st("light.a", "unavailable").second
        assertTrue(Present.listed("light", on, false)); assertFalse(Present.listed("light", off, false)); assertFalse(Present.listed("light", gone, false))
        // État normal « allumé » : la pastille compte ce qui est éteint, et la fenêtre montre la même chose.
        assertFalse(Present.listed("light", on, true)); assertTrue(Present.listed("light", off, true)); assertFalse(Present.listed("light", gone, true))
        assertTrue(Present.listed("cover", st("cover.a", "closed").second, true)); assertFalse(Present.listed("cover", st("cover.a", "open").second, true))
        // Une serrure muette reste dans la liste : la pastille la compte.
        assertTrue(Present.listed("lock", st("lock.a", "unknown").second, false)); assertFalse(Present.listed("lock", st("lock.a", "locked").second, false)); assertFalse(Present.listed("light", null, false))
    }

    @Test fun aTileNeverSaysClosedOrOffWhenItDoesNotKnow() {
        fun status(id: String, dc: String = "", state: String = "unknown", changed: Long = 0L) = Present.status(st(id, state, dc, changed).second)
        for (dc in listOf("door", "window", "garage_door", "moisture", "smoke", "carbon_monoxide", "battery", "lock", "motion", "connectivity")) assertEquals(dc, "État inconnu", status("binary_sensor.a", dc))
        for (id in listOf("light.a", "switch.a", "cover.a", "climate.a", "fan.a", "media_player.a", "vacuum.a", "input_boolean.a")) { assertEquals(id, "État inconnu", status(id)); assertTrue(id, Present.lost(st(id, "unknown").second)) }
        assertEquals("Non disponible", status("light.a", state = "unavailable")); assertTrue(Present.lost(null)); assertFalse(Present.lost(st("light.a", "off").second))
        // Une serrure : sans réponse, ou en vérification juste après une manœuvre. Jamais « unknown » ni « verrouillée ».
        assertEquals("Sans réponse", status("lock.a")); assertEquals("Sans réponse", status("lock.a", state = "unavailable")); assertTrue(Present.lost(st("lock.a", "unknown").second))
        assertEquals("Vérification…", status("lock.a", changed = System.currentTimeMillis() - 20_000L)); assertEquals("Verrouillé", status("lock.a", state = "locked"))
        // Inconnu, mais normal : une scène jamais lancée, un bouton jamais touché, une caméra au repos, un capteur sans mesure.
        assertEquals("Scène", status("scene.a")); assertEquals("Exécuter", status("button.a")); assertEquals("Caméra", status("camera.a")); assertEquals("—", status("sensor.a"))
        for (id in listOf("scene.a", "button.a", "camera.a", "script.a", "sensor.a")) assertFalse(id, Present.lost(st(id, "unknown").second))
    }

    @Test fun aLockThatIsMovingHasConfirmedNothing() {
        val r = room("Entrée", "lock.a")
        fun night(state: String, changed: Long) = HomeCare.night(r, mapOf(st("lock.a", state, changed = changed)), now)
        val moving = night("locking", now - 2_000L); assertEquals(1, moving.settling.size); assertFalse(moving.locked); assertFalse(moving.clear)
        // Coincée en mouvement depuis plus d'une minute : on ne sait pas. En train de s'ouvrir : déverrouillée.
        assertEquals(1, night("locking", now - 120_000L).mute.size); assertEquals(1, night("unlocking", now - 2_000L).locks.size); assertEquals(1, night("locking", 0L).settling.size)
        fun chip(state: String, changed: Long) = Present.chips(r, mapOf(st("lock.a", state, changed = changed)), emptySet(), now).first { it.kind == "lock" }
        assertEquals("Vérification de la serrure…", chip("locking", now - 2_000L).text); assertEquals(1, chip("locking", now - 120_000L).level); assertEquals(0, chip("locked", now).level)
        assertTrue(texts(scan(listOf(r), mapOf(st("lock.a", "locking", changed = now - 2_000L)))).isEmpty())
        assertTrue(Present.listed("lock", st("lock.a", "locking").second, false))
    }

    @Test fun aGarageDoorIsADoor() {
        val r = room("Garage", "cover.garage", "cover.portail", "cover.store")
        fun states(garage: String, gate: String = "closed") = mapOf(st("cover.garage", garage, "garage", name = "Porte de garage"), st("cover.portail", gate, "gate"), st("cover.store", "open", "shade"))
        assertEquals("door", Present.chipKind("cover.garage", states("open")["cover.garage"])); assertEquals("cover", Present.chipKind("cover.store", states("open")["cover.store"]))
        for (s in listOf("open", "opening", "closing")) { val n = HomeCare.night(r, states(s), now); assertEquals(s, listOf("cover.garage"), n.openings.map { it.id }); assertFalse(n.closed); assertFalse(n.clear) }
        assertTrue(HomeCare.night(r, states("closed"), now).closed); assertEquals(listOf("cover.portail"), HomeCare.night(r, states("closed", "unknown"), now).blind.map { it.id })
        fun chips(s: String, normal: Set<String> = emptySet()) = Present.chips(r, states(s), normal, now).associate { it.kind to it.text }
        assertTrue(chips("open").getValue("door").contains("ouverte", ignoreCase = true)); assertTrue(chips("open").getValue("cover").startsWith("1 store"))
        assertEquals(listOf("1 porte ou fenêtre ouverte"), texts(scan(listOf(r), states("open"))))
        // Elle alerte d'elle-même, et se ferme d'une liste, mais ne s'y ouvre pas ; une position inconnue n'ouvre rien.
        assertTrue(HomeFlow.alerts("cover.portail", "door", "Cour", "Portail", emptyList(), emptyList())); assertFalse(HomeFlow.alerts("cover.portail", "door", "Cour", "Portail", emptyList(), listOf("cover.portail")))
        fun action(state: String, dc: String) = Present.quickAction("cover.a", st("cover.a", state, dc).second)
        assertEquals("Fermer", action("open", "garage")); assertNull(action("closed", "garage")); assertEquals("Arrêter", action("opening", "gate")); assertEquals("Ouvrir", action("closed", "shade"))
        // Dans les listes, elle a la couleur des portes ; un store garde la sienne.
        fun tint(id: String, dc: String) = Present.accent(st(id, "open", dc).second)
        assertEquals(tint("binary_sensor.porte", "door"), tint("cover.garage", "garage")); assertTrue(tint("cover.store", "shade") != tint("cover.garage", "garage"))
        // État normal « ouvert » : la pastille signale une porte de garage fermée.
        assertTrue(Present.atRest("door", st("cover.garage", "closed", "garage").second)); assertFalse(Present.atRest("door", st("cover.garage", "open", "garage").second))
    }

    @Test fun someKindsNeverWait() {
        // Un délai enregistré autrefois pour la fumée, une collecte ou l'électricité n'est plus suivi : leur carte ne se montrait jamais.
        val rules = HomeFlow.parseRules("""{"smoke":{"level":"red","delay":60},"collect":{"level":"amber","delay":30},"energy":{"level":"amber","delay":5},"cover":{"level":"amber","delay":10}}""")
        for (k in HomeFlow.NO_DELAY) assertEquals(k, 0, rules.getValue(k).delay)
        assertEquals(10, rules.getValue("cover").delay)
        fun chip(kind: String, level: Int) = Present.Chip(0, kind, level, kind)
        assertTrue(HomeFlow.active(chip("cover", 0)) && HomeFlow.active(chip("collect", 0)) && HomeFlow.active(chip("energy", 0)) && HomeFlow.active(chip("lock", 1)))
        assertFalse(HomeFlow.active(chip("lock", 0)) || HomeFlow.active(chip("temp", 0)))
        // Montées en carte, elles s'affichent ; une serrure qui vient de bouger reste une pastille.
        val placed = HomeFlow.place(listOf(chip("collect", 0), chip("energy", 0), chip("cover", 0), chip("lock", 0), chip("smoke", 0)), rules) { _, delay -> delay == 0 }
        assertEquals(listOf("collect", "energy"), placed.cards.map { it.chip.kind }); assertEquals(listOf("cover", "lock"), placed.info.map { it.kind })
    }

    @Test fun newsFitTheWidthOfTheirCard() {
        assertEquals(2, HomeFlow.newsLook(1200).columns); assertEquals(1, HomeFlow.newsLook(600).columns); assertEquals(1, HomeFlow.newsLook(380).columns)
        // Dans une tuile étroite, l'image rapetisse : il reste de la place pour le titre.
        for (w in listOf(340, 380, 460, 600, 760, 900, 1200)) {
            val look = HomeFlow.newsLook(w); val tile = (w - 12 * (look.columns - 1)) / look.columns
            assertTrue("$w", tile - look.imageW >= 220)
        }
        assertTrue(HomeFlow.newsLook(380).imageW < HomeFlow.newsLook(1200).imageW)
    }
}
