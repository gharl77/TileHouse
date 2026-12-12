package com.homepanel.kiosk

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewFeaturesTest {
    private val hour = 3_600_000L
    private val day = 24 * hour

    @Test fun aisleOfCommonItems() {
        assertEquals("🥛  Produits laitiers et œufs", Aisles.of("Lait 2 %"))
        assertEquals("🥛  Produits laitiers et œufs", Aisles.of("Œufs"))
        assertEquals("🥕  Fruits et légumes", Aisles.of("Laitue romaine"))
        assertEquals("🥫  Épicerie", Aisles.of("Beurre d'arachide"))
        assertEquals("🥤  Boissons", Aisles.of("Jus d'orange"))
        assertEquals("🥖  Boulangerie", Aisles.of("Bread"))
        assertNull(Aisles.of("Appeler le plombier"))
        assertNull(Aisles.of("Balai"))
    }

    @Test fun groceryListIsGroupedInStoreOrder() {
        val g = Aisles.group(listOf("Pain", "Lait", "Pommes", "Truc bizarre", "Fromage")) { it }!!
        assertEquals(listOf("🥕  Fruits et légumes", "🥛  Produits laitiers et œufs", "🥖  Boulangerie", Aisles.OTHER), g.map { it.first })
        assertEquals(listOf("Lait", "Fromage"), g[1].second)
    }

    @Test fun taskListIsNotGrouped() {
        assertNull(Aisles.group(listOf("Appeler le plombier", "Payer les taxes", "Laver l'auto", "Acheter du lait")) { it })
        assertNull(Aisles.group(listOf("Lait", "Pain")) { it })
    }

    @Test fun nightFollowsSunriseAndSunset() {
        // Lever à 7 h, coucher à 16 h (UTC, pour le calcul) : le prochain lever est demain, le prochain coucher aussi.
        val rising = 10 * day + 7 * hour; val setting = 10 * day + 16 * hour
        assertTrue(HomeText.isNight(9 * day + 23 * hour, rising, setting))
        assertTrue(HomeText.isNight(10 * day + 3 * hour, rising, setting))
        assertFalse(HomeText.isNight(10 * day + 12 * hour, rising, setting))
        assertTrue(HomeText.isNight(10 * day + 18 * hour, rising, setting))
        // En plein jour : le prochain coucher vient avant le prochain lever.
        assertFalse(HomeText.isNight(10 * day + 9 * hour, 11 * day + 7 * hour, 10 * day + 16 * hour))
        assertFalse(HomeText.isNight(0, null, null))
    }

    @Test fun nightIconReplacesTheSun() {
        assertEquals("🌙", HomeText.emoji("sunny", night = true))
        assertEquals("☀️", HomeText.emoji("sunny"))
        assertEquals("🌧️", HomeText.emoji("rainy", night = true))
    }

    @Test fun remindersRoundTripAndExpire() {
        val list = Reminders.parse("""[{"key":"k","title":"Dentiste","at":1000,"start":5000,"allDay":false},{"at":0},{"bad":1}]""")
        assertEquals(1, list.size)
        assertEquals("Dentiste", list[0].title)
        assertTrue(Reminders.fresh(list[0], 5000 + hour - 1))
        assertFalse(Reminders.fresh(list[0], 5000 + hour + 1))
        assertEquals(emptyList<Reminders.Reminder>(), Reminders.parse("pas du json"))
        assertEquals("5000|Dentiste", Reminders.keyOf("Dentiste", 5000))
    }

    @Test fun historyIsParsed() {
        val pts = Energy.series("""[[{"entity_id":"sensor.x","state":"1.5","last_changed":"2026-11-11T10:00:00.123456+00:00"},
            {"state":"unavailable","last_changed":"2026-11-11T10:30:00+00:00"},{"state":"2","last_changed":"2026-11-11T11:00:00+00:00"}]]""")
        assertEquals(2, pts.size)
        assertEquals(1.5, pts[0].v, 0.0)
        assertEquals(hour, pts[1].t - pts[0].t)
        assertEquals(0, Energy.series("[]").size)
        assertEquals(0, Energy.series(null).size)
    }

    @Test fun hourlyConsumptionFromACounter() {
        val pts = listOf(Energy.Point(0, 100.0), Energy.Point(hour + 10, 101.5), Energy.Point(2 * hour + 10, 103.0), Energy.Point(2 * hour + 20, 2.0))
        val h = Energy.hourly(pts, hour, 3 * hour)
        assertEquals(2, h.size)
        assertEquals(1.5, h[0].v, 1e-9)
        // Remise à zéro du compteur : pas de consommation négative.
        assertEquals(0.0, h[1].v, 1e-9)
    }

    @Test fun shortcutGoesToItsRoomOrHome() {
        val salon = Room("r1", "Salon", "living"); val cuisine = Room("r2", "Cuisine", "kitchen")
        val rooms = listOf(salon, cuisine)
        // Automatique : la pièce de la zone Home Assistant, sinon l'accueil.
        assertEquals(salon, Shortcuts.roomFor(rooms, "", "living"))
        assertNull(Shortcuts.roomFor(rooms, "", null))
        assertNull(Shortcuts.roomFor(rooms, "", "garage"))
        // Choix dans les réglages : il passe avant la zone.
        assertEquals(cuisine, Shortcuts.roomFor(rooms, "r2", "living"))
        assertNull(Shortcuts.roomFor(rooms, Shortcuts.HOME, "living"))
        // Pièce supprimée depuis : retour à l'automatique.
        assertEquals(salon, Shortcuts.roomFor(rooms, "disparue", "living"))
    }

    @Test fun applianceAndLockDoorsAreLeftOutByDefault() {
        assertTrue(Choices.summaryHiddenByDefault("binary_sensor.frigo_porte", "Réfrigérateur Porte du tiroir", "door"))
        assertTrue(Choices.summaryHiddenByDefault("binary_sensor.laveuse_porte", "Porte de la laveuse", "door"))
        assertTrue(Choices.summaryHiddenByDefault("binary_sensor.x", "Serrure du chalet Current status of the door", "door"))
        assertFalse(Choices.summaryHiddenByDefault("binary_sensor.porte_chalet", "Porte du chalet", "door"))
        assertFalse(Choices.summaryHiddenByDefault("binary_sensor.porte_jardin", "Porte du jardin", "door"))
        // Seules les portes sont concernées : une serrure reste une serrure.
        assertFalse(Choices.summaryHiddenByDefault("lock.front_door", "Serrure du chalet", "lock"))
    }

    @Test fun voiceAssistantsMakeNoCardByDefault() {
        assertTrue(Choices.playerHiddenByDefault("media_player.voice_1", "Voice Satellite Media Player"))
        assertTrue(Choices.playerHiddenByDefault("media_player.m5stack_atom_echo_1", "Assistant vocal"))
        assertFalse(Choices.playerHiddenByDefault("media_player.enceinte", "SONOS Étagère"))
        assertFalse(Choices.playerHiddenByDefault("media_player.tele", "Apple TV"))
    }

    @Test fun anExplicitChoiceBeatsTheDefault() {
        assertTrue(Choices.hidden("a", emptyList(), emptyList(), auto = true))
        assertFalse(Choices.hidden("a", emptyList(), listOf("a"), auto = true))
        assertTrue(Choices.hidden("a", listOf("a"), emptyList(), auto = false))
        assertFalse(Choices.hidden("a", emptyList(), emptyList(), auto = false))
    }

    @Test fun blindsAndCurtainsHaveTheirOwnChip() {
        fun cover(dc: String?) = EntityState("cover.x", "open", org.json.JSONObject().apply { if (dc != null) put("device_class", dc) })
        assertEquals("cover", Present.chipKind("cover.x", cover("blind")))
        assertEquals("cover", Present.chipKind("cover.x", cover(null)))
        // Une porte de garage n'est pas un store : elle compte avec les portes.
        assertEquals("door", Present.chipKind("cover.x", cover("garage")))
    }

    @Test fun musicLibraryItemsAndTargets() {
        val arr = org.json.JSONArray("""[{"media_type":"album","uri":"library://album/1","name":"Kind of Blue","image":null,"artists":[{"name":"Miles Davis"}]},
            {"media_type":"radio","uri":"library://radio/2","name":"ICI Musique","image":"https://x/y.jpg"},{"media_type":"track","uri":"","name":"sans adresse"}]""")
        val items = Music.items(arr)
        assertEquals(2, items.size)
        assertEquals("Miles Davis", items[0].sub); assertEquals("", items[0].image)
        assertEquals("https://x/y.jpg", items[1].image)
        assertEquals(1, Music.searchItems(org.json.JSONObject("""{"tracks":[],"radio":[{"media_type":"radio","uri":"a://b","name":"R"}]}""")).size)
        fun p(id: String, state: String) = id to EntityState(id, state, org.json.JSONObject().put("mass_player_type", "player").put("app_id", "music_assistant"))
        // Une enceinte de Music Assistant qui joue de l'AirPlay : en lecture, mais pas notre musique.
        val airplay = EntityState("media_player.s", "playing", org.json.JSONObject().put("mass_player_type", "player").put("app_id", "airplay").put("source", "AirPlay"))
        assertFalse(Music.active(airplay)); assertTrue(Music.busyElsewhere(airplay)); assertFalse(Music.fromAssistant(airplay))
        assertTrue(Music.active(EntityState("media_player.s", "playing", org.json.JSONObject().put("source", "Music Assistant Queue"))))
        val states = mapOf(p("media_player.a", "idle"), p("media_player.b", "playing"), p("media_player.c", "unavailable"))
        val players = listOf("media_player.a", "media_player.b", "media_player.c")
        // La cible ne joue pas : on montre l'enceinte qui joue ; rien ne joue : la cible.
        assertEquals("media_player.b", Music.current(listOf("media_player.a"), players, states))
        assertEquals("media_player.a", Music.current(listOf("media_player.a"), players, mapOf(p("media_player.a", "idle"))))
        // Transfert : ni l'enceinte qui joue, ni celle qui est hors ligne.
        assertEquals(listOf("media_player.a"), Music.transferTargets("media_player.b", players, states))
        assertEquals("all", Music.nextRepeat("off")); assertEquals("one", Music.nextRepeat("all")); assertEquals("off", Music.nextRepeat("one"))
        val up = Music.nextUp(org.json.JSONObject("""{"items":442,"current_index":2,"next_item":{"name":"LIVE - Lightning Crashes"}}"""))
        assertTrue(up.contains("LIVE - Lightning Crashes") && up.contains("3") && up.contains("442"))
        assertEquals("", Music.nextUp(org.json.JSONObject("""{"items":0,"current_index":null,"next_item":null}""")))
        assertEquals("3:07", Music.clock(187)); assertEquals("1:02:05", Music.clock(3725))
        assertEquals("http://192.168.1.5:8095", Music.serverUrl("", "http://192.168.1.5:8123")); assertEquals("http://ma:1", Music.serverUrl("http://ma:1/", "http://x:8123"))
        val paused = EntityState("media_player.a", "paused", org.json.JSONObject().put("media_duration", 264).put("media_position", 30.4))
        assertEquals(30 to 264, Music.position(paused, 0L)); assertNull(Music.position(states["media_player.a"], 0L))
        assertEquals(2, Music.queueItems("""[{"queue_item_id":"a","name":"X - Y","duration":200},{"queue_item_id":"b","media_item":{"name":"Z"}},{"name":"sans id"}]""")!!.size)
        assertEquals(1, Music.queueItems("""{"result":[{"queue_item_id":"a","name":"n"}]}""")!!.size); assertNull(Music.queueItems("Authentication required"))
        assertTrue(Music.isPlayer(states["media_player.a"]!!.attrs)); assertFalse(Music.isPlayer(org.json.JSONObject()))
    }

    @Test fun postersFromWhatIsPlaying() {
        assertEquals("dQw4w9WgXcQ", Posters.youtubeId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=3"))
        assertEquals("dQw4w9WgXcQ", Posters.youtubeId("https://youtu.be/dQw4w9WgXcQ")); assertEquals("dQw4w9WgXcQ", Posters.youtubeId("dQw4w9WgXcQ"))
        assertNull(Posters.youtubeId("library://track/2510")); assertNull(Posters.youtubeId(""))
        assertEquals("https://i.ytimg.com/vi/abc/hq720.jpg", Posters.youtubeThumb("abc"))
        assertEquals("https://static.tvmaze.com/a.jpg", Posters.fromTvmaze("""{"name":"X","image":{"medium":"http://static.tvmaze.com/a.jpg"}}"""))
        assertEquals("", Posters.fromTvmaze("""{"name":"X","image":null}""")); assertEquals("", Posters.fromTvmaze(null))
        assertEquals("https://x/600x600bb.jpg", Posters.fromItunes("""{"results":[{"artworkUrl100":"https://x/100x100bb.jpg"}]}""")); assertEquals("", Posters.fromItunes("""{"results":[]}"""))
        assertEquals("https://image.tmdb.org/t/p/w342/p.jpg", Posters.fromTmdb("""{"results":[{"poster_path":null},{"poster_path":"/p.jpg"}]}"""))
        assertEquals("https://image.tmdb.org/t/p/w780/b.jpg", Posters.fromTmdb("""{"results":[{"poster_path":"/p.jpg","backdrop_path":"/b.jpg"}]}"""))
        assertEquals("https://i/h.jpg", Posters.fromYoutube("""{"items":[{"snippet":{"thumbnails":{"default":{"url":"https://i/d.jpg"},"high":{"url":"https://i/h.jpg"}}}}]}"""))
        assertEquals("https://i.ytimg.com/vi/AbCdEfGh1jk/hq720.jpg", Posters.fromYoutubePage("""x{"videoRenderer":{"videoId":"AbCdEfGh1jk","thumbnail":{}}}"""))
        assertEquals("https://i.ytimg.com/vi/AbCdEfGh1jk/hq720.jpg", Posters.fromYoutubePage("a videoId\\x22:\\x22AbCdEfGh1jk b")); assertEquals("", Posters.fromYoutubePage("rien"))
        assertEquals("https://i.ytimg.com/vi/AbCdEfGh1jk/hq720.jpg", Posters.fromYoutube("""{"items":[{"id":{"videoId":"AbCdEfGh1jk"},"snippet":{"thumbnails":{"high":{"url":"https://i/h.jpg"}}}}]}"""))
        fun st(vararg kv: Pair<String, Any>) = EntityState("media_player.tv", "playing", org.json.JSONObject().apply { for ((k, v) in kv) put(k, v) })
        // Une série : on cherche la série, pas le titre de l'épisode. De la musique : l'artiste avec la chanson.
        assertEquals("Les Rives", Posters.what(st("media_title" to "Épisode 12", "media_series_title" to "Les Rives", "media_content_type" to "tvshow")).term)
        assertEquals("GROUPE La Chanson", Posters.what(st("media_title" to "La Chanson", "media_artist" to "GROUPE", "media_content_type" to "music")).term)
        assertTrue(Posters.canTurnOff(st("supported_features" to 450487))); assertFalse(Posters.canTurnOff(st("supported_features" to 152461 - 256))); assertFalse(Posters.canTurnOff(st()))
        // Apple TV : pas de type de contenu, mais une application qui n'est pas de la musique = vidéo.
        assertTrue(Posters.what(st("media_title" to "x", "app_name" to "ICI TOU.TV", "app_id" to "ca.radio-canada.toutv")).video)
        assertFalse(Posters.what(st("media_title" to "x", "app_name" to "Music", "app_id" to "com.apple.TVMusic")).video)
        assertEquals("Titre Chaîne", Posters.what(st("media_title" to "Titre", "media_artist" to "Chaîne", "app_name" to "YouTube", "app_id" to "com.google.ios.youtube")).term)
        assertTrue(Posters.what(st("media_title" to "x", "app_name" to "YouTube")).youtube); assertFalse(Posters.what(st("media_title" to "x", "app_name" to "Tou.tv")).youtube)
    }

    @Test fun liveTvGivesTheChannelAndTriesTheSeriesAlone() {
        fun fibe(title: String, code: String) = EntityState("media_player.tv", "playing", org.json.JSONObject().put("media_title", title).put("media_content_id", code)
            .put("media_content_type", "video").put("app_name", "Télé Fibe").put("app_id", "CA.BELL.FIBEREMOTE"))
        val w = Posters.what(fibe("Les Rives - Épisode 4", "RDSHD"))
        assertEquals(listOf("Les Rives - Épisode 4", "Les Rives"), w.terms); assertEquals("RDS", w.channel)
        // Une série d'un seul mot, un deux-points, un tiret long : la série est cherchée aussi.
        assertEquals(listOf("Orbite : la panne", "Orbite"), Posters.What("Orbite : la panne", "", "", "Télé Fibe", "X", true).terms)
        assertEquals(listOf("Orbite: la panne", "Orbite"), Posters.What("Orbite: la panne", "", "", "Télé Fibe", "X", true).terms)
        assertEquals(listOf("Orbite — La panne", "Orbite"), Posters.What("Orbite — La panne", "", "", "Télé Fibe", "X", true).terms)
        // Un match n'a pas de série ; une heure ou un mot composé n'est pas un épisode.
        assertEquals(listOf("Coupe - Rouges contre Bleus"), Posters.What("Coupe - Rouges contre Bleus", "", "", "Télé Fibe", "RDSHD", true).terms)
        assertEquals(listOf("Hockey : Rouges c. Bleus"), Posters.What("Hockey : Rouges c. Bleus", "", "", "Télé Fibe", "RDSHD", true).terms)
        assertEquals(listOf("Le 18:30 régional"), Posters.What("Le 18:30 régional", "", "", "Télé Fibe", "X", true).terms)
        assertEquals(listOf("Peut-être demain"), Posters.What("Peut-être demain", "", "", "Télé Fibe", "X", true).terms)
        assertEquals(listOf("Le sport au grand air"), Posters.what(fibe("Le sport au grand air", "RDSHD")).terms)
    }

    @Test fun channelsHaveALogoOrAPlate() {
        assertEquals("RDS 2", Channels.name("RDS2HD")); assertEquals("TVA Sports", Channels.name("TVASP")); assertEquals("Noovo", Channels.name("NVQB")); assertEquals("TVA", Channels.name("TVAQH"))
        assertEquals("MétéoMédia", Channels.name("MET-Q")); assertEquals("MétéoMédia", Channels.name("MET-QHD")); assertEquals("Télé-Québec", Channels.name("TEL"))
        // Un logo connu : l'adresse du fichier, puis le nom à dessiner si l'image ne vient pas.
        val rds = Channels.logo("RDSHD")
        assertTrue(rds.substringBefore('#').endsWith("/canada/rds-ca.png")); assertEquals("RDS", Channels.plateName(rds))
        assertTrue(Channels.isLogo(rds)); assertTrue(Channels.isFile(rds)); assertFalse(Channels.isPlate(rds))
        for ((code, file) in listOf("TVASH" to "tva-sports", "ICIQH" to "ici-tele", "MET-Q" to "meteo-media", "TVAQH" to "tva")) assertTrue(code, Channels.logo(code).substringBefore('#').endsWith("/$file-ca.png"))
        // Sans logo connu : une plaque au nom de la chaîne, jamais un fichier deviné.
        for ((code, name) in listOf("NVQB" to "Noovo", "TEL" to "Télé-Québec", "ZZTVHD" to "ZZTV")) {
            val p = Channels.logo(code)
            assertTrue(code, Channels.isPlate(p) && Channels.isLogo(p) && !Channels.isFile(p)); assertEquals(name, Channels.plateName(p))
        }
        assertEquals("Super Écran 1", Channels.plateName("https://raw.githubusercontent.com/tv-logo/tv-logos/main/countries/canada/x-ca.png#Super+%C3%89cran+1")); assertEquals("", Channels.plateName("https://x/y.png"))
        // Nom et numéro saisis dans les réglages : ils passent avant la table ; le nom donne aussi le logo.
        val before = Channels.custom
        Channels.custom = { org.json.JSONObject("""{"RDS":{"name":"","number":"99"},"TVAQH":{"name":"TVA Québec","number":"98"},"QQQ":{"name":"Super Écran 1"}}""") }
        assertEquals("RDS  ·  chaîne 99", Channels.label("RDSHD").replace("channel", "chaîne")); assertEquals("TVA Québec", Channels.name("TVAQH")); assertEquals("", Channels.number("NVQB"))
        assertTrue(Channels.logo("QQQHD").substringBefore('#').endsWith("/super-ecran-1-ca.png"))
        // Un nom à soi que la collection ne connaît pas : le logo du code reste, avec le nom choisi.
        assertTrue(Channels.logo("TVAQH").substringBefore('#').endsWith("/tva-ca.png")); assertEquals("TVA Québec", Channels.plateName(Channels.logo("TVAQH")))
        Channels.custom = before
        assertEquals("RDS", Channels.label("RDSHD"))
        // Pas des chaînes : une adresse, un identifiant YouTube, une piste de bibliothèque.
        for (id in listOf("library://track/1", "dQw4w9WgXcQ", "", "https://x/y")) { assertEquals("", Channels.name(id)); assertEquals("", Channels.logo(id)) }
        assertFalse(Channels.isLogo("https://image.tmdb.org/t/p/w780/b.jpg")); assertTrue(Channels.isLogo("teams:a|b"))
    }

    @Test fun scoresFromATeamTrackerSensor() {
        fun sensor(state: String, vararg kv: Pair<String, Any>) = EntityState("sensor.mtl", state, org.json.JSONObject().apply {
            put("team_abbr", "MTL"); put("team_name", "Canadiens"); put("team_logo", "https://l/mtl.png"); put("team_score", "2"); put("team_homeaway", "home")
            put("opponent_abbr", "COL"); put("opponent_name", "Avalanche"); put("opponent_logo", "https://l/col.png"); put("opponent_score", "1")
            put("date", "2026-11-15T00:00Z"); put("league", "NHL"); put("clock", "12:34 - 2nd")
            for ((k, v) in kv) put(k, v)
        })
        val start = 1794700800000L // 2026-11-15T00:00Z
        val live = Scores.game(sensor("IN"))!!
        // Visiteur à gauche, équipe locale à droite.
        assertEquals("COL", live.away.abbr); assertEquals("MTL", live.home.abbr); assertEquals("1 – 2", Scores.score(live)); assertEquals(start, live.startsAt)
        assertTrue(Scores.line(live).startsWith("COL 1 – 2 MTL")); assertTrue(Scores.line(live).contains("12:34 - 2nd"))
        assertEquals("@", Scores.score(Scores.game(sensor("PRE"))!!)); assertNull(Scores.game(sensor("NOT_FOUND"))); assertNull(Scores.game(null))
        // À venir : montré 12 h avant ; terminé : encore 8 h ; en cours : toujours.
        val pre = Scores.game(sensor("PRE"))!!; val post = Scores.game(sensor("POST"))!!
        assertTrue(Scores.visible(pre, start - 2 * 3_600_000L)); assertFalse(Scores.visible(pre, start - 20 * 3_600_000L))
        assertTrue(Scores.visible(post, start + 4 * 3_600_000L)); assertFalse(Scores.visible(post, start + 20 * 3_600_000L)); assertTrue(Scores.visible(live, 0))
        // L'équipe suivie joue à l'étranger : elle passe à gauche.
        assertEquals("MTL", Scores.game(sensor("IN", "team_homeaway" to "away"))!!.away.abbr)
        assertEquals(1, Scores.active(listOf("a", "b"), mapOf("a" to sensor("IN"), "b" to sensor("IN")), 0).size)
    }

    @Test fun twoTeamsOfTheSameLeagueGiveTheirLogos() {
        fun league(name: String, vararg t: Pair<String, String>) = Sports.parse(org.json.JSONObject().put("sports", org.json.JSONArray().put(org.json.JSONObject().put("leagues",
            org.json.JSONArray().put(org.json.JSONObject().put("teams", org.json.JSONArray().apply {
                for ((nick, full) in t) put(org.json.JSONObject().put("team", org.json.JSONObject().put("name", nick).put("displayName", full)
                    .put("logos", org.json.JSONArray().put(org.json.JSONObject().put("href", "https://l/$nick.png")))))
            }))))).toString(), name)
        val all = league("nhl", "Canadiens" to "Montreal Canadiens", "Rangers" to "New York Rangers", "Avalanche" to "Colorado Avalanche", "Senators" to "Ottawa Senators", "Stars" to "Dallas Stars") +
            league("mlb", "Rangers" to "Texas Rangers", "Blue Jays" to "Toronto Blue Jays")
        fun logos(title: String) = Sports.match(title, all)?.let { it.first.logo.substringAfterLast('/') to it.second.logo.substringAfterLast('/') }
        assertEquals("Avalanche.png" to "Canadiens.png", logos("Avalanche @ Canadiens"))
        assertEquals("Canadiens.png" to "Rangers.png", logos("Hockey LNH : Canadiens c. Rangers"))
        assertEquals("Senators.png" to "Canadiens.png", logos("Sénateurs d'Ottawa contre le Canadien de Montréal"))
        // Rangers existe dans deux ligues : l'autre équipe du titre dit laquelle.
        assertEquals("https://l/Rangers.png", Sports.match("Blue Jays - Rangers", all)!!.second.logo); assertEquals("mlb", Sports.match("Blue Jays - Rangers", all)!!.second.league)
        // Une seule équipe, ou un mot courant : pas de logos.
        assertNull(logos("Les Canadiens en rafale")); assertNull(logos("Dancing with the Stars")); assertNull(logos("Une heure de sport inventée"))
        assertTrue(Sports.pairUrl(all[0], all[1]).startsWith("teams:https://l/Canadiens.png|"))
    }

    @Test fun todaysConsumptionFromACounter() {
        val midnight = 100L
        // Relevé une fois par jour : l'ajout du dernier relevé.
        val daily = Energy.recent(listOf(Energy.Point(10, 3027.0), Energy.Point(60, 3094.0), Energy.Point(130, 3159.0), Energy.Point(140, 3159.0)), midnight)!!
        assertEquals(65.0, daily.value, 1e-9); assertFalse(daily.sinceMidnight)
        // Suivi en continu : la hausse depuis minuit.
        val live = Energy.recent(listOf(Energy.Point(90, 10.0), Energy.Point(110, 11.0), Energy.Point(120, 12.5), Energy.Point(130, 14.0)), midnight)!!
        assertEquals(4.0, live.value, 1e-9); assertTrue(live.sinceMidnight)
        assertNull(Energy.recent(listOf(Energy.Point(0, 3117.0)), midnight))
        assertEquals("42 kWh", Energy.format(42.0, "kWh").replace('\u00a0', ' '))
    }

    @Test fun dailyStatisticsAreParsed() {
        val arr = org.json.JSONArray("""[{"start":1794373200000,"end":1794459600000,"change":65.0},{"start":"2026-11-12T05:00:00+00:00","change":-3},{"start":1,"sum":4}]""")
        val d = Energy.daily(arr)
        assertEquals(2, d.size)
        assertEquals(65.0, d[0].v, 1e-9)
        assertEquals(1794373200000L, d[0].t)
        // Une baisse (compteur remis à zéro) ne donne pas de consommation négative.
        assertEquals(0.0, d[1].v, 1e-9)
        assertEquals(0, Energy.daily(null).size)
        assertEquals(2, Energy.distinct(listOf(Energy.Point(0, 1.0), Energy.Point(1, 1.0), Energy.Point(2, 3.0))))
    }

    @Test fun aBackupIsDueAfterAWeek() {
        val week = 7 * day
        assertTrue(Backups.due(0, 1_800_000_000_000L))
        assertFalse(Backups.due(1_800_000_000_000L - week + hour, 1_800_000_000_000L))
        assertTrue(Backups.due(1_800_000_000_000L - week, 1_800_000_000_000L))
    }

    // ---- 2026.11.12 : contrôles dessinés, pastille de fumée

    @Test fun coverDrawingFollowsPosition() {
        assertEquals(1f, ControlMath.covered(0f, 0.07f), 0.001f)
        assertEquals(0.07f, ControlMath.covered(100f, 0.07f), 0.001f)
        assertEquals(100f, ControlMath.blindPosition(10f, 10f, 210f), 0.01f)
        assertEquals(0f, ControlMath.blindPosition(400f, 10f, 210f), 0.01f)
        assertEquals(25f, ControlMath.blindPosition(160f, 10f, 210f), 0.01f)
        // Rideau : symétrique autour du centre, fermé au centre, ouvert aux bords.
        assertEquals(0f, ControlMath.curtainPosition(100f, 0f, 200f), 0.01f)
        assertEquals(50f, ControlMath.curtainPosition(50f, 0f, 200f), 0.01f)
        assertEquals(50f, ControlMath.curtainPosition(150f, 0f, 200f), 0.01f)
        assertEquals(100f, ControlMath.curtainPosition(-20f, 0f, 200f), 0.01f)
    }

    @Test fun thermostatArcAndSteps() {
        // Plein ouest (180°) = milieu de l'arc ; à droite du cadran, rien.
        assertEquals(0.5f, ControlMath.arcFraction(-100f, 0f)!!, 0.001f)
        assertNull(ControlMath.arcFraction(100f, 0f))
        assertTrue(ControlMath.arcFraction(-60f, 80f)!! < 0.1f)   // bas à gauche : minimum
        assertTrue(ControlMath.arcFraction(-60f, -80f)!! > 0.9f)  // haut à gauche : maximum
        assertEquals(21.5, ControlMath.snap(21.4, 0.5, 5.0, 30.0), 0.0001)
        assertEquals(30.0, ControlMath.snap(44.0, 0.5, 5.0, 30.0), 0.0001)
        assertEquals(0xFFFF0000.toInt(), ControlMath.mix(0xFFFF0000.toInt(), 0xFF0000FF.toInt(), 0f))
    }

    @Test fun curtainOrBlind() {
        fun cover(id: String, dc: String?, name: String = "x") =
            EntityState(id, "closed", JSONObject().put("friendly_name", name).apply { dc?.let { put("device_class", it) } })
        assertTrue(Present.isCurtain("cover.a", cover("cover.a", "curtain")))
        assertFalse(Present.isCurtain("cover.a", cover("cover.a", "shade")))
        assertTrue(Present.isCurtain("cover.rideaux_x", cover("cover.rideaux_x", null)))
        assertFalse(Present.isCurtain("cover.store_x", cover("cover.store_x", null, "Store 1")))
        val full = EntityState("cover.a", "open", JSONObject().put("supported_features", 15).put("current_position", 40))
        assertTrue(Present.coverCan(full, 8)); assertEquals(40, Present.coverPosition(full))
        val basic = EntityState("cover.b", "open", JSONObject().put("supported_features", 3))
        assertFalse(Present.coverCan(basic, 4)); assertFalse(Present.coverCan(basic, 8)); assertEquals(100, Present.coverPosition(basic))
    }

    @Test fun smokeChip() {
        fun det(id: String, dc: String, on: Boolean) = EntityState(id, if (on) "on" else "off", JSONObject().put("device_class", dc))
        val room = Room("r", "Couloir").apply { entities.add(RoomEntity("binary_sensor.s")); entities.add(RoomEntity("binary_sensor.co")) }
        fun chip(smoke: Boolean, co: Boolean) = Present.chips(room, mapOf(
            "binary_sensor.s" to det("binary_sensor.s", "smoke", smoke), "binary_sensor.co" to det("binary_sensor.co", "carbon_monoxide", co))).single { it.kind == "smoke" }
        assertEquals(0, chip(false, false).level)
        assertEquals(2, chip(true, false).level)
        assertEquals(2, chip(false, true).level)
        assertEquals("smoke", Present.chipKind("binary_sensor.s", det("binary_sensor.s", "smoke", false)))
        assertTrue(Present.isHeaderSensor("binary_sensor.s", det("binary_sensor.s", "smoke", false)))
    }

    @Test fun artistPhoto() {
        assertEquals(listOf("Earth, Wind & Fire", "Earth"), Posters.artistNames("Earth, Wind & Fire"))
        assertEquals(listOf("Loud feat. Lary Kidd", "Loud"), Posters.artistNames("Loud feat. Lary Kidd"))
        assertEquals(listOf("Daniel Bélanger"), Posters.artistNames(" Daniel Bélanger "))
        val json = """{"data":[{"name":"Daniel","picture_xl":"https://x/artist/aaa/1000.jpg"},{"name":"Daniel Belanger","picture_xl":"https://x/artist/bbb/1000.jpg"}]}"""
        assertEquals("https://x/artist/bbb/1000.jpg", Posters.fromDeezerArtist(json, "Daniel Bélanger"))
        assertEquals("", Posters.fromDeezerArtist(json, "Quelqu'un d'autre"))
        // Silhouette grise de Deezer : pas une photo.
        assertEquals("", Posters.fromDeezerArtist("""{"data":[{"name":"Inconnu","picture_xl":"https://x/artist//1000.jpg"}]}""", "Inconnu"))
        assertEquals("", Posters.fromDeezerArtist(null, "x"))
    }

    @Test fun thermostatChip() {
        val heat = EntityState("climate.a", "heat", JSONObject().put("current_temperature", 19.5).put("temperature", 21).put("hvac_action", "heating"))
        val off = EntityState("climate.b", "off", JSONObject().put("current_temperature", 18.5))
        assertEquals("19,5\u00A0°C → 21\u00A0°C".replace(',', java.text.DecimalFormatSymbols(I18n.locale).decimalSeparator), Present.climateChip(heat))
        assertEquals("70\u00A0°F", Present.degrees(70.0, "°F")); assertEquals("20°", Present.degrees(20.0, ""))
        assertTrue(Present.climateChip(off).startsWith("18"))
        val room = Room("r", "Chambre").apply { entities.add(RoomEntity("climate.a")); entities.add(RoomEntity("climate.b")) }
        val chips = Present.chips(room, mapOf("climate.a" to heat, "climate.b" to off))
        assertEquals(listOf("climate.a", "climate.b"), chips.filter { it.kind == "climate" }.map { it.entity })
        assertTrue(chips.none { it.kind == "temp" })
        assertTrue(Present.isHeaderSensor("climate.a", heat))
    }

    @Test fun openCoversChip() {
        fun cover(id: String, dc: String, open: Boolean) = EntityState(id, if (open) "open" else "closed", JSONObject().put("device_class", dc))
        val room = Room("r", "Cuisine").apply { listOf("cover.s1", "cover.s2", "cover.r1").forEach { entities.add(RoomEntity(it)) } }
        fun chip(s1: Boolean, s2: Boolean, r1: Boolean) = Present.chips(room, mapOf("cover.s1" to cover("cover.s1", "shade", s1),
            "cover.s2" to cover("cover.s2", "shade", s2), "cover.r1" to cover("cover.r1", "curtain", r1))).firstOrNull { it.kind == "cover" }
        assertNull(chip(false, false, false))                       // rien d'ouvert : pas de pastille
        assertTrue(chip(true, true, false)!!.text.startsWith("2 "))
        assertEquals(R.drawable.ic_curtain, chip(false, false, true)!!.icon)
        assertTrue(chip(true, false, true)!!.text.startsWith("2 "))
    }

    @Test fun temperatureThenHumidityThenThermostat() {
        val room = Room("r", "Salon").apply { listOf("climate.a", "sensor.h", "sensor.t").forEach { entities.add(RoomEntity(it)) } }
        val chips = Present.chips(room, mapOf(
            "climate.a" to EntityState("climate.a", "heat", JSONObject().put("current_temperature", 20).put("temperature", 21)),
            "sensor.h" to EntityState("sensor.h", "45", JSONObject().put("device_class", "humidity")),
            "sensor.t" to EntityState("sensor.t", "20", JSONObject().put("device_class", "temperature").put("friendly_name", "Salon"))))
        assertEquals(listOf("temp", "hum", "climate"), chips.map { it.kind })
    }

    @Test fun sectionKeysAreKnown() {
        assertEquals(16, SECTIONS.size); assertEquals(SECTIONS.size, SECTIONS.distinct().size)
        assertTrue(listOf("lists", "music", "weather", "agenda", "morning", "bell").all { it in SECTIONS })
    }

    @Test fun railPages() {
        assertEquals(1, Rail.pages(0)); assertEquals(1, Rail.pages(10)); assertEquals(2, Rail.pages(11)); assertEquals(2, Rail.pages(15))
        assertEquals((0 until 10).toList(), Rail.range(0, 15).toList())
        assertEquals((10 until 15).toList(), Rail.range(1, 15).toList())
        assertEquals(0, Rail.pageOf(9)); assertEquals(1, Rail.pageOf(10))
    }

    @Test fun scoreDurations() {
        fun game(state: String, start: Long) = Scores.Game(state, Scores.Side("A", "", "", "1"), Scores.Side("B", "", "", "2"), "", start, "", "")
        val start = 100 * 3_600_000L
        // Réglage « 3 h avant » : un match dans 5 heures ne s'affiche pas encore ; avec 12 h (défaut), oui.
        assertFalse(Scores.visible(game("PRE", start), start - 5 * 3_600_000L, before = 3, after = 8))
        assertTrue(Scores.visible(game("PRE", start), start - 5 * 3_600_000L))
        // Réglage « 4 h après le début » : le pointage final disparaît plus tôt.
        assertFalse(Scores.visible(game("POST", start), start + 6 * 3_600_000L, before = 12, after = 4))
        assertTrue(Scores.visible(game("POST", start), start + 6 * 3_600_000L, before = 12, after = 24))
    }

    @Test fun safetyAlarmSteps() {
        assertEquals("smoke", SafetyAlarm.kind("binary_sensor.a", "smoke"))
        assertEquals("co", SafetyAlarm.kind("binary_sensor.a", "carbon_monoxide"))
        assertEquals("leak", SafetyAlarm.kind("binary_sensor.a", "moisture"))
        assertEquals("gas", SafetyAlarm.kind("binary_sensor.a", "gas"))
        // Le titre de l'écran rouge nomme ce qui sonne vraiment, le plus dangereux d'abord.
        assertEquals("Gaz détecté", SafetyAlarm.title(listOf("gas")))
        assertEquals("Monoxyde de carbone détecté", SafetyAlarm.title(listOf("leak", "gas", "co")))
        assertEquals("Fumée détectée", SafetyAlarm.title(listOf("co", "smoke")))
        assertEquals("Fuite d'eau détectée", SafetyAlarm.title(listOf("leak")))
        assertNull(SafetyAlarm.kind("binary_sensor.a", "door")); assertNull(SafetyAlarm.kind("sensor.a", "smoke"))
        val ringing = HashSet<String>(); val silenced = HashSet<String>()
        assertTrue(SafetyAlarm.step("d", true, ringing, silenced))    // se déclenche : sonne
        assertFalse(SafetyAlarm.step("d", true, ringing, silenced))   // encore en alerte : pas une nouvelle alarme
        silenced.addAll(ringing); ringing.clear()                     // « Arrêter la sonnerie »
        assertFalse(SafetyAlarm.step("d", true, ringing, silenced))   // toujours en alerte : reste silencieux
        assertFalse(SafetyAlarm.step("d", false, ringing, silenced))  // retour au calme
        assertTrue(silenced.isEmpty())
        assertTrue(SafetyAlarm.step("d", true, ringing, silenced))    // nouvelle alerte : resonne
    }

    @Test fun bulkActions() {
        fun e(id: String, st: String) = EntityState(id, st, JSONObject())
        assertTrue(Present.bulkNeeded("light.a", e("light.a", "on"))); assertFalse(Present.bulkNeeded("light.a", e("light.a", "off")))
        assertTrue(Present.bulkNeeded("cover.a", e("cover.a", "open"))); assertFalse(Present.bulkNeeded("cover.a", e("cover.a", "closed")))
        assertTrue(Present.bulkNeeded("lock.a", e("lock.a", "unlocked"))); assertFalse(Present.bulkNeeded("lock.a", e("lock.a", "locked")))
        assertFalse(Present.bulkNeeded("light.a", e("light.a", "unavailable"))); assertFalse(Present.bulkNeeded("light.a", null))
        assertNull(Present.bulkLabel("door")); assertNull(Present.bulkLabel("window"))
    }

    @Test fun healthChips() {
        val list = Health.parse("""[["Bouton Salon",10],["Tablette Mur",12],["Serrure",-1],["PIR",14]]""", "tablette mur")
        assertEquals(listOf("Serrure", "Bouton Salon", "PIR"), list.map { it.name })   // la tablette elle-même ne compte pas
        assertEquals("battery", Health.batteryChip(list)!!.kind); assertNull(Health.batteryChip(emptyList()))
        assertTrue(Health.parse(null).isEmpty()); assertTrue(Health.parse("pas du json").isEmpty())
        assertTrue("<= 20" in Health.template(20))
        val room = Room("r", "Maison").apply { for (id in listOf("light.a", "light.b", "media_player.tv", "camera.c", "light.hidden")) entities.add(RoomEntity(id)) }
        val states = room.entities.associate { it.id to EntityState(it.id, if (it.id == "light.b") "on" else "unavailable", JSONObject()) }
        // Les lecteurs et les caméras ne comptent pas, ni un appareil décoché de la vue d'ensemble.
        assertEquals(listOf("light.a"), Health.offline(room, states, setOf("light.hidden")).map { it.id })
        assertNull(Health.offlineChip(0)); assertEquals(1, Health.offlineChip(2)!!.level)
    }

    @Test fun familyNotes() {
        val cal = java.util.Calendar.getInstance().apply { set(2026, 10, 15, 9, 30, 0); set(java.util.Calendar.MILLISECOND, 0) }
        val now = cal.timeInMillis
        val midnight = FamilyNotes.until("today", now)
        // « Jusqu'à minuit » : la nuit qui suit ; « demain soir » : un jour de plus ; « sans fin » : 0.
        assertEquals((24 - 9) * 3_600_000L - 30 * 60_000L, midnight - now)
        assertEquals(86_400_000L, FamilyNotes.until("tomorrow", now) - midnight)
        assertEquals(0L, FamilyNotes.until("forever", now))
        val list = listOf(FamilyNotes.Note(1, "Ancienne", "A", now - 3_600_000L, midnight), FamilyNotes.Note(2, "Sans fin", "", now - 60_000L, 0L),
            FamilyNotes.Note(3, "Échue", "", now - 2 * 86_400_000L, now - 1))
        // Les notes échues disparaissent ; la plus récente d'abord.
        assertEquals(listOf(2L, 1L), FamilyNotes.valid(list, now).map { it.id })
        assertEquals(listOf(2L), FamilyNotes.valid(list, midnight).map { it.id })
        // Aller-retour par le stockage, et texte nettoyé.
        assertEquals(listOf("Ancienne", "Sans fin", "Échue"), FamilyNotes.parse(FamilyNotes.toJson(list).toString()).map { it.text })
        assertTrue(FamilyNotes.parse("pas du json").isEmpty())
        assertEquals("Souper à 18 h", FamilyNotes.clean("  Souper\n à   18 h "))
        assertEquals(FamilyNotes.MAX_LENGTH, FamilyNotes.clean("x".repeat(500)).length)
    }

    @Test fun unlockNeedsConfirmation() {
        fun e(st: String) = EntityState("lock.a", st, JSONObject())
        assertTrue(Present.wouldUnlock("lock.a", e("locked")))
        // Verrouiller, ou toucher autre chose qu'une serrure, ne demande rien.
        assertFalse(Present.wouldUnlock("lock.a", e("unlocked"))); assertFalse(Present.wouldUnlock("lock.a", e("unavailable")))
        assertFalse(Present.wouldUnlock("light.a", EntityState("light.a", "locked", JSONObject()))); assertFalse(Present.wouldUnlock("lock.a", null))
    }

    @Test fun historyAxis() {
        val pts = listOf(Energy.Point(0, 20.4), Energy.Point(1, 21.9), Energy.Point(2, 19.8))
        assertEquals(19.8 to 21.9, Energy.range(pts))
        val (lo, hi) = Energy.axis(19.8, 21.9)
        assertTrue(lo <= 19.8 && hi >= 21.9 && lo > 15 && hi < 26)       // l'axe serre la courbe, il ne part pas de zéro
        val (a, b) = Energy.axis(21.0, 21.0)
        assertTrue(b - a >= 2)                                            // une valeur constante garde un axe lisible
    }

    @Test fun vacuumRooms() {
        val attrs = JSONObject().put("selected_map", "Carte 2").put("rooms", JSONObject()
            .put("Carte 1", org.json.JSONArray().put(JSONObject().put("id", 9).put("name", "Garage")))
            .put("Carte 2", org.json.JSONArray().put(JSONObject().put("id", 2).put("name", "Bureau")).put(JSONObject().put("id", 7).put("name", "Séjour")).put(JSONObject().put("name", "Sans numéro"))))
        assertEquals(listOf(2 to "Bureau", 7 to "Séjour"), Present.vacuumRooms(EntityState("vacuum.a", "docked", attrs)))
        // Sans carte sélectionnée : la première ; un autre aspirateur : rien.
        attrs.remove("selected_map")
        assertEquals(listOf(9 to "Garage"), Present.vacuumRooms(EntityState("vacuum.a", "docked", attrs)))
        assertTrue(Present.vacuumRooms(EntityState("vacuum.b", "docked", JSONObject())).isEmpty()); assertTrue(Present.vacuumRooms(null).isEmpty())
    }

    @Test fun birthdaysAndNight() {
        // Un prénom devient « Bonne fête, … » ; un titre qui parle déjà d'anniversaire reste tel quel.
        assertEquals("Bonne fête, Léa", HomeCare.birthdayText(" Léa "))
        assertEquals("Joyeux anniversaire!", HomeCare.birthdayText("Joyeux anniversaire!"))
        assertEquals("Fête de Hugo", HomeCare.birthdayText("Fête de Hugo"))
        val cals = listOf("calendar.maisonnee", "calendar.les_anniversaires")
        assertEquals("calendar.les_anniversaires", HomeCare.birthdayCalendar("", cals))
        assertEquals("", HomeCare.birthdayCalendar("none", cals)); assertEquals("", HomeCare.birthdayCalendar("", listOf("calendar.maisonnee")))
        assertEquals("calendar.maisonnee", HomeCare.birthdayCalendar("calendar.maisonnee", cals))
        // Raccourci du soir : reconnu à son nom en automatique, ou choisi, ou jamais.
        assertTrue(HomeCare.isNightShortcut("", "script.bonne_nuit", "Bonne nuit")); assertFalse(HomeCare.isNightShortcut("", "scene.soir_de_match", "Soir de match"))
        assertTrue(HomeCare.isNightShortcut("", "script.goodnight", "Good night")); assertFalse(HomeCare.isNightShortcut("", "scene.movie_night", "Soirée cinéma"))
        assertFalse(HomeCare.isNightShortcut("none", "script.bonne_nuit", "Bonne nuit")); assertTrue(HomeCare.isNightShortcut("scene.x", "scene.x", "Cinéma"))
        // Ce qui reste à régler.
        fun e(id: String, st: String, dc: String = "") = EntityState(id, st, JSONObject().apply { if (dc.isNotEmpty()) put("device_class", dc) })
        val room = Room("r", "Maison").apply { for (id in listOf("light.a", "light.b", "lock.a", "lock.b", "binary_sensor.w", "binary_sensor.d", "binary_sensor.m")) entities.add(RoomEntity(id)) }
        val n = HomeCare.night(room, mapOf("light.a" to e("light.a", "on"), "light.b" to e("light.b", "off"), "lock.a" to e("lock.a", "unlocked"), "lock.b" to e("lock.b", "locked"),
            "binary_sensor.w" to e("binary_sensor.w", "on", "window"), "binary_sensor.d" to e("binary_sensor.d", "off", "door"), "binary_sensor.m" to e("binary_sensor.m", "on", "motion")))
        assertEquals(listOf("light.a"), n.lights.map { it.id }); assertEquals(listOf("lock.a"), n.locks.map { it.id }); assertEquals(listOf("binary_sensor.w"), n.openings.map { it.id })
        assertTrue(n.fixable); assertFalse(n.clear)
        // Une serrure sans état n'est pas « verrouillée » : il faut que les deux l'aient dit.
        assertFalse(HomeCare.night(room, mapOf("light.b" to e("light.b", "off"), "lock.b" to e("lock.b", "locked"))).clear)
        assertTrue(HomeCare.night(room, mapOf("light.b" to e("light.b", "off"), "lock.a" to e("lock.a", "locked"), "lock.b" to e("lock.b", "locked"))).clear)
    }

    @Test fun trackedAppliances() {
        // Au repos ou au travail, quelle que soit la casse ; les états d'un four LG et d'une imprimante Bambu.
        for (s in listOf("idle", "Inactive", "initial", "finish", "off", "unavailable", "cleaning_is_done")) assertFalse(s, Trackers.active(s))
        for (s in listOf("running", "preheating", "cooking_in_progress", "Lavage", "pause")) assertTrue(s, Trackers.active(s))
        assertFalse(Trackers.active(null))
        assertEquals("Cooking in progress", Trackers.stateText("cooking_in_progress").let { if (it == "Cuisson") "Cooking in progress" else it })
        assertEquals("Lavage", Trackers.stateText("Lavage"))
        // Temps restant : heures, minutes, secondes, ou heure de fin.
        fun e(st: String, unit: String = "") = EntityState("sensor.x", st, JSONObject().apply { if (unit.isNotEmpty()) put("unit_of_measurement", unit) })
        assertEquals(75, Trackers.remainingMinutes(e("1.25", "h"), 0)); assertEquals(25, Trackers.remainingMinutes(e("25", "min"), 0)); assertEquals(2, Trackers.remainingMinutes(e("120", "s"), 0))
        assertEquals(90, Trackers.remainingMinutes(e("2026-11-15T17:00:00+00:00"), 1794756600000L))   // 15 h 30 UTC
        assertNull(Trackers.remainingMinutes(e("0", "min"), 0)); assertNull(Trackers.remainingMinutes(e("unknown"), 0)); assertNull(Trackers.remainingMinutes(null, 0))
        assertEquals("25 min", Trackers.remainingText(25)); assertEquals("1 h 15", Trackers.remainingText(75)); assertEquals("2 h", Trackers.remainingText(120))
        // Configuration : sans entité d'état, l'appareil est ignoré ; sans pièce et au travail, il fait une pastille.
        val list = Trackers.parse(org.json.JSONArray().put(JSONObject().put("name", "Laveuse").put("icon", "🧺").put("entity", "sensor.w").put("remaining", "sensor.r"))
            .put(JSONObject().put("name", "Imprimante").put("entity", "sensor.p").put("progress", "sensor.pp").put("room", "bureau")).put(JSONObject().put("name", "Vide")))
        assertEquals(listOf("Laveuse", "Imprimante"), list.map { it.name })
        val states = mapOf("sensor.w" to e("Lavage"), "sensor.r" to e("25", "min"), "sensor.p" to e("running"), "sensor.pp" to e("50", "%"))
        val chips = Trackers.chips(list, states, 0)
        assertEquals(1, chips.size); assertTrue(chips[0].text.startsWith("🧺 Laveuse : Lavage")); assertTrue("25 min" in chips[0].text)
        // En anglais : pas d'espace avant les deux-points, et le temps restant se dit dans l'autre sens.
        try { I18n.apply("en"); assertEquals("🧺 Laveuse: Lavage · 25 min left", Trackers.chips(list, states, 0)[0].text) } finally { I18n.apply("fr") }
        assertEquals("🧺 Laveuse : Lavage · reste 25 min", Trackers.chips(list, states, 0)[0].text)
        assertTrue(Trackers.chips(list, mapOf("sensor.w" to e("Inactive")), 0).isEmpty())
        assertTrue("50 %" in Trackers.statusLine(list[1], states, 0))
    }

    @Test fun vacuumMaintenance() {
        val list = Health.parseWear("""[["Dusty","Filtre",8],["Dusty","Avertissement de niveau d'eau bas",-1],["Robbie","Brosse latérale",3]]""")
        assertEquals(listOf(-1, 3, 8), list.map { it.pct })
        assertTrue(Health.wearChip(list)!!.text.contains("2")); assertTrue(Health.wearChip(list.filter { it.device == "Dusty" })!!.text.endsWith("Dusty"))
        assertNull(Health.wearChip(emptyList())); assertTrue(Health.parseWear(null).isEmpty())
        assertTrue("<= 10" in Health.wearTemplate(10))
    }

    @Test fun cockpitSkinIsListedAndCutsItsCorners() {
        assertTrue("cockpit" in Skin.keys)
        Skin.use("cockpit"); assertTrue(Skin.tileCut > 0f); assertTrue(Skin.gauges)
        Skin.use("homekit"); assertEquals(0f, Skin.tileCut); assertFalse(Skin.gauges)
    }

    @Test fun dialsPlaceValuesOnTheirScales() {
        assertEquals(0f, Dial.temperature(null, "°C")); assertEquals(0.5f, Dial.temperature(5.0, "°C"), 0.001f); assertEquals(0.5f, Dial.temperature(41.0, "°F"), 0.001f)
        assertEquals(1f, Dial.temperature(60.0, "°C")); assertEquals(0f, Dial.temperature(-50.0, "°C"))
        assertEquals(2.4, Dial.kilowatts(2400.0, "W")!!, 0.001); assertEquals(2.4, Dial.kilowatts(2.4, "kW")!!, 0.001); assertNull(Dial.kilowatts(null, "W"))
        assertEquals(0.24f, Dial.level(2.4, 0.0, 10.0), 0.001f); assertEquals(1f, Dial.level(250.0, 0.0, 100.0)); assertEquals(0f, Dial.level(null, 0.0, 1.0))
        assertEquals(150f, Dial.angle(0f)); assertEquals(270f, Dial.angle(0.5f)); assertEquals(390f, Dial.angle(2f))
    }

    @Test fun cockpitTilesDrawASwitchOnlyWhenTheSkinAsks() {
        Skin.use("cockpit"); assertTrue(Skin.tile(true, 0).toggle); assertTrue(Skin.tile(false, 0).toggle); assertTrue(Skin.tile(true, 0).dot != 0)
        Skin.use("homekit"); assertFalse(Skin.tile(true, 0).toggle)
    }

    @Test fun launchSequenceIsForScenesOnly() {
        assertTrue(Launch.applies("scene.x")); assertFalse(Launch.applies("script.x")); assertFalse(Launch.applies("button.x")); assertFalse(Launch.applies("light.x"))
        val scene = EntityState("scene.x", "on", org.json.JSONObject().put("entity_id", org.json.JSONArray(listOf("light.a", "cover.b"))))
        assertEquals(listOf("light.a", "cover.b"), Launch.targets(scene)); assertTrue(Launch.targets(null).isEmpty())
        val t = Launch.template("scene.soir")
        assertTrue(t.contains("state_attr('scene.soir', 'entity_id')")); assertTrue(t.contains("expand(")); assertTrue(t.endsWith("{{ ns.r | tojson }}"))
        // Un script, ou un identifiant qui n'en est pas un, ne donne aucun modèle.
        assertEquals("", Launch.template("script.bonne_nuit")); assertEquals("", Launch.template("scene.x') }}{{ 1")); assertEquals("", Launch.template(""))
    }

    @Test fun launchSequenceReadsTheAnswerAndComparesWithTheStart() {
        val rows = Launch.parseRows("""[["light.a","Plafonnier","on","255/None/None"],["lock.b","Serrure","locked","None/None/None"],
            ["light.a","Plafonnier","on","255/None/None"],["cover.c","","open","None/60/None"]]""")
        assertEquals(listOf("light.a", "lock.b", "cover.c"), rows.map { it.id })
        assertEquals("cover.c", rows[2].name); assertEquals("open#None/60/None", rows[2].print)
        assertTrue(Launch.parseRows(null).isEmpty()); assertTrue(Launch.parseRows("pas du json").isEmpty())
        // Même empreinte que le modèle pour un appareil que la tablette suit déjà.
        assertEquals("on#255/None/None", Launch.print(EntityState("light.a", "on", org.json.JSONObject().put("brightness", 255).put("current_position", org.json.JSONObject.NULL))))
        assertEquals("open#None/60/None", Launch.print(EntityState("cover.c", "open", org.json.JSONObject().put("current_position", 60))))
        assertEquals(listOf("a", "b"), Launch.rows(listOf("a", "b")))
        assertEquals(16, Launch.rows((1..16).map { "n$it" }).size)
        val many = Launch.rows((1..20).map { "n$it" })
        assertEquals(Launch.MAX_ROWS, many.size); assertTrue(many.last().startsWith("+ 5"))
        assertTrue(Launch.litAt(1) > Launch.litAt(0)); assertTrue(Launch.total(6) > Launch.litAt(5)); assertTrue(Launch.total(0) < 2000)
    }

    @Test fun radarPlacesRoomsInsideTheCircleAndFadesBehindTheSweep() {
        for (n in 1..15) for (i in 0 until n) { val (a, d) = Radar.place(i, n); assertTrue(a in 0f..360f); assertTrue(d in 0.4f..0.9f) }
        assertTrue(Radar.place(0, 4).first != Radar.place(1, 4).first)
        assertEquals(1f, Radar.glow(90f, 90f), 0.001f); assertTrue(Radar.glow(90f, 100f) > Radar.glow(90f, 300f)); assertTrue(Radar.glow(90f, 80f) >= 0.3f)
    }

    @Test fun radarCountsWhatIsOnOpenAndUnlocked() {
        val room = Room("r", "Salon").apply { entities.addAll(listOf(RoomEntity("light.a"), RoomEntity("lock.b"), RoomEntity("binary_sensor.c"))) }
        val calm = Room("q", "Bureau").apply { entities.add(RoomEntity("light.z")) }
        fun st(id: String, s: String, dc: String = "") = id to EntityState(id, s, org.json.JSONObject().put("device_class", dc))
        val states = mapOf(st("light.a", "on"), st("lock.b", "unlocked"), st("binary_sensor.c", "on", "door"), st("light.z", "off"))
        val s = Radar.scan(listOf(room, calm), states)
        assertEquals(1, s.lights); assertEquals(1, s.open); assertEquals(1, s.unlocked); assertEquals(1, s.locks)
        assertEquals(listOf("Salon"), s.blips.map { it.name }); assertTrue(s.blips[0].alert)
        assertEquals(3, Radar.lines(s).size)
        val quiet = Radar.scan(listOf(calm), states)
        assertTrue(quiet.blips.isEmpty()); assertEquals(1, Radar.lines(quiet).size)
    }

    @Test fun dashboardKeepsTheHouseSystemsInPlace() {
        val lock = Present.Chip(1, "Verrouillé", kind = "lock"); val power = Present.Chip(2, "2,4 kW", kind = "energy"); val window = Present.Chip(3, "Fenêtre ouverte", 1, "window")
        val out = Present.standing(listOf(power, window, lock), setOf("light", "lock", "door", "window"))
        assertEquals(listOf("light", "lock", "door", "window", "energy"), out.map { it.kind })
        assertEquals(0, out[0].level); assertEquals(1, out[3].level); assertEquals("Verrouillé", out[1].text)
        // Une maison sans porte suivie n'a pas de voyant « Portes » ; sans détecteur, pas de voyant de fumée inventé.
        assertEquals(listOf("lock", "energy"), Present.standing(listOf(power, lock), setOf("lock", "smoke")).map { it.kind })
        // Tout est verrouillé : la pastille « Verrouillé » est filtrée sur l'accueil, mais le voyant « Serrures » reste, éteint.
        assertEquals(listOf("lock", "energy"), Present.standing(listOf(power), setOf("lock")).map { it.kind }); assertEquals(0, Present.standing(listOf(power), setOf("lock"))[0].level)
        assertTrue(Present.standing(emptyList(), emptySet()).isEmpty())
    }

    @Test fun segmentDigitsLightTheRightBars() {
        assertEquals(0b0000110, Segments.mask('1')); assertEquals(0b1111111, Segments.mask('8')); assertEquals(0b0111111, Segments.mask('0')); assertEquals(0, Segments.mask(':'))
        assertEquals(10, ('0'..'9').map { Segments.mask(it) }.distinct().size)
        assertTrue(Segments.width(':') < Segments.width('8'))
    }

    @Test fun radarAddsScoresAndWhatIsPlaying() {
        val g = Scores.Game("IN", Scores.Side("MTL", "Canadiens", "", "2"), Scores.Side("TOR", "Maple Leafs", "", "1"), "12:04", 0L, "NHL", "")
        val lines = Radar.extras(listOf(g, g, g), "Blue in Green · Miles Davis")
        assertEquals(3, lines.size); assertTrue(lines[0].startsWith("MTL 2 – 1 TOR")); assertTrue(lines[2].endsWith("Blue in Green · Miles Davis"))
        assertTrue(Radar.extras(emptyList(), " ").isEmpty())
    }

    @Test fun masterCautionLightsForUnseenRedAlertsOnly() {
        assertEquals(false to emptySet<String>(), Present.caution(emptySet(), emptySet()))
        assertEquals(true to emptySet<String>(), Present.caution(setOf("Serrure bloquée"), emptySet()))
        // Vue : le voyant s'éteint tant que rien de nouveau n'arrive.
        assertEquals(false to setOf("Serrure bloquée"), Present.caution(setOf("Serrure bloquée"), setOf("Serrure bloquée")))
        assertEquals(true to setOf("Serrure bloquée"), Present.caution(setOf("Serrure bloquée", "Fumée détectée"), setOf("Serrure bloquée")))
        // L'alerte disparaît puis revient : elle rallume le voyant.
        val (_, still) = Present.caution(emptySet(), setOf("Serrure bloquée")); assertTrue(still.isEmpty())
        assertTrue(Present.caution(setOf("Serrure bloquée"), still).first)
    }

    @Test fun powerDialKnowsWhenAPeakIsRunning() {
        val peaks = listOf(1000L to 2000L, 5000L to 6000L)
        assertFalse(Dial.inPeak(peaks, 999)); assertTrue(Dial.inPeak(peaks, 1000)); assertTrue(Dial.inPeak(peaks, 1999)); assertFalse(Dial.inPeak(peaks, 2000))
        assertTrue(Dial.inPeak(peaks, 5500)); assertFalse(Dial.inPeak(emptyList(), 1500))
    }

    @Test fun checkAfterAShortcutFollowsTheSwitchThenTheName() {
        fun check(on: List<String> = emptyList(), off: List<String> = emptyList(), night: String = "", depart: String = "", id: String, name: String) = HomeCare.checkAfter(on, off, night, depart, id, name)
        // D'office pour « Bonne nuit », reconnu par son nom ; pas pour les autres.
        assertTrue(check(id = "script.bonne_nuit", name = "Bonne nuit")); assertFalse(check(id = "scene.match", name = "Soir de match"))
        // L'interrupteur l'emporte dans les deux sens.
        assertTrue(check(on = listOf("scene.match"), id = "scene.match", name = "Soir de match"))
        assertFalse(check(off = listOf("script.bonne_nuit"), id = "script.bonne_nuit", name = "Bonne nuit"))
        assertTrue(check(on = listOf("script.depart", "scene.match"), id = "script.depart", name = "Départ"))
        // Anciens réglages encore respectés : raccourci de départ choisi, résumé du soir coupé ou attribué à un autre raccourci.
        assertTrue(check(depart = "script.depart", id = "script.depart", name = "Départ"))
        assertFalse(check(night = "none", id = "script.bonne_nuit", name = "Bonne nuit")); assertTrue(check(night = "script.x", id = "script.x", name = "Routine"))
        assertFalse(check(id = "", name = ""))
    }

    @Test fun aShortcutRunElsewhereIsNoticedOnceItsMarkChanges() {
        val scene = EntityState("scene.nuit", "2026-11-17T22:00:00+00:00", org.json.JSONObject())
        assertEquals("2026-11-17T22:00:00+00:00", HomeCare.activation("scene.nuit", scene))
        assertEquals("", HomeCare.activation("scene.nuit", EntityState("scene.nuit", "unknown", org.json.JSONObject())))
        val script = EntityState("script.nuit", "off", org.json.JSONObject().put("last_triggered", "2026-11-17T22:00:05+00:00"))
        assertEquals("2026-11-17T22:00:05+00:00", HomeCare.activation("script.nuit", script))
        assertEquals("", HomeCare.activation("script.nuit", EntityState("script.nuit", "on", org.json.JSONObject())))
        // La première lecture ne compte pas, ni une marque identique, ni une marque devenue inconnue.
        assertFalse(HomeCare.activated(null, "a")); assertFalse(HomeCare.activated("a", "a")); assertFalse(HomeCare.activated("a", ""))
        assertTrue(HomeCare.activated("a", "b")); assertTrue(HomeCare.activated("", "b"))
    }

    @Test fun aLockThatDoesNotAnswerLightsTheLockChip() {
        val room = Room("r", "Entrée").apply { entities.addAll(listOf(RoomEntity("lock.a"), RoomEntity("lock.b"))) }
        fun st(id: String, s: String) = id to EntityState(id, s, org.json.JSONObject())
        fun lock(a: String, b: String) = Present.chips(room, mapOf(st("lock.a", a), st("lock.b", b))).first { it.kind == "lock" }
        assertEquals(0, lock("locked", "locked").level)
        assertEquals(1, lock("locked", "unknown").level); assertEquals(1, lock("unavailable", "locked").level)
        assertTrue(lock("unknown", "unavailable").text.startsWith("2"))
        // Une serrure déverrouillée ou bloquée passe avant.
        assertEquals(2, lock("jammed", "unknown").level); assertTrue(lock("unlocked", "unknown").text != lock("locked", "unknown").text)
    }

    @Test fun launchSequenceReadsTheStatesASceneAsksFor() {
        val cfg = org.json.JSONObject("""{"id":"soir","name":"Soir","entities":{"light.a":"off","lock.b":"locked",
            "light.c":{"state":"on","brightness":120},"media_player.tv":{"state":"off"},"switch.d":true,"sensor.e":{}}}""")
        assertEquals(mapOf("light.a" to "off", "lock.b" to "locked", "light.c" to "on", "media_player.tv" to "off", "switch.d" to "on"), Launch.wanted(cfg))
        assertTrue(Launch.wanted(null).isEmpty()); assertTrue(Launch.wanted(org.json.JSONObject("""{"name":"x"}""")).isEmpty())
        // « OK » seulement si l'appareil y est vraiment : une lumière restée allumée n'est pas « faite ».
        assertTrue(Launch.reached("off", "off")); assertFalse(Launch.reached("off", "on")); assertFalse(Launch.reached("off", "unavailable"))
        assertTrue(Launch.reached("locked", "locked")); assertFalse(Launch.reached("locked", "unknown")); assertFalse(Launch.reached("locked", "locking"))
        assertTrue(Launch.reached("off", "standby")); assertFalse(Launch.reached("on", "standby"))
    }

    @Test fun checkWindowSaysWhatIsLeftAndWhatWasSettled() {
        assertEquals("3 choses à régler · 1 réglée", HomeCare.summaryHeader(3, 1)); assertEquals("1 chose à régler", HomeCare.summaryHeader(1, 0))
        assertEquals("2 choses à régler · 2 réglées", HomeCare.summaryHeader(2, 2)); assertEquals("Tout est réglé", HomeCare.summaryHeader(0, 3))
        assertEquals("Tout est réglé", HomeCare.summaryHeader(0, 0))
        assertEquals("2 lumières éteintes · 1 serrure verrouillée", HomeCare.doneText(2, 1, 0)); assertEquals("1 lumière éteinte", HomeCare.doneText(1, 0, 0))
        assertEquals("1 ouverture fermée", HomeCare.doneText(0, 0, 1)); assertEquals("", HomeCare.doneText(0, 0, 0))
        assertEquals(60, HomeCare.SUMMARY_SECONDS)
    }

    @Test fun priorityHomeFollowsTheDay() {
        fun at(hour: Int) = HomeFlow.moment(hour * 60, false)
        assertEquals(HomeFlow.EVENING, at(4)); assertEquals(HomeFlow.MORNING, at(5)); assertEquals(HomeFlow.MORNING, at(9))
        assertEquals(HomeFlow.DAY, at(10)); assertEquals(HomeFlow.DAY, at(18)); assertEquals(HomeFlow.EVENING, at(19)); assertEquals(HomeFlow.EVENING, at(23))
        // Les mêmes cartes à chaque moment, dans un autre ordre ; seule la carte du soir s'ajoute.
        val day = HomeFlow.order(HomeFlow.DAY, false)
        assertEquals(day.toSet(), HomeFlow.order(HomeFlow.MORNING, false).toSet()); assertEquals(day.toSet() + "night", HomeFlow.order(HomeFlow.EVENING, false).toSet())
        assertEquals("weather", HomeFlow.order(HomeFlow.MORNING, false)[1]); assertEquals("night", HomeFlow.order(HomeFlow.EVENING, false)[1])
        // Ordre figé : toujours celui de la journée.
        assertEquals(day, HomeFlow.order(HomeFlow.EVENING, true)); assertEquals(day, HomeFlow.order(HomeFlow.MORNING, true))
    }

    @Test fun priorityHomeSeparatesWhatNeedsActionFromInformation() {
        fun chip(text: String, level: Int, kind: String) = Present.Chip(0, text, level, kind)
        val chips = listOf(chip("9 allumées", 1, "light"), chip("2 stores ouverts", 0, "cover"), chip("Porte ouverte", 1, "door"), chip("2,4 kW", 0, "energy"),
            chip("Fumée détectée", 2, "smoke"), chip("2 piles faibles", 1, "battery"), chip("Serrure sans réponse", 1, "lock"), chip("Laveuse à vider", 1, "custom"), chip("Recyclage demain", 0, "collect"))
        fun place(list: List<Present.Chip>) = HomeFlow.place(list, HomeFlow.parseRules("")) { _, _ -> true }
        // La plus grave d'abord, puis la sécurité avant le reste ; les lumières allumées restent de l'information.
        assertEquals(listOf("Fumée détectée", "Serrure sans réponse", "Porte ouverte", "2 piles faibles", "Laveuse à vider"), place(chips).cards.map { it.chip.text })
        assertEquals(listOf("9 allumées", "2 stores ouverts", "2,4 kW", "Recyclage demain"), place(chips).info.map { it.text })
        assertTrue(place(emptyList()).cards.isEmpty()); assertEquals(3, HomeFlow.MAX_ATTENTION)
        assertEquals("Salon, Cuisine", HomeFlow.rooms(listOf("Salon", "Cuisine"))); assertEquals("", HomeFlow.rooms(emptyList()))
        assertEquals("Salon, Cuisine, Bureau et 1 autre pièce", HomeFlow.rooms(listOf("Salon", "Cuisine", "Bureau", "Garage")))
        assertEquals("Salon, Cuisine, Bureau et 3 autres pièces", HomeFlow.rooms(listOf("Salon", "Cuisine", "Bureau", "a", "b", "c")))
    }

    @Test fun priorityHomePlanIsReadTolerantly() {
        val d = HomeFlow.DEFAULT
        for (bad in listOf("", "pas du json", "{}", """{"morning":{"from":12},"day":{"from":8}}""")) {
            val p = HomeFlow.parsePlan(bad)
            assertEquals(listOf(5 * 60, 10 * 60, 19 * 60), p.moments.map { it.start })
            assertEquals(d.find(HomeFlow.EVENING)!!.cards, p.find(HomeFlow.EVENING)!!.cards)
        }
        val p = HomeFlow.parsePlan("""{"v":2,"morning":{"from":6,"cards":["weather","inconnue","weather","notes"]},"day":{"from":9,"cards":[]},"evening":{"from":21}}""")
        assertEquals(listOf(HomeFlow.MORNING to 6 * 60, HomeFlow.DAY to 9 * 60, HomeFlow.EVENING to 21 * 60), p.moments.map { it.id to it.start })
        assertEquals(listOf("weather", "notes"), p.find(HomeFlow.MORNING)!!.cards); assertTrue(p.find(HomeFlow.DAY)!!.cards.isEmpty()); assertEquals(d.find(HomeFlow.EVENING)!!.cards, p.find(HomeFlow.EVENING)!!.cards)
        // Aller-retour par le texte enregistré.
        val again = HomeFlow.parsePlan(HomeFlow.planJson(p).toString())
        assertEquals(p.moments.map { listOf(it.id, it.start, it.cards) }, again.moments.map { listOf(it.id, it.start, it.cards) })
        // Les heures choisies décident du moment ; le soir dure jusqu'au matin.
        fun at(hour: Int) = HomeFlow.moment(hour * 60, false, p)
        assertEquals(HomeFlow.EVENING, at(5)); assertEquals(HomeFlow.MORNING, at(6)); assertEquals(HomeFlow.DAY, at(9))
        assertEquals(HomeFlow.DAY, at(20)); assertEquals(HomeFlow.EVENING, at(21)); assertEquals(HomeFlow.EVENING, at(0))
        assertEquals(listOf("weather", "notes"), HomeFlow.order(HomeFlow.MORNING, false, p)); assertTrue(HomeFlow.order(HomeFlow.MORNING, true, p).isEmpty())
        assertTrue(HomeFlow.CARDS.containsAll(d.moments.flatMap { it.cards }))
    }

    @Test fun anOpenDoorBecomesACardOnlyAfterTheDelay() {
        val now = 1_800_000_000_000L
        assertFalse(HomeFlow.overdue(now - 60_000, now, 5)); assertTrue(HomeFlow.overdue(now - 5 * 60_000, now, 5)); assertTrue(HomeFlow.overdue(now - 60_000, now, 0))
        // Moment inconnu (mode démo) : compte comme ancien, sans durée affichée.
        assertTrue(HomeFlow.overdue(0, now, 30)); assertEquals("", HomeFlow.since(0, now))
        assertEquals("", HomeFlow.since(now - 30_000, now)); assertEquals("depuis 40 min", HomeFlow.since(now - 40 * 60_000, now))
        assertEquals("depuis 2 h", HomeFlow.since(now - 150 * 60_000, now)); assertEquals("depuis 3 jours", HomeFlow.since(now - 3 * 1440 * 60_000L - 5, now))
    }

    @Test fun duplicatedDeviceNamesAreTidied() {
        assertEquals("Porte du séchoir", Present.tidyName("Séchoir Porte du séchoir"))
        assertEquals("Porte du Sechoir", Present.tidyName("séchoir Porte du Sechoir"))
        assertEquals("Capteur du salon bleu", Present.tidyName("Salon bleu Capteur du salon bleu"))
        // Rien à retirer : pas de répétition, nom trop court, ou il ne resterait qu'un mot.
        for (n in listOf("Lumière Armoire Atelier", "Plafonnier", "Salon Salon", "TV du Salon", "Le chat et le chien")) assertEquals(n, Present.tidyName(n))
        val re = RoomEntity("binary_sensor.x")
        assertEquals("Porte du séchoir", Present.displayName(re, EntityState("binary_sensor.x", "on", org.json.JSONObject().put("friendly_name", "Séchoir Porte du séchoir")), "Cuisine"))
    }

    @Test fun onlyDoorsThatLeadOutsideAlertByDefault() {
        // Portes qui donnent sur l'extérieur, d'après la pièce ou le nom.
        assertTrue(HomeFlow.alertByDefault("door", "Entrée", "Porte")); assertTrue(HomeFlow.alertByDefault("door", "Garage", "Porte latérale"))
        assertTrue(HomeFlow.alertByDefault("door", "Salle à manger", "Porte patio")); assertTrue(HomeFlow.alertByDefault("door", "Kitchen", "Back door"))
        // Portes intérieures, électroménagers et placards : jamais.
        assertFalse(HomeFlow.alertByDefault("door", "Salle de bain", "Porte de la salle de bain")); assertFalse(HomeFlow.alertByDefault("door", "Chambre principale", "Porte"))
        assertFalse(HomeFlow.alertByDefault("door", "Cuisine", "Porte du réfrigérateur")); assertFalse(HomeFlow.alertByDefault("door", "Entrée", "Porte du placard"))
        assertFalse(HomeFlow.alertByDefault("door", "Cuisine", "Fridge Door")); assertFalse(HomeFlow.alertByDefault("door", "Courrier", "Porte"))
        // Une fenêtre alerte, où qu'elle soit.
        assertTrue(HomeFlow.alertByDefault("window", "Chambre principale", "Fenêtre")); assertTrue(HomeFlow.alertByDefault("window", "Cuisine", "Fenêtre cuisine"))
        // Le choix fait à la main l'emporte, dans les deux sens.
        assertTrue(HomeFlow.alerts("a", "door", "Salon", "Porte", listOf("a"), emptyList())); assertFalse(HomeFlow.alerts("b", "window", "Salon", "Fenêtre", emptyList(), listOf("b")))
        assertFalse(HomeFlow.alerts("c", "door", "Salon", "Porte", emptyList(), emptyList())); assertTrue(HomeFlow.alerts("d", "door", "Garage", "Porte", emptyList(), emptyList()))
    }

    @Test fun attentionRulesPlaceEachChip() {
        fun chip(text: String, level: Int, kind: String) = Present.Chip(0, text, level, kind)
        val chips = listOf(chip("9 allumées", 1, "light"), chip("Déverrouillé", 1, "lock"), chip("2 portes ouvertes", 1, "door"), chip("Aucune fumée", 0, "smoke"),
            chip("2 piles faibles", 1, "battery"), chip("Pointe en cours", 2, "peak"), chip("Recyclage demain", 0, "collect"), chip("Imprimante", 0, "tracker"))
        val d = HomeFlow.parseRules("", 7)
        assertEquals(HomeFlow.KINDS.toSet(), d.keys); assertEquals(HomeFlow.Rule(HomeFlow.AMBER, 7), d["door"]); assertEquals(HomeFlow.Rule(HomeFlow.RED, 0), d["smoke"])
        assertEquals(HomeFlow.Rule(HomeFlow.INFO, 0), d["light"])
        // Règles d'origine : comme avant ce réglage ; la pointe en cours reste rouge et passe devant.
        val p = HomeFlow.place(chips, d) { _, _ -> true }
        assertEquals(listOf("Pointe en cours", "Déverrouillé", "2 portes ouvertes", "2 piles faibles"), p.cards.map { it.chip.text })
        assertEquals(listOf(true, false, false, false), p.cards.map { it.red })
        assertEquals(listOf("9 allumées", "Recyclage demain", "Imprimante"), p.info.map { it.text })
        // Réglages de l'utilisateur : lumières en carte, piles masquées, serrure en rouge, collecte en carte, valeurs abîmées ignorées.
        val r = HomeFlow.parseRules("""{"light":{"level":"amber","delay":30},"battery":{"level":"hidden"},"lock":{"level":"red"},"collect":{"level":"amber"},"door":{"level":"??","delay":-4},"zzz":{"level":"red"}}""", 7)
        assertEquals(HomeFlow.Rule(HomeFlow.AMBER, 30), r["light"]); assertEquals(HomeFlow.Rule(HomeFlow.AMBER, 0), r["door"]); assertFalse(r.containsKey("zzz"))
        val q = HomeFlow.place(chips, r) { c, delay -> c.kind != "light" || delay <= 10 }
        assertEquals(listOf("Déverrouillé", "Pointe en cours", "2 portes ouvertes", "Recyclage demain"), q.cards.map { it.chip.text })
        assertTrue(q.cards[0].red); assertFalse(q.cards[3].red)
        // Les lumières n'ont pas encore attendu leur délai : ligne d'information. Les piles ne sont nulle part.
        assertEquals(listOf("9 allumées", "Imprimante"), q.info.map { it.text })
        // La fumée détectée, elle, reste une alerte rouge en tête.
        assertEquals("Fumée détectée !", HomeFlow.place(listOf(chip("Déverrouillé", 1, "lock"), chip("Fumée détectée !", 2, "smoke")), d) { _, _ -> true }.cards[0].chip.text)
        assertEquals(r, HomeFlow.parseRules(HomeFlow.rulesJson(r).toString(), 7))
        assertEquals(d, HomeFlow.parseRules("pas du json", 7))
    }

    @Test fun homeCardsCanBeSplitAddedAndTuned() {
        // Ancien réglage (sans version) : l'agenda suivait la météo ; il est ajouté à sa suite. Un réglage récent est gardé tel quel.
        val old = HomeFlow.parsePlan("""{"day":{"from":10,"cards":["notes","weather","cameras"]}}""")
        assertEquals(listOf("notes", "weather", "agenda", "cameras"), old.find(HomeFlow.DAY)!!.cards)
        val new = HomeFlow.parsePlan("""{"v":2,"day":{"from":10,"cards":["weather","room:salon","entity:light.a","camera:camera.b","room:","inconnue","energy","music"]}}""")
        assertEquals(listOf("weather", "room:salon", "entity:light.a", "camera:camera.b", "energy", "music"), new.find(HomeFlow.DAY)!!.cards)
        assertEquals(new.find(HomeFlow.DAY)!!.cards, HomeFlow.parsePlan(HomeFlow.planJson(new).toString()).find(HomeFlow.DAY)!!.cards)
        assertTrue(HomeFlow.isCard("agenda")); assertTrue(HomeFlow.isCard("room:x")); assertFalse(HomeFlow.isCard("entity:")); assertFalse(HomeFlow.isCard("plan"))
        for (m in HomeFlow.DEFAULT.moments) assertTrue(m.cards.let { it.indexOf("agenda") == it.indexOf("weather") + 1 })
        val o = HomeFlow.Options("""{"agenda":{"days":2,"lines":4},"night":{"locks":true},"room:salon":{"hide":["cover","lock"]}}""")
        assertEquals(2, o.int("agenda", "days", 0)); assertEquals(5, o.int("weather", "days", 5)); assertTrue(o.bool("night", "locks", false)); assertTrue(o.bool("night", "allOff", true))
        assertEquals(listOf("cover", "lock"), o.list("room:salon", "hide")); assertTrue(o.list("room:autre", "hide").isEmpty())
        assertEquals(5, HomeFlow.Options("abîmé").int("weather", "days", 5))
        assertEquals("light", HomeFlow.roomGroup("light")); assertEquals("switch", HomeFlow.roomGroup("input_boolean")); assertEquals("other", HomeFlow.roomGroup("vacuum"))
        assertTrue(HomeFlow.ROOM_GROUPS.contains(HomeFlow.roomGroup("fan")))
        // Agenda : aujourd'hui seulement, aujourd'hui et demain, ou tout.
        val noon = java.util.Calendar.getInstance().apply { set(2026, 10, 21, 12, 0, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis
        val day = 86_400_000L; val ev = listOf(noon + 3_600_000, noon + day, noon + 3 * day)
        assertEquals(1, HomeFlow.within(ev, 1, noon) { it }.size); assertEquals(2, HomeFlow.within(ev, 2, noon) { it }.size)
        assertEquals(3, HomeFlow.within(ev, 7, noon) { it }.size); assertEquals(3, HomeFlow.within(ev, 0, noon) { it }.size)
    }

    @Test fun newsCardMergesFeedsByDate() {
        fun h(src: String, title: String, date: Long) = HomeFlow.Headline(src, title, "", date)
        val a = "A" to listOf(h("A", "Marché samedi", 300), h("A", "Travaux", 100), h("A", "Sans date", 0))
        val b = "B" to listOf(h("B", "Tempête", 400), h("B", "marché samedi ", 250), h("B", "Hockey", 200))
        val all = HomeFlow.headlines(listOf(a, b), 10)
        assertEquals(listOf("Tempête", "Marché samedi", "Hockey", "Travaux", "Sans date"), all.map { it.title })
        assertEquals(listOf("B", "A", "B"), HomeFlow.headlines(listOf(a, b), 3).map { it.source })
        assertTrue(HomeFlow.headlines(emptyList(), 5).isEmpty()); assertEquals(1, HomeFlow.headlines(listOf(a), 0).size)
        assertTrue(HomeFlow.isCard("news"))
    }

    @Test fun normalStateAppliesToEveryChip() {
        fun st(id: String, state: String, dc: String = "") = id to EntityState(id, state, org.json.JSONObject().put("device_class", dc))
        val room = Room("r", "Salon")
        for (id in listOf("light.a", "light.b", "light.c", "cover.a", "cover.b", "binary_sensor.d", "binary_sensor.w", "binary_sensor.w2")) room.entities.add(RoomEntity(id))
        val states = mapOf(st("light.a", "on"), st("light.b", "off"), st("light.c", "unavailable"), st("cover.a", "open"), st("cover.b", "closed"),
            st("binary_sensor.d", "off", "door"), st("binary_sensor.w", "on", "window"), st("binary_sensor.w2", "on", "window"))
        fun texts(normalOn: Set<String>) = Present.chips(room, states, normalOn).filter { it.kind in Present.NORMAL_KINDS }.associate { it.kind to it.text }
        // D'origine : ce qui est allumé ou ouvert ; rien pour la porte fermée.
        assertEquals(mapOf("light" to "1 allumée", "window" to "2 fenêtres ouvertes", "cover" to "1 store ouvert"), texts(emptySet()))
        // État normal « allumé / ouvert » : les écarts seulement ; les fenêtres, toutes ouvertes, n'ont plus de pastille.
        assertEquals(mapOf("light" to "1 éteinte", "door" to "Porte fermée", "cover" to "1 store fermé"), texts(Present.NORMAL_KINDS.toSet()))
        // Un type à la fois, sans toucher aux autres.
        assertEquals(mapOf("light" to "1 allumée", "window" to "2 fenêtres ouvertes", "cover" to "1 store fermé"), texts(setOf("cover")))
        assertTrue(Present.atRest("cover", states["cover.b"])); assertFalse(Present.atRest("cover", states["cover.a"]))
        assertTrue(Present.atRest("light", states["light.b"])); assertFalse(Present.atRest("light", states["light.c"])); assertFalse(Present.atRest("door", null))
    }

    @Test fun cardSizesShareRows() {
        val f = 1f; val h = 0.5f; val t = 1f / 3f
        assertEquals(1f, HomeFlow.width("")); assertEquals(1f, HomeFlow.width("full")); assertEquals(h, HomeFlow.width("half")); assertEquals(t, HomeFlow.width("third"))
        // Pleine largeur : toujours seule. Deux moitiés ou trois tiers par rangée ; ce qui ne tient plus passe à la suivante.
        assertEquals(listOf(listOf(0), listOf(1, 2), listOf(3)), HomeFlow.rows(listOf(f, h, h, f)))
        assertEquals(listOf(listOf(0, 1, 2), listOf(3)), HomeFlow.rows(listOf(t, t, t, t)))
        assertEquals(listOf(listOf(0, 1), listOf(2, 3), listOf(4)), HomeFlow.rows(listOf(h, t, h, h, h)))
        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), HomeFlow.rows(listOf(h, f, t)))
        assertTrue(HomeFlow.rows(emptyList()).isEmpty())
        assertEquals("half", HomeFlow.Options("""{"energy":{"size":"half"}}""").str("energy", "size")); assertEquals("", HomeFlow.Options("").str("energy", "size"))
    }

    @Test fun posterSearchKeepsOnlyTheRightTitle() {
        // Même titre malgré la casse, les accents, la ponctuation et l'article ; un titre plus long de peu passe aussi.
        assertTrue(Posters.sameTitle("Bon matin", "Bon, Matin !")); assertTrue(Posters.sameTitle("Le grand atelier", "Grand Atelier"))
        assertTrue(Posters.sameTitle("Grande traversée Pacífico", "Grande traversée")); assertTrue(Posters.sameTitle("Éliane à l'échelle des géants", "Eliane a l'echelle des geants"))
        // Un titre voisin n'est pas le bon.
        assertFalse(Posters.sameTitle("Minutes 12", "12 for 12")); assertFalse(Posters.sameTitle("Minutes 12", "Minutes")); assertFalse(Posters.sameTitle("Coupe Ardent", "Ardent's Academy"))
        assertFalse(Posters.sameTitle("Le Boréal matin", "Boréal")); assertFalse(Posters.sameTitle("", "Rien")); assertFalse(Posters.sameTitle("Happy Harbour", "Happy"))
        // « œ » et « oe », « & » et « et », les chiffres romains, l'année : le même titre. Une suite, elle, n'est pas le premier film.
        assertTrue(Posters.sameTitle("Cœur de pierre", "Coeur de pierre")); assertTrue(Posters.sameTitle("Sœurs", "SOEURS")); assertTrue(Posters.sameTitle("Max et Lou", "Max & Lou")); assertTrue(Posters.sameTitle("Max and Lou", "Max & Lou"))
        assertTrue(Posters.sameTitle("Le Grand Passage II", "Le Grand Passage 2")); assertTrue(Posters.sameTitle("Le Grand Passage (1999)", "Le grand passage"))
        assertFalse(Posters.sameTitle("Le Grand Passage", "Le Grand Passage 2")); assertFalse(Posters.sameTitle("Le Grand Passage III", "Le Grand Passage")); assertFalse(Posters.sameTitle("Le Grand Passage 2", "Le Grand Passage 3"))
        assertFalse(Posters.sameTitle("Le Grand Passage", "Le Grand Passage 2 : le retour"))
        // Un titre qui n'est pas en lettres latines se compare aussi ; deux titres différents ne se confondent pas.
        assertTrue(Posters.sameTitle("千の海", "千の海")); assertFalse(Posters.sameTitle("千の海", "百の山")); assertFalse(Posters.sameTitle("!!!", "???")); assertTrue(Posters.sameTitle("Море", "МОРЕ"))
        // Un seul mot se reconnaît quand c'est tout le titre, pas comme début d'un autre.
        assertTrue(Posters.sameTitle("Orbite", "ORBITE")); assertFalse(Posters.sameTitle("Orbite", "Orbite fatale"))
        val json = """{"results":[
            {"media_type":"person","name":"Bon Matin","profile_path":"/x.jpg","poster_path":"/person.jpg"},
            {"media_type":"movie","title":"Matin","poster_path":"/autre.jpg","popularity":90},
            {"media_type":"movie","title":"Bon matin","backdrop_path":"/film.jpg","popularity":50,"original_language":"en"},
            {"media_type":"tv","name":"Bon, matin !","backdrop_path":"/serie.jpg","popularity":3,"origin_country":["CA"],"original_language":"fr"}]}"""
        // Sur une chaîne de télé, la série l'emporte sur le film du même titre ; ailleurs, la production d'ici.
        assertEquals("https://image.tmdb.org/t/p/w780/serie.jpg", Posters.fromTmdb(json, "Bon matin", tv = true))
        assertEquals("https://image.tmdb.org/t/p/w780/serie.jpg", Posters.fromTmdb(json, "Bon matin"))
        // Rien du bon titre : pas d'affiche, plutôt qu'une affiche fausse. Sans titre à vérifier : le premier film ou série (jamais la personne).
        assertEquals("", Posters.fromTmdb(json, "Minutes 12", tv = true)); assertEquals("https://image.tmdb.org/t/p/w342/autre.jpg", Posters.fromTmdb(json))
        assertEquals("https://image.tmdb.org/t/p/w342/autre.jpg", Posters.fromTmdb(json, "Matin"))
        val maze = """{"name":"Ardent's Academy","image":{"original":"http://x/g.jpg"}}"""
        assertEquals("", Posters.fromTvmaze(maze, "Coupe Ardent")); assertEquals("https://x/g.jpg", Posters.fromTvmaze(maze, "Ardent's Academy")); assertEquals("https://x/g.jpg", Posters.fromTvmaze(maze))
        val itunes = """{"results":[{"trackName":"Happy Island","artworkUrl100":"https://x/100x100bb.jpg"}]}"""
        assertEquals("", Posters.fromItunes(itunes, "Happy Harbour")); assertEquals("https://x/600x600bb.jpg", Posters.fromItunes(itunes, "Happy Island"))
    }

    @Test fun tmdbRecognisesDubbedTitlesAndNetworks() {
        // Un film doublé : TMDB le trouve mais l'affiche sous un autre titre. La fiche complète donne tous ses titres.
        val search = """{"results":[{"media_type":"person","id":9,"name":"Phare","poster_path":"/p.jpg"},
            {"media_type":"movie","id":771,"title":"Le phare perdu !","original_title":"The Lost Lighthouse","backdrop_path":"/film.jpg","popularity":80,"original_language":"en"},
            {"media_type":"tv","id":5,"name":"Les Rives","backdrop_path":"/d.jpg","origin_country":["CA"],"original_language":"fr","popularity":4}]}"""
        val all = Posters.tmdbCandidates(search)
        assertEquals(listOf("movie", "tv"), all.map { it.type }); assertEquals(771L, all[0].id); assertTrue(all[1].local); assertFalse(all[0].local)
        assertTrue(Posters.tmdbMatches(all, "Le gardien oublié", false).isEmpty())
        val detail = """{"original_title":"The Lost Lighthouse","title":"Le phare perdu !","alternative_titles":{"titles":[{"iso_3166_1":"CA","title":"Le gardien oublié"},{"iso_3166_1":"US","title":"The Lost Lighthouse 1"}]},
            "translations":{"translations":[{"iso_3166_1":"ES","data":{"title":"El faro perdido","name":""}},{"iso_3166_1":"FR","data":{"title":""}}]}}"""
        val titles = Posters.tmdbTitles(detail)
        assertTrue(titles.containsAll(listOf("The Lost Lighthouse", "Le phare perdu !", "Le gardien oublié", "El faro perdido"))); assertFalse(titles.contains(""))
        assertTrue(titles.any { Posters.sameTitle("Le gardien oublié", it) }); assertFalse(titles.any { Posters.sameTitle("Le gardien du nord", it) })
        assertEquals("The Lost Lighthouse", Posters.tmdbOriginal(detail)); assertEquals("", Posters.tmdbOriginal("pas du json")); assertTrue(Posters.tmdbTitles(null).isEmpty())
        // Une série : ses titres par pays sont sous « results », et ses réseaux disent qui la diffuse.
        val show = """{"original_name":"The Workshop","name":"L'atelier","alternative_titles":{"results":[{"title":"La boutique"}]},"networks":[{"name":"ICI Radio-Canada Télé"},{"name":"Noovo"}]}"""
        assertTrue(Posters.tmdbTitles(show).containsAll(listOf("The Workshop", "L'atelier", "La boutique"))); assertEquals("The Workshop", Posters.tmdbOriginal(show))
        val nets = Posters.tmdbNetworks(show)
        assertTrue(Posters.onNetwork("ICI Télé", nets)); assertTrue(Posters.onNetwork("Noovo", nets)); assertFalse(Posters.onNetwork("TVA", nets)); assertFalse(Posters.onNetwork("TVA Sports", listOf("TVA")))
        assertTrue(Posters.onNetwork("TVA", listOf("TVA"))); assertFalse(Posters.onNetwork("", nets)); assertFalse(Posters.onNetwork("RDS", emptyList()))
        // Le choix direct reste le même qu'avant.
        assertEquals("https://image.tmdb.org/t/p/w780/d.jpg", Posters.fromTmdb(search, "Les Rives", tv = true)); assertEquals("", Posters.fromTmdb(search, "Phare"))
    }

    @Test fun attentionCardsOfferSafeActionsOnly() {
        assertEquals("lock", HomeFlow.cardAction("lock", false)); assertEquals("off", HomeFlow.cardAction("light", false))
        // Rien pour ce que la tablette ne peut pas faire, ni quand l'état normal est inversé (on ne rallume pas d'office).
        for (k in listOf("door", "window", "cover", "battery", "smoke", "peak", "custom")) assertNull(HomeFlow.cardAction(k, false))
        assertNull(HomeFlow.cardAction("light", true)); assertNull(HomeFlow.cardAction("lock", true))
        // Clé d'une recherche d'affiche : le genre, puis ce qu'on cherche, sans la casse.
        assertEquals("v|minutes 12", Posters.searchKey(Posters.What("Minutes 12", "", "", "Télé Fibe", "RDSHD", true)))
        assertEquals("v|les rives", Posters.searchKey(Posters.What("Épisode 12", "Les Rives", "", "Télé Fibe", "ICIQH", true)))
        assertEquals("m|artiste chanson", Posters.searchKey(Posters.What("Chanson", "", "Artiste", "Radio", "", false)))
        assertTrue(Posters.searchKey(Posters.What("Titre", "", "Chaîne", "YouTube", "", true)).startsWith("yt|"))
    }

    @Test fun rowsFillAndAllClearSaysWhy() {
        // La dernière carte d'une rangée incomplète s'étire ; une rangée pleine ne change pas.
        val f = HomeFlow.fill(listOf(1f / 3f, 0.5f))
        assertEquals(1f / 3f, f[0], 0.001f); assertEquals(2f / 3f, f[1], 0.001f); assertEquals(1f, f.sum(), 0.001f)
        assertEquals(listOf(0.5f, 0.5f), HomeFlow.fill(listOf(0.5f, 0.5f))); assertTrue(HomeFlow.fill(emptyList()).isEmpty())
        assertEquals(1f, HomeFlow.fill(listOf(1f / 3f, 1f / 3f)).sum(), 0.001f)
        // « Tout est en ordre » : seulement ce qui est vrai, et seulement pour ce que la maison possède.
        val all = setOf("lock", "door", "window", "light"); val x = listOf(RoomEntity("x.x")); val none = emptyList<RoomEntity>()
        fun night(lights: List<RoomEntity> = none, locks: List<RoomEntity> = none, open: List<RoomEntity> = none, mute: List<RoomEntity> = none, settling: List<RoomEntity> = none, blind: List<RoomEntity> = none) =
            HomeCare.Night(lights, locks, open, mute, settling, blind)
        assertEquals(listOf("Serrures verrouillées", "Portes et fenêtres fermées", "Lumières éteintes"), HomeFlow.allClear(all, night()))
        assertEquals(listOf("Serrures verrouillées"), HomeFlow.allClear(all, night(lights = x, open = x)))
        assertEquals(listOf("Lumières éteintes"), HomeFlow.allClear(setOf("light"), night())); assertTrue(HomeFlow.allClear(all, night(x, x, x)).isEmpty())
        // Une serrure muette, ou qui vient de bouger, n'est jamais dite verrouillée ; un capteur muet n'est jamais dit fermé.
        assertEquals(listOf("Portes et fenêtres fermées", "Lumières éteintes"), HomeFlow.allClear(all, night(mute = x)))
        assertEquals(listOf("Portes et fenêtres fermées", "Lumières éteintes"), HomeFlow.allClear(all, night(settling = x)))
        assertEquals(listOf("Serrures verrouillées", "Lumières éteintes"), HomeFlow.allClear(all, night(blind = x)))
        // Affiches gardées : trente jours au plus, les plus récentes d'abord, jamais une recherche vide.
        val now = 100L * 86_400_000L; val day = 86_400_000L
        fun e(url: String, age: Long) = org.json.JSONObject().put("url", url).put("at", now - age * day)
        val kept = Posters.fresh(mapOf("a" to e("u1", 1), "b" to e("u2", 40), "c" to e("", 1), "d" to e("u4", 10)), now)
        assertEquals(setOf("a", "d"), kept.keys); assertEquals(listOf("a"), Posters.fresh(mapOf("a" to e("u1", 1), "d" to e("u4", 10)), now, 1).keys.toList())
        // Stores normalement ouverts : la pastille dit si ce sont des rideaux, des stores, ou les deux.
        fun st(id: String, state: String) = id to EntityState(id, state, org.json.JSONObject())
        val room = Room("r", "Salon"); for (id in listOf("cover.store", "cover.rideau_salon", "cover.autre")) room.entities.add(RoomEntity(id))
        fun chip(a: String, b: String, c: String) = Present.chips(room, mapOf(st("cover.store", a), st("cover.rideau_salon", b), st("cover.autre", c)), setOf("cover")).firstOrNull { it.kind == "cover" }?.text
        assertEquals("1 store fermé", chip("closed", "open", "open")); assertEquals("1 rideau fermé", chip("open", "closed", "open"))
        assertEquals("2 stores et rideaux fermés", chip("closed", "closed", "open")); assertNull(chip("open", "open", "open"))
    }

    @Test fun momentsAreAFreeList() {
        // Réglage d'origine : trois moments, tous les jours ; l'ancienne forme est relue telle quelle.
        val d = HomeFlow.DEFAULT
        assertEquals(listOf("morning", "day", "evening"), d.moments.map { it.id }); assertEquals(listOf(300, 600, 1140), d.moments.map { it.start })
        assertTrue(d.moments.all { it.days == HomeFlow.ALL_DAYS && it.name.isEmpty() })
        val p = HomeFlow.parsePlan("""{"v":3,"moments":[
            {"id":"evening","name":"","from":1140,"days":"all","cards":["night"]},
            {"id":"m1","name":"  Retour de l'école ","from":930,"days":"week","cards":["notes","inconnue","room:salon"]},
            {"id":"morning","from":300,"cards":["weather","agenda"]},
            {"id":"day","from":600,"days":"bizarre","cards":["notes"]},
            {"id":"m2","name":"Matin tranquille","from":420,"days":"weekend","cards":["news"]},
            {"id":"m1","name":"doublon","from":1,"cards":[]},{"id":"","from":5,"cards":[]},{"id":"m3","from":9999,"cards":[]}]}""")
        // Rangés par heure ; identifiant en double ou vide ignoré ; heure et jours abîmés ramenés à une valeur valide.
        assertEquals(listOf("morning", "m2", "day", "m1", "evening", "m3"), p.moments.map { it.id })
        assertEquals("Retour de l'école", p.find("m1")!!.name); assertEquals(listOf("notes", "room:salon"), p.find("m1")!!.cards)
        assertEquals(HomeFlow.ALL_DAYS, p.find("day")!!.days); assertEquals(1439, p.find("m3")!!.start); assertNull(p.find("absent"))
        // En semaine : « Retour de l'école » à 15 h 30 ; la fin de semaine il n'existe pas, « Journée » continue. Et l'inverse pour le matin tranquille.
        assertEquals("day", HomeFlow.moment(15 * 60 + 29, false, p)); assertEquals("m1", HomeFlow.moment(15 * 60 + 30, false, p)); assertEquals("day", HomeFlow.moment(16 * 60, true, p))
        assertEquals("m2", HomeFlow.moment(8 * 60, true, p)); assertEquals("morning", HomeFlow.moment(8 * 60, false, p))
        // Avant le premier moment du jour, celui de la veille au soir continue.
        assertEquals("m3", HomeFlow.moment(60, false, p)); assertEquals("evening", HomeFlow.moment(60, false, HomeFlow.DEFAULT))
        // Lundi 2 h : la veille était un dimanche. Samedi 2 h : la veille était un vendredi.
        val q = HomeFlow.parsePlan("""{"v":3,"moments":[{"id":"a","from":360,"days":"week","cards":[]},{"id":"b","from":1200,"days":"week","cards":[]},{"id":"c","from":480,"days":"weekend","cards":[]}]}""")
        assertEquals("c", HomeFlow.moment(120, false, q, weekendBefore = true)); assertEquals("b", HomeFlow.moment(120, true, q, weekendBefore = false))
        val monday = java.util.Calendar.getInstance().apply { set(2026, 10, 23, 2, 0, 0) }; val saturday = java.util.Calendar.getInstance().apply { set(2026, 10, 21, 2, 0, 0) }
        assertEquals("c", HomeFlow.momentAt(monday, q)); assertEquals("b", HomeFlow.momentAt(saturday, q))
        // Aller-retour, et ordre fixe : les cartes de « Journée », ou du premier moment si elle a été retirée.
        val again = HomeFlow.parsePlan(HomeFlow.planJson(p).toString())
        assertEquals(p.moments.map { listOf(it.id, it.name, it.start, it.days, it.cards) }, again.moments.map { listOf(it.id, it.name, it.start, it.days, it.cards) })
        assertEquals(listOf("notes"), HomeFlow.order("m1", true, p)); assertEquals(listOf("notes", "room:salon"), HomeFlow.order("m1", false, p)); assertTrue(HomeFlow.order("a", true, q).isEmpty())
        assertEquals(HomeFlow.DEFAULT.moments.map { it.id }, HomeFlow.parsePlan("""{"v":3,"moments":[]}""").moments.map { it.id })
        assertEquals(12, HomeFlow.parsePlan("""{"moments":[""" + (1..20).joinToString(",") { """{"id":"x$it","from":$it,"cards":[]}""" } + "]}").moments.size)
    }

    @Test fun cardsCanBeConditional() {
        assertEquals(listOf("motion", "bell"), HomeFlow.conditions("cameras")); assertEquals(listOf("motion", "bell"), HomeFlow.conditions("camera:camera.x"))
        assertEquals(listOf("events"), HomeFlow.conditions("agenda")); assertEquals(listOf("light", "presence"), HomeFlow.conditions("room:salon"))
        assertTrue(HomeFlow.conditions("notes").isEmpty()); assertTrue(HomeFlow.conditions("music").isEmpty())
        // Une condition qui n'est pas offerte à cette carte est ignorée : la carte s'affiche toujours.
        val o = HomeFlow.Options("""{"cameras":{"when":"motion"},"agenda":{"when":"motion"},"energy":{"when":"peak"},"notes":{"when":"events"}}""")
        assertEquals("motion", HomeFlow.condition("cameras", o)); assertEquals("", HomeFlow.condition("agenda", o)); assertEquals("peak", HomeFlow.condition("energy", o))
        assertEquals("", HomeFlow.condition("notes", o)); assertEquals("", HomeFlow.condition("weather", o))
        val now = 10_000_000L
        assertTrue(HomeFlow.recent(now - 4 * 60_000, now)); assertFalse(HomeFlow.recent(now - 6 * 60_000, now)); assertFalse(HomeFlow.recent(0, now)); assertTrue(HomeFlow.recent(now - 9 * 60_000, now, 10))
    }
}
