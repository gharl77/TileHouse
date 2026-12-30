# Changelog

TileHouse uses calendar versioning: `YEAR.MONTH.N`.

## 2026.12.6

The last two releases, read again by an independent reviewer. Nothing serious; two protections of 2026.12.5 could still be worked around.

**Security**

- **A name stays a name, hidden characters included**: a tab or a line break slipped into the name of a calendar could still make the tablet read another address of Home Assistant with its token. A path with such a character is refused, and the page and a restored backup only keep real entity names as calendars.
- **News feeds stay out of your home**: a feed from the Internet could still make the tablet call a device of your home by redirecting to it, or by serving an image under its own name when that name leads to a home address. Redirections are now checked, and only a feed hosted at home shows images of its own machine, for its own stories.
- **The settings page** checks the PIN before it reads a request: an unknown device can no longer make the tablet hold large requests in memory, only to be refused.
- A notification sent through MQTT or the page can no longer keep a picture stored on the tablet by starting with an unusual space.
- The Immich key no longer follows a redirection from https to http, even on the same machine.

**Reliability**

- **A restored backup**: a PIN that could not be typed on the tablet (letters, fewer than four digits) is ignored, and an MQTT port outside the valid range is brought back into it.
- **News**: the address of a story's image is kept only up to 2,000 characters.

**Notes**

- The notes of 2026.12.4 said that two tablets with the same MQTT name no longer disconnect each other without end. They still do, once a minute at most instead of every two seconds. The changelog now says so.

## 2026.12.5

A second review, a week after the first one. Nothing serious was found; these are small reinforcements.

**Security**

- **News images stay on the Internet**: a feed can no longer make the tablet call a device of your home (the router, Home Assistant…) by giving its address as the image of a story. A feed hosted at home still shows the images of its own machine.
- **The PIN asked on the tablet** now waits like the web page does: after five wrong codes, a minute, then longer each time.
- **A name stays a name**: the image of a notification, a calendar or an entity whose name is written like a path (`camera.x/../…`) can no longer make the tablet read another address of Home Assistant with its token.
- The settings page tells the browser not to guess the type of its answers, and not to give the tablet's address to the sites it links to.

**Reliability**

- **News**: the tablet keeps the last 24 feeds it read and 100 stories per feed, instead of every feed tried since the app started (the page's *Test* button could fill the memory).
- An incomplete floor or area in Home Assistant's answer, or a message nested too deeply to be read, no longer closes the app.
- A restored backup can no longer set a sleep delay or a brightness outside the allowed range.

## 2026.12.4

A full review of the app: security, reliability, speed. More than a hundred problems fixed.

**New**

- **Comic book: a real price on the cover.** *Appearance → Cover price* takes a cost sensor from Home Assistant, for example the average electricity bill per day. Without a sensor, or if it does not respond, the cover stays free (*$0.00*).
- **Opening a garage door or a gate asks for a confirmation**, like unlocking a lock and with the same setting (*Alerts & sounds → Locks and garage doors*), from its tile as well as from the window opened by a long press. Closing stays immediate. A notification button that unlocks, opens or disarms asks too, and names the door.

- **Calendar reminders check the calendar before ringing.** If the event has moved, the reminder follows it; if it is no longer there, the reminder says so (*it may have been cancelled*) instead of announcing it as if nothing had changed.

**Security**

- **Settings page without a PIN**: a website opened at home can no longer pass itself off as the tablet to read or change its settings. Open the page with the tablet's IP address, or choose a PIN on the tablet. A notification sent from the network can no longer carry buttons, and a saved token no longer follows an address that goes from `https` to `http`.
- **PIN**: 4 digits at least for a new one. After five wrong codes the wait doubles each time, up to an hour, and only for the device that gets it wrong. If Android's key store does not answer for a moment, the page stays closed instead of opening to everyone.
- **Tokens stay home**: the page no longer gives the access token of a camera to a device on your network; the Home Assistant token and the Immich key no longer follow a malformed image address or a redirect to another server.
- **A notification cannot touch the app's files** any more, and an oversized or malformed message, request or image no longer closes the app. The page accepts 24 connections at a time.

**Alarms, doorbell and timers**

- **Smoke, gas and leaks**: the red screen now lights up a tablet that was off, the doorbell or a camera no longer covers it, and the volume is raised when it is too low to be heard. A leak or gas alarm stays in red on the home screen until it is over, even after the siren is silenced. A gas detector is no longer announced as carbon monoxide.
- **A device that does not respond is said so.** A renamed lock no longer passes for locked, a mute detector for *No smoke*, a mute presence sensor for someone who left; *All good* is no longer shown when an outside door does not answer. A jammed lock is named as such.
- **Doorbell**: no more visitor from the day before when Home Assistant restarts, and the doorbell no longer stays mute when the tablet started first.
- **Timers**: a notification no longer silences a timer that is ringing, and a timer rings even if Android's alarm sound is set to *None*.

**Reliability**

- **After Home Assistant restarts**, the calendar, forecast, peaks and collections keep their last answer instead of emptying for a quarter of an hour. One misspelled device no longer stops all the others from updating, and a connection that never answers is tried again.
- **MQTT**: a command kept by the broker is no longer replayed at each reconnection, two tablets with the same name disconnect each other once a minute at most instead of every two seconds, and a new address is followed at once.
- **Demo mode** no longer writes over your real settings, and a damaged backup file is refused before anything is erased.
- **In-app updates** work on Android 12 and later, and can be started again if nobody answered Android's question.
- **Numbers and dates**: today's consumption is right with a meter that goes back to zero at midnight, small prices keep their cents, rain follows the unit of the weather source, a date sensor reads *Sat 3:30 PM*, and the collection day is right on clock-change weekends.

**Lighter**

- On the test tablet, the app goes from 11–17 % of a processor core to about **4 %**, awake or asleep. The header, the chips and the clock are only drawn again when they change, and a hidden browser tab no longer keeps the tablet busy.
- Touches on chips, in lists and on previews no longer get lost while the house is talking. A panel left open closes with the screen saver, the screen no longer falls asleep while you type, and a change of skin waits until you are done.

**Settings page**

- Choices made quickly are all saved, what you are typing is no longer erased, and changes made on the tablet meanwhile are kept. If the tablet does not answer, the page says so and tries again.
- Emptying a time no longer saves midnight, and everything that opens with a touch also opens with the keyboard.

## 2026.12.3

- **The tablet rests again.** With the Comic book skin, the weather drawing never stopped moving and kept a whole processor core busy, even behind the screen saver. It now moves for a few seconds when the page appears, then rests. On the test tablet (a Galaxy Tab A from 2016), the app goes from about 100 % of a core to 10–17 %.
- **Comic book: small sound effects.** A tile you touch sinks into its shadow and answers: *TA-DA!* or *CLICK!* for a light, *CHAK!* for a switch, *WHOOSH!* for a fan, *WHIRR!* for a blind, *GO!* for a scene. A device that moves makes its own noise on its tile: *CLICK-CLACK!* for a lock, *WHIRRR!* for a blind, *FLOOP!* for a window that opens, *BLAM!* for a door that closes.
- **Comic book: what just changed.** A light, plug, lock, blind, fan, vacuum or alarm that changed without you touching its tile wears a **NEW!** star for five minutes.
- **Comic book: an episode title**, next to the greeting, follows the house: *Les Érables on game night!*, *in the snow!*, *at the dinner table!*… At the bottom of the page, ***In the next episode*** names what comes first among the calendar, the collections, the games and the electricity peaks.
- **Comic book: the family and the game.** *VROOM! Léa is home!* when someone comes back after at least five minutes away, *GOAL!* when your team scores and a *VICTORY!* star when it wins. If the screen is asleep, the news waits for it to wake up, for five minutes at most.
- **Comic book: an empty house.** When everybody is out, the cover says *The house holds the fort…* and the episode goes on *without its heroes*; a red *SECURITY ARMED* stamp is added only if an alarm is really armed.
- ***BREAKING NEWS!* also tells of** a parcel announced by a notification, and an outside door or a fridge left open for ten minutes or more.
- **Fixed, Comic book**: the page no longer scrolls over the header; the score of a game is no longer cut (*2 –* instead of *2 – 3*); the *OUT!* bubble is complete, and no longer hidden by *My battery!*; *To be continued…* is back on the right, above the credits.
- **Fixed**: after a change of skin, language or settings, the first change of each device went unnoticed by the sound effects (a door that opened made no *SLAM!*).

## 2026.12.2

- **The Comic book skin looks like the Home Assistant Comic Book dashboard.** The page is night blue with a dot screen whatever the theme, and every card and row is slightly tilted. The screen's title sits in a tilted gold caption instead of a full gold banner. Devices are rows, two per line, with a round icon that moves into a gold star when on and a hatched brightness slider for dimmable lights. Section titles sit in cream captions, and a room shows its page number (*– 1 –*).
- **Comic book, everywhere**: cameras are framed like comic panels (ink outline, cream margin, hard shadow, a white *CAMERA · 3 MIN AGO* tag); chips are cream, gold or red captions in comic lettering; a room opens with a *MEANWHILE… SOMEONE'S HERE · 2 LIGHTS ON* caption; icons are outlined in ink; round buttons, control window sliders (hatched) and the timers, lists, notifications and music panels are inked too; window titles use comic lettering. *To be continued…* no longer covers the credits.
- **Comic book, round 3**: the rooms in the side bar have colour illustrations drawn for TileHouse (sofa, bed, kid's bed, guest room, pot, dining table, desk, bath, laundry, door, car, stairs, tree, house), the top buttons are cream circles whose icon has the colour of its object (gold bell, black note, yellow sun, silver stopwatch, green ticks) with the count in a small badge on the corner, the weather card uses comic illustrations that move gently with a sound effect (*BRRR!*, *DRIP DROP!*, *PHEW!*), the agenda shows a date column with each event on a tilted cream slip, and a game shows big inked figures, a cream status caption and a red *GAME ON!* sticker.
- **New screen saver: night city** (comic book): an inked skyline, the moon in its real phase, one lit window per light on in the house, the time in a gold caption and the same weather, score and now-playing panels as the time-and-weather screen saver.
- **A holiday's wish shows on the day itself.** *Merry Christmas* used to show from December 1. The days before a holiday, the home screen now counts down (*19 days until Christmas*, in French *J-19 avant Noël*); after the day, it goes back to the usual greeting. Lunar New Year and Hanukkah, picked by hand, keep their wish.
- **Top buttons can be removed one by one** (*Appearance → Top buttons*), the notification bell included. Hiding *This morning* now also hides its button in the top bar (it only hid the home card before).
- **Comic book stickers**: a red *OPEN!* stamp on open doors, windows and unlocked locks; the robot vacuum talks (*Zzz…*, *Cleaning!*, *Help!*); *ON AIR!* on what is playing; *MEANWHILE… GARAGE* on cameras and *LIVE!* on the live view; *FLAT!* on the low batteries window.
- **The Comic book home screen is a magazine cover**: the name of the house set in Home Assistant in the gold caption (with snow and a Santa hat at Christmas, and a *KAPOW!* when touched), the edition ribbon beside it in the colour of the holiday, the issue line and its *$0.00* price between two rules, the greeting in a tilted yellow narrative caption, and the family's avatars with their profile photos (greyed out with an *OUT!* bubble when away, *My battery!* when a phone is almost flat, who is where when touched). In the web page, each person or presence sensor can take another person's photo or an uploaded image. The tablet now follows the chosen people and their phones' battery sensors, so the photos and the *My battery!* bubble show even when those people have no tile. Red alerts appear in a *BREAKING NEWS!* star, the page ends with *To be continued…*, and giant sound effects burst on screen: *DING DONG!* at the doorbell, *DRIP DROP!* for a leak, *VROOM!* when the vacuum starts, *SLAM!* when a door opens.

## 2026.12.1

- **New skin: Comic book** (*Appearance → Skin*, also as night skin), in the style of a comic page at night: night-blue panels outlined in ink with a hard shadow, a gold banner for the header, rooms as tabs, cream captions on the cards, a gold tag for the author of a message, **NEW!** and **WRITE!** stars, comic lettering (Bangers and Comic Neue, under the SIL Open Font License). Every theme keeps its background, its decorations and its greeting, with a dot screen over it.
- **Cameras tell how old their picture is.** Under its name, a camera said *just now* for any picture it had just downloaded, even one taken three days earlier. It now gives the age of the picture itself: a battery camera that gives the picture of its last event (Eufy) is recognised and dated from that event.
- **An offline camera says so.** Its tile reads *Offline · 3 days ago · battery 4 %* in amber, and its live view says *Camera offline* right away instead of *Loading…* (it still tries, in case the camera answers).
- **The battery chip names what matters.** When a doorbell, a camera, a lock or a smoke, gas or water detector is low, the chip says so by name: *Smoke Detector: battery 4 % · +1* instead of *2 low batteries*.
- **Demo mode no longer shows your notifications.** The notification centre kept the house's real notifications in demo mode. It now shows examples (a doorbell, a parcel, someone in the driveway, the laundry); yours are kept aside and come back when you leave the demo, including by saving a real connection. Changing the language during the demo now translates its family messages too.
- **The back key closes the timers panel**, like the other panels. It used to leave it open and go back to the home screen underneath.

## 2026.11.20

A full review of the app, the settings page and the documentation.

**The house**

- **A lock that does not answer is never said to be locked.** The radar, the check window (*The house is ready*) and the *All is well* line used to count an unknown lock as locked. They now affirm it only when every lock has confirmed. A lock that has just been operated gets a minute (*Checking…*), because many go silent for some twenty seconds; after that it is *Not responding*, with its last known state, to check in person. Doors and windows whose sensor does not answer are no longer said to be closed, and without Home Assistant nothing is affirmed.
- **The radar counts what the chips count.** Unticked devices are left out, and so is what you set as *normally on / open*; a device placed in two rooms counts once.
- **An unknown state is said to be unknown.** On its tile, a lock read *unknown*, a door *Closed*, a leak sensor *Dry* and a smoke detector *OK* when Home Assistant did not know their state. They read *Unknown state* (*Not responding* for a lock), greyed out; tapping such a blind opens its window instead of moving it.
- **A silent detector does not stop an alarm.** A smoke, carbon monoxide or leak detector that stopped answering during its alarm (burnt, unplugged, Home Assistant restarting) silenced the siren. It goes on, and the screen says *the detector no longer responds*.
- **Garage doors and gates count as doors**: in the chips, the cards, the radar and the check window. One left open alerts, and its line has a *Close* button (never *Open*).
- **Timers survive a restart** of the app or of the tablet. One that ended meanwhile rings if it was less than ten minutes ago; otherwise a notification says so.
- **"No smoke" is gone for good.** It was still on the classic home screen. The chip appears only when a detector is in alarm (Cockpit keeps its lamp).
- **A flipped chip opens the right list.** With *normally on / open*, the window of *2 blinds closed* listed the open ones; it now lists what the chip counts, without a *Close all* button.

**Tokens and passwords**

- **The first PIN is chosen on the tablet** (⋮ → settings → *Access*): until then, any device on the Wi‑Fi could set one. The web page can change it afterwards.
- **Without a PIN, tokens and passwords stay on the tablet.** They are no longer exported, and changing the address of Home Assistant, MQTT, Immich or Music Assistant to another machine asks for its token or password again, so a saved one is never sent elsewhere. Restoring a backup follows the same rule.
- In demo mode, the page no longer shows the real playback log, and saving the Immich or Music Assistant section no longer erases the real address.

**Speed**

- **The radar uses about a third of the processor it used to** (from 68 % to 25 % of one core on a Galaxy Tab A 2016): every update of the time started one more animation on top of the others. The dashboard under a screen saver is no longer drawn.
- **The live view of a camera starts up to two seconds sooner**, and no longer asks Home Assistant for a stream the camera does not offer.

**Home screen by priority**

- Weather and calendar on two separate cards both stay up to date (the first one froze).
- The same device on several cards works everywhere: each card follows its state.
- The buttons of a card act on what is on screen at the moment of the tap, not on the list of when it was drawn.
- Smoke, waste collection and electricity no longer have a delay: with one, their card never showed.
- News: readable in half and third width (one column, smaller image), ages that move on, and no more endless *Loading…*.
- No more gaps: a card without a birthday, or a column that hides itself, leaves its place; cards are evenly spaced, and the *Needs attention* cards have the same height.
- *Now playing* and *Electricity* no longer appear under a finger, and the *Preview* banner always goes away.
- With the Cockpit skin, the unlit lamps are no longer listed as quiet chips.

**Posters**

- **Right titles, both ways.** One-word series and *Series: episode* are found; *œ*, *&*, Roman numerals, a year in brackets and other alphabets compare properly; a sequel is no longer taken for the first film, nor a game's competition for a series.
- **Channel logos.** Five channels had a broken logo. A channel without a logo now shows a plate with its name, and the name typed under *TV channels* can bring the logo.
- **The log notes every title** played in your rooms when it starts (it used to keep only those whose poster was on screen), with a thumbnail, and *Search for the poster* right there. A search that found nothing is tried again after six hours.

**Settings page**

- **On a phone**: no more sideways scrolling, down to 320 px; the times of day wrap; a card's arrows, size and *Adjust* share a line; buttons are big enough for a finger; long names wrap; the title of a *This morning* source is readable.
- **Home by priority in three cards** instead of one very long one; the doors and windows are folded.
- *Back to the original settings* asks for a confirmation.
- A card whose room or device was deleted no longer stays in the list, invisible and blocking the arrows.
- A condition your house cannot meet is greyed out with what is missing, and a card with nothing to show says why.
- What you are typing is no longer lost when the tablet gets new devices.
- Clearer names: *Appearance → Navigation* (*Rooms on the home screen* / *Rooms on the left of the screen*, formerly *Layout*), *Quiet chip* (formerly *Information line*), *Now playing* for the card as for the rest.
- Better contrast, dark scroll bars and time pickers; the search no longer offers hidden cards, and opens a long card by its title.

**Accessibility of the settings page**: every field and button has a name, the headings follow one another, and the small targets are larger.

**English**: messages of the settings page and of the tablet (MQTT, posters, updates) that stayed in French, words translated two different ways (a switch read *Disabled* instead of *Off*), French spacing before colons, *25 min left* instead of *left 25 min*, and tab names cut on the tablet (*Appearan…*).

**For contributors**: every text is checked for a translation by a test; tests for devices that do not answer; invented names and titles in the tests and the documentation; screenshots retaken, in English; GitHub Actions brought up to date.

## 2026.11.19

- **Home by priority: your own times of day.** Morning, day and evening become a list you manage: add one (*Back from school*, *Weekend morning*), rename it, remove it — up to twelve. Each starts at a time to the minute and applies every day, on weekdays or at the weekend; outside its days it is ignored and the previous one goes on. Nothing changes until you add one.
- **Home by priority: cards on condition.** In *Adjust*, a card can show *Always* or only in one case: the cameras on motion or when someone rings, the calendar if an event is left today, *For the night* if something is left to turn off or lock, electricity during a peak or above the red-zone threshold, the weather on an alert, a room when a light is on or someone is there. A hidden card gives its place to its neighbours, and never moves under a finger.
- **Act from a card.** The card of an unlocked lock has a *Lock* button; the card of the lights, *Turn off* or *Turn all off*. Never a button to unlock.
- **"All is well" says why.** The green line adds what was checked: *Locks secured · Doors and windows closed · Lights off*.
- **Rows that fill.** The last card of an incomplete row stretches (a third followed by a half no longer leaves a gap), and a card that hides itself leaves its place.
- **Reorder with arrows.** Each card of the settings has ▲▼ next to its handle: dragging does not work on a touch screen.
- **Preview stays awake.** The tablet no longer goes to sleep during the two minutes of a preview.
- **More news, only news.** *More news* opens a *News* window with the feeds only, without the morning texts.
- **Posters: you have the last word.** In the log, a *Wrong poster* button refuses the poster found for a title: it is no longer searched and the channel's logo replaces it. *Restore* undoes it.
- **Posters are kept.** A poster found is kept on the tablet for thirty days: after a restart it shows at once, without a new search.
- **Unticked devices, in rooms too.** A device unticked under *Devices that count* no longer counts in the chip of its room either.
- **Curtains told apart.** With blinds *normally open*, the chip says *curtains closed*, *blinds closed* or *blinds and curtains closed*.

## 2026.11.18

- **Home by priority: you decide what counts.** One row per kind of chip — smoke, lock, doors, windows, lights, blinds, low batteries, offline devices, vacuum maintenance, electricity peak, weather alert, waste collection, electricity — with where it shows (*Red alert*, *Needs attention*, *Information line* or *Hidden*) and after how long. Nothing changes until you touch it. The card of an unlocked lock now says since when.
- **Home by priority: more cards.** Weather and calendar are now two cards (side by side when they follow each other, as before). New cards: *Electricity*, *Now playing* and *News*. Add a room, a device or a camera as a card, as many as you like.
- **Home by priority: adjust each card.** An *Adjust* button chooses what a card shows: forecast days, calendar range and number of events, the buttons of *For the night*, which favourites and cameras, which feeds and how many headlines, which groups of devices of a room.
- **Home by priority: card sizes.** Full width, half width or one third; smaller cards that follow each other share a row, with the same height.
- **Home by priority: preview on the tablet.** A button next to the times of day shows the selected one on the tablet for two minutes, whatever the hour.
- **News card.** The latest headlines of the *This morning* feeds on the home screen, in two columns with their images; tap one for its summary, *More news* opens the *This morning* panel.
- **Information chips, redone.** On the home screen by priority, the information line became a row of quiet chips: one per subject, with its icon in a coloured dot, each with its own tap. *No smoke* is no longer shown.
- **Normal state of the chips.** For lights, doors, windows and blinds, choose *normally off / closed* or *normally on / open* (*Home → Whole-house overview*). A chip disappears when everything is normal and only reports the exceptions (*2 blinds closed*). Applies to every chip, on both home screens and in rooms.
- **Settings page reorganised.** Everything about the home screen is now under *Home*, in five groups (Layout, Cards, Chips, Header, Messages): the layout choice and *Home by priority* moved there from *Appearance*, and all the chips are together. The *Devices & health* section is gone: *Home health* joined the chips and *Tracked appliances* moved to *Tools & media*. *Dashboard* is now *Rooms and clock*. Card titles no longer have an emoji, and the sub-menu shows the group names. No setting changed value. The `#devices` deep link no longer exists.
- **Posters: the right programme, or none.** A search result is kept only when its title really is the one playing; a person is never kept. A programme no longer gets the poster of another show with a similar title: when nothing is certain, the channel's logo is shown.
- **Posters: dubbed films and series.** With a TMDB key, a title that TMDB lists under another name is recognised through the full record — original, translated and per-country titles, Quebec's included. When several series share a title on a TV channel, the one aired by that channel wins. The log says how a title was recognised.
- **Fixed: devices missing from the settings page.** A page loaded while the tablet was restarting listed no doors, windows or smoke detectors under *Devices that count* and *Doors and windows that alert*. The page now completes those lists as soon as the tablet has the states.

## 2026.11.17

- **Home screen by priority (optional).** A new choice under *Appearance → Home*: instead of a wall of chips all at the same level, a *Needs attention* area shows at most three cards for what needs an action or a check (an open door or window, a lock that is unlocked or not answering, smoke, a leak, low batteries, an electricity peak, your orange or red custom chips), most serious first; a tap opens the same list as the chip did. When there is nothing, a green *All is well* line. Everything else (lights on, blinds, power…) fits on one discreet line. The cards follow the day: weather and calendar first in the morning (5 to 10 a.m.), and in the evening (from 7 p.m.) a *For the night* card with what is still on, your bedtime shortcut and *Turn all off*, then the cameras. A box keeps the order fixed. The classic home screen stays the default.
- **Home by priority: you choose what shows, and when.** When *By priority* is on, a new card *Home by priority* appears on the web page (and in the *Appearance* sub-menu): for each time of day (morning, day, evening) pick the hour it starts and the cards to show, and drag them into order. *Report an open door or window* sets how long one must stay open before it becomes a *Needs attention* card (5 minutes by default), so the fridge you just opened is not an alert; the card then says since when (*for 40 min*). And each door and window has its own *alert* switch: to start with, windows and the doors that lead outside (entrance, garage, patio…) alert, while a bathroom door, a fridge or a cupboard stays on the information line.
- **Duplicated device names tidied.** When Home Assistant puts the device's name in front of the sensor's (*Fridge Door of the fridge*), the repeated words are dropped (*Door of the fridge*), everywhere in the app.
- **The check window, redone.** A header says how many things are left and how many were settled; items are grouped by room, with the names of the lights; what the tablet cannot do is said plainly (*Open · close it by hand*, in red); an item that gets settled turns green and stays on screen; *Fix everything* says how many actions it will take; and when nothing is left, a closing screen says *The house is ready* with what was done.
- **The check window closes by itself.** The window that lists what is still on, unlocked or open after a shortcut used to stay on screen until someone closed it — all night when the shortcut ran on a schedule or from another room. It now closes after one minute without a touch; a ring at the top right empties as the minute passes (tap it to close), and a touch in the window starts the minute again.

## 2026.11.16

- **Launch sequence: *OK* means the wanted state.** For a scene created in Home Assistant, TileHouse now reads the states the scene asks for: a line turns to *OK* only when the device really is in that state, and stays *pending* otherwise. Before, a light that had not answered was shown as *already done*. Scenes whose content cannot be read (YAML, integrations) keep the earlier behaviour.
- **Settings page: sub-menus.** In the side menu, the open section unfolds a link for each of its cards; opening another section folds the previous one. A link scrolls to its card, and the link of the card on screen is highlighted.
- **Launch sequence: room for long lists.** With more than six devices, the two columns now use almost the full width of the screen, so each device's name and state show in full; a very long name wraps on two lines instead of being cut. Up to sixteen devices are listed (twelve before).
- **The settings page follows app updates.** A settings page left open while the app is updated used to keep the old version's controls and looked broken. It now notices the new version and reloads by itself, or offers a *Reload the page* button if you are typing. While the tablet restarts, it says so and resumes by itself.

## 2026.11.15

- **Shortcuts: one table.** On the web page (*Home → Shortcuts*), each shortcut is now one row with everything about it: where it shows, a switch for the launch sequence and a switch for the check afterwards. It replaces the separate list, general switch, boxes and two drop-down lists.
- **Check afterwards, for any shortcut, wherever it is run.** The window that lists what is still on, unlocked or open ten seconds after a shortcut (formerly *Good-night summary* and *Before leaving*) is now a simple switch on each shortcut, for as many as you like; its title is the shortcut's name. It also opens when the shortcut is run elsewhere: from a phone, by voice or by an automation. A shortcut named *Good night* still has it by default, and can be turned off. Earlier choices are kept.
- **Launch sequence: scenes only.** The sequence now applies to scenes, which say themselves which devices they set. Scripts and buttons no longer have one. A line turns to *OK* when the device changes after the tap, and reads *already done* if it already was as the scene wants.
- **Launch sequence preview.** In the shortcuts table, the ▶ button next to a scene's switch plays its sequence on the tablet without activating the scene.
- **A lock that does not answer.** A lock whose state is unknown or unavailable now lights the lock chip in amber (*Lock not responding*) instead of being counted as locked. An unlocked or jammed lock still comes first.
- **For contributors:** `tools/tablet-snapshot.sh diff` shows what changed on the tablet since a copy, without modifying anything.

## 2026.11.14

- **Cockpit skin.** An eighth skin that turns the home screen into an instrument panel: the chips become a panel of **warning lamps** in identical cells across the full width — *Lights*, *Locks*, *Doors*, *Windows* and *Smoke* always keep their place, unlit when all is well; the weather card shows three **needle dials** (outside temperature, the home's power in kW — or the wind when no power sensor is chosen — and humidity); lights, plugs and fans are drawn as **toggle switches** with an indicator lamp; the clock uses **seven-segment digits**; scenes and scripts are large square buttons; section titles are engraved labels; cards and tiles have cut corners, amber for what is on and cyan for the rest. In control windows a light, blind or volume is set with a **lever** in a graduated slot, and a thermostat with a graduated scale and a pointer.
- **Master caution (Cockpit skin).** A red *Alert* lamp blinks in the header as soon as a red warning appears (a jammed lock, smoke…). A tap acknowledges it; it lights again when a new red warning arrives, or when one that had cleared comes back.
- **Red zone on the power dial (Cockpit skin).** During an electricity peak, the dial turns red above a threshold you choose (web page, *Home → Electricity*, 3 to 8 kW, 5 by default), and so do the needle and the figure when the home is above it.
- **Launch sequence.** Optional (web page, *Home → Shortcuts*): after a scene or a script is tapped, a short full screen lists the devices concerned and follows their real state; a line turns to *OK* when the device is in the wanted state (off, locked, closed…), then *Ready*. For a script, TileHouse reads its content in Home Assistant: named devices, but also those of an area, a device, a label or a floor, the members of a group, the devices of a scene it activates and the content of the scripts it calls. A target computed by a template cannot be guessed and is not listed. Devices that have not arrived after ten seconds are marked *pending*. One box per shortcut chooses which ones get the sequence.
- **“Before leaving” checklist.** The good-night window (what is still on, unlocked or open, with *Fix everything*) can also follow a leaving shortcut of your choice (web page, *Home → Shortcuts*).
- **Radar screen saver.** A fourth screen saver: a slow radar sweep where each room with something on or open is a dot (amber for lights, red for an open door or window or an unlocked lock), with the time, the weather, the house's status lines, the score of the teams you follow and what is playing. Dots are spread around the circle in room order; it is not a floor plan.
- **Good-night summary: stricter detection.** The automatic detection now needs the full *Good night* (or *Bonne nuit*, *dodo*, *coucher*) in the shortcut's name; a scene called *Movie night* no longer opens the summary. A shortcut chosen by hand is unaffected.

## 2026.11.13

- **Tracked appliances.** A 3D printer, a washer, an oven: give the entity that holds its state (web page, *Devices & health → Tracked appliances*); progress, time left, job name and an image are optional. Attached to a room, the appliance has a card there with its picture, the job, a progress bar and the time left; without a room, it makes a chip on the home screen only while it is working. Each one can send a notification when it has finished.
- **Vacuum maintenance chip.** On the home screen, when a filter, a brush or the water tank of a vacuum that exposes them (Dreame) nears the end of its life; tap it for the list. Threshold under *Home health*.
- **Weather radar.** The weather window has a *Radar* button that shows the image of a radar camera of Home Assistant (for example Environment Canada's, to enable there). Found by its name, or chosen on the web page (*Home → Weather alerts*).
- **Settings regrouped.** Web page: new section *Devices & health* (tracked appliances, home health chips); *Alerts & sounds* now starts with safety (safety alarms, locks, camera alerts), then notifications and sounds; the birthday calendar moves to the *Calendar* card and the good-night summary to *Shortcuts*; *Security & backups* becomes *Access & backups*. Tablet: the *Alerts* tab follows the same order and the *Security* tab becomes *Access*.
- **Screen cleaning mode.** Long-press the clock (or the date): the touch screen is frozen for 30 seconds, with a countdown, so the tablet can be wiped. Hold a finger still on the panel for 3 seconds to finish early.
- **Birthday banner.** On the day of an event in your birthday calendar, a banner shows at the top of the home screen: an event named with a first name gives "Happy birthday, Léa", a title that already mentions a birthday is shown as is. The calendar is found by its name, or chosen on the web page (*Home → Calendar*).
- **Good-night summary.** Ten seconds after the *Good night* shortcut is tapped on the tablet, a window lists what is still on, unlocked or open, with *Turn off*, *Lock* and *Fix everything*; if nothing is left it says so and closes by itself. The shortcut is recognised by its name, or chosen on the web page (*Home → Shortcuts*).
- **Water leak alarm.** A leak detector placed in a room now raises the same full-screen alarm as smoke, in blue, with a softer two-beep sound, until someone taps *Silence the alarm*. Its own switch under *Alerts & sounds → Safety alarms*.
- **Confirm before unlocking.** Tapping a locked lock (tile or chip details) asks *Unlock?* with the name of the door; nothing is sent without the second tap, and the window closes by itself after 15 seconds. Locking stays immediate. Can be turned off under *Alerts & sounds → Locks*.
- **Temperature and humidity history.** In a room, tap the temperature or humidity chip to see the last 24 hours as a curve, with the current value, the minimum and the maximum.
- **Robot vacuum, room by room.** For a vacuum whose integration lists its rooms (Dreame), the control shows the rooms as chips: pick some, then *Clean N rooms*. Start, pause, stop and dock are unchanged.
- **Family messages.** Short notes pinned at the top of the home screen ("Dinner at grandma's at 6"), in both layouts. Write one on the tablet with the **+** (keyboard, who signs it, and how long it stays: until midnight, until tomorrow night, or until erased) or from the web page (*Home → Family messages*). Tap a note to read it in full or erase it. Up to six notes; they stay on the tablet and can be hidden in *Sections shown*.
- **Smoke and carbon monoxide alarm.** When a smoke, carbon monoxide or gas detector placed in a room goes off, the tablet wakes up, sounds a siren (three high beeps and a pause, different from the timer ring) and shows a full red screen with the detector, its room and the time, until someone taps *Silence the alarm*. It sounds during quiet hours too, comes in front of the settings or a camera, and leaves an entry in the notification centre. If the tablet's alarm volume is at zero, a real alarm raises it. Switch and *Test the alarm* under *Alerts & sounds → Safety alarms* (tablet and web page).
- **Turn all off.** The details of the *lights on*, *blinds open* and *unlocked* chips end with one button: *Turn all off*, *Close all* or *Lock all*. It only ever turns off, closes or locks, and disappears once there is nothing left to do.
- **Home health chips**, shown on the home screen only when there is a problem: *low batteries* (every battery of the house at or below a level you choose, 15 % by default; phones and tablets are not counted) and *devices offline* (devices of your rooms that Home Assistant can no longer reach; players and cameras are not counted). Tap one for the list. Settings under *Devices & health → Home health*.
- **Wake on approach**: choose Home Assistant presence or motion sensors (web page, *Screen & sleep*); when one detects someone, the screen leaves the screen saver. This adds to the front-camera option.
- **Brightness by room**: choose the lights of the room where the tablet is (web page, *Screen & sleep*); when they are all off the screen drops to a brightness you choose, and returns to normal as soon as one turns on.
- Weather window (tap the weather card): active weather alerts at the top, then the next hours, then the **next days** with highs, lows and the chance of rain.
- Quiet hours: new switch *Black screen saver during quiet hours*. Unchecked, quiet hours only mute the sounds and the screen saver keeps the clock or the photos.
- Scores: how long before a game the score block appears, and how long after the start the final score stays, are now settings (web page, *Tools & media → Sports*; 12 h and 8 h as before by default).
- A new version of TileHouse is announced once by a notification on the tablet (it stays under the bell); installing is still done from *Settings → About*.

## 2026.11.12

- New setting *Layout* (on the tablet and on the web page, under *Appearance*): **Classic**, the screen as it was, or **Side navigation**. With side navigation the rooms stay in a rail on the left (one tap to change room, no trip back to the home screen; ten rooms per page, with an arrow at the bottom for the next ones), the tools stay at the top right, and in a room the camera and the players sit side by side, idle players on a single line. The skin and the layout are chosen separately; Classic stays the default.
- Side navigation, home screen: under the weather and the agenda, previews of the tools (what is left on your lists, the running timers, the game in progress — tap one to open it), your **favourite devices** as tiles and the **cameras** you choose. Pick the favourites, the cameras and which previews you want (lists, timers, scores) on the web page (*Home → Home favourites*, *Tool previews*, *Home cameras*); each block can be hidden in *Sections shown*.
- Settings regrouped. Web page: the *Header tools* section becomes *Tools & media* and now also holds *Sports* and *Now playing* (posters, TV channels, log), which were under *Home* and *Rooms*; the three cards of the side-navigation home screen have their own group; in *Appearance*, the background comes last. Tablet: the *Display* tab is split into *Appearance*, *Home* (sections shown, tool previews) and *Screen* (brightness, screen saver).
- A dimmable light that is on shows its level as a soft fill across its tile, in both layouts.
- Dimmable lights: slide left or right on the tile to set the brightness; the level fills the tile and is applied when you release (all the way left turns the light off). A tap still switches it, a long press still opens the slider.
- Blinds and curtains: the control now draws the window with its blind or curtain at the real position. A blind comes down from the top, a curtain closes from both sides; drag in the drawing to set the position. The buttons match the movement (up / down, or open / close sideways), stop is shown only when the cover supports it, and curtains have their own tile icon.
- Thermostats are now a chip at the top of their room ("19.5 °C → 21 °C", the icon turns orange while heating) instead of a tile; tap it to open the card. They are not shown on the home screen.
- Thermostats: a new card with the target in large inside a coloured arc you can drag, a flame that lights up while it heats, an on/off button, and the current temperature between two arrows that raise and lower the target.
- The chip for open blinds and curtains now says what is open: "2 blinds open", "1 curtain open" or "3 blinds & curtains open". As before, it only appears when at least one is open.
- Chips for lights, doors and windows: nothing is shown when none is on or open (no more "Door closed" or "Window closed"); otherwise the chip is yellow.
- Temperature chips show their unit ("19 °C"), and the temperature and humidity chips sit next to each other.
- Room icons: a bathtub for bathrooms and a sofa for the living room.
- New setting *Sections shown* (on the tablet and on the web page, under *Appearance*): hide the weather, the agenda, the shortcuts, the electricity chip, the scores, the timers, the lists, Music or This morning without losing their settings.
- Smoke and carbon monoxide detectors are now a chip at the top ("No smoke", red when one goes off) instead of tiles, in their room and on the home screen; tap it to see each detector. Choose which ones count on the web page (*Home → Whole-house overview → Smoke detectors*).
- Every speaker and TV of a room now has its player card: the choice between card and tile is gone. The list on the web page (*Tools & media → Now playing*) now only decides which players count for the TV icon in the top bar and for the screen saver.
- Music: the card, the poster window and the screen saver show the artist's photo (found by name on Deezer) instead of the album cover; the cover is used when no photo is found. Nothing changes for TV.

## 2026.11.11

- Screen saver redesigned: under the time and the date, a row of roomy panels for the weather, the score and what is playing, instead of stacked lines.
- Player cards are now always shown in their room: sober with a power button when the player is off or idle, with the poster and the controls while it plays. A player that has a card no longer has a tile as well; an unticked player stays a tile. The "after a pause" setting is gone, since the card no longer disappears.
- Screen saver: when several players are playing, the panel shows them in turn, ten seconds each.
- Music icon: it only lights up for music started from Music Assistant, not when a speaker is playing something else (AirPlay, the TV's sound); the Music window marks such a speaker "Other source".

## 2026.11.10

- Now playing card: the poster of what is playing, the show or artist with season and episode, the app, and a progress bar you can drag. The poster is the image Home Assistant gives, the video thumbnail for YouTube, or a search by title (TVmaze, iTunes; TMDB and the YouTube Data API with your own optional keys). The search can be turned off on the web page (*Rooms → Now playing*).
- YouTube on a player that only gives the title (Apple TV): the thumbnail is found from the title and the channel, without a key.
- A game on TV: when the title names two teams of the same league (NHL, NFL, NBA, MLB, MLS), their two logos are shown side by side.
- Live TV (Bell Fibe TV on an Apple TV): the card shows the channel, the poster search also tries the series name alone, and the channel's logo is shown when no poster is found.
- Web page: a button to test the TMDB key.
- Web page: a log of what each player reported and where the poster came from (*Rooms → Now playing → Log*).
- Now playing card: a power button for the players that can be turned off, and an applications button for the players that list them (Apple TV): tap one to launch it.
- Scores: pick your teams' TeamTracker sensors on the web page (*Home → Sports*); a trophy icon in the top bar opens the two logos with the score, and the screen saver shows the score under the weather.
- Screen saver: what is playing (image, title, player, app, channel) under the time and the weather.
- Live TV: the channel number is shown once you have typed it on the web page (*Rooms → Now playing → TV channels*).
- A TV icon in the top bar appears while something is playing; tap it to see the poster in large with the title — all of them side by side when several players are playing.

## 2026.11.9

- Music window for Music Assistant: a ♪ icon at the top opens your favourites, playlists, radio stations and albums, with a search field; choose the speaker (or several together), set the volume, and transfer the music that is playing to another speaker. Shuffle, repeat, a progress bar you can drag, and the list of the titles to come (this one needs a Music Assistant token). Choose which speakers are offered on the web page (*Header tools → Music*); without any, the icon stays hidden.
- Home screen: a chip for the blinds and curtains that are open ("2 blinds open"); tap it to see and close them. Choose which ones count on the web page (*Home → Whole-house overview → Blinds & curtains*). Garage doors and gates are not counted.
- Electricity chip: a meter that is read once a day (Hydro-Québec) shows yesterday's consumption ("65 kWh yesterday") instead of what the last reading added.

## 2026.11.8

- Electricity window: a meter that is read once a day (Hydro-Québec) shows the last 14 days, one bar per day, with the average, instead of a single bar on a 24-hour chart.
- Lists: long-press an item to remove it (or to start a timer with its name).
- Calendar: a bell next to the events that have a reminder.
- Automatic weekly copy of the configuration, kept on the tablet without the secrets; download or restore one from the web page (Connection & security → Backup).
- "1 unlocked" / "2 unlocked" instead of "unlocked(s)".
- Web settings page rebuilt: a menu on the left with nine sections (Rooms, Home, Header tools, Appearance, Screen & sleep, Alerts & sounds, Connection, Security & backups, About) instead of six tabs, one column of settings rows, long lists folded with a summary of the current choice, long explanations behind "Learn more", a search field, and a drop-down menu on phones. Every setting is still there; some moved to where they belong (Now playing under Rooms, lists and favourite timers under Header tools).
- Web settings page: multiple choices no longer use checkboxes — toggle chips for short lists, tokens with a search field (and drag to reorder) for long ones, and switches grouped by room for the whole-house overview.
- Custom chips: nine colours instead of three, an icon picker (about fifty icons the tablet can draw, with their Unicode code and a reference link), states picked from the entity's real options, and a live preview of each chip.
- Web settings page: This morning sources are compact rows you drag and open, with the feed status and grouped suggestions; the room editor has clean rows with rename and remove on hover, type filters as chips, and an "already in <room>" note.

## 2026.11.7

- Background: a theme **or** a wallpaper, one or the other. The settings show a single choice (Theme / Wallpaper) with the matching list underneath; choosing one turns the other off, and coming back to *Theme* brings back the last theme used (or the season's).
- Your own photo as the wallpaper: send it from the web page or pick a file on the tablet. It is reduced to the screen size, kept only on the tablet, straightened if the phone saved it sideways, and covered with a veil that depends on the skin so the text stays readable. Pastel and Neon take their colour from it. Demo mode never shows it.
- Home Assistant: new **Background** select (Theme / Wallpaper); the Wallpaper select gains "My photo". Picking a wallpaper sets Theme to "None", and picking a theme switches Background to Theme. An automation that sets the theme will therefore replace a wallpaper: add a condition on Background if you want to keep it.

- Shopping and to-do lists: Home Assistant to-do lists behind a header icon with the number of items left; tick, add, remove the ticked ones, several lists as tabs. Chosen on the web page.
- Now playing card in a room, only while one of its speakers or its TV is playing: title, player, pause, previous, next and volume. The home screen does not show it, and the web page lists the players of your rooms so you choose which ones show the card.
- Weather: tap the card for the next 24 hours, hour by hour. Calendar: tap an event for its end time, place and description.
- Favourite timers: named timers started with one tap, set on the web page. Home Assistant gets "Running timers", "Next timer ends" and a "Timer finished" event.
- Notification history: the last 20 read notifications can be read again from the bell, which stays dimmed in the header while there are some.
- Automatic theme: follows the date (the holidays you tick, otherwise the season), without Home Assistant. New "Theme shown" sensor.
- Wallpaper: "Immich photo of the day" (a new photo of the photo-frame album every day) and an adjustable veil on the photo.
- Crash journal: the last fatal error is kept and shown in About (tablet and web page), with "Last start" and "Last crash" sensors in Home Assistant.
- Fix: a temperature just below zero was shown as "-0°".
- Settings no longer look empty after a Home Assistant restart: an entity list taken while Home Assistant is still starting is not kept, the web page asks again by itself, a current choice always stays visible in its list, and *None found* replaces *Connection required* when Home Assistant simply has no entity of that kind.
- Electricity: tick power or energy sensors on the web page; the first makes a chip on the home screen, and the chip (or the peak chip) opens a window with the coming peaks, the sensors and the last 24 hours.
- Calendar reminders: from an event's window, ask to be reminded 15 min or 1 h before, or the day before; the reminder is a notification with a sound and survives a restart.
- Grocery lists are sorted by aisle; long-press an item of a list to start a timer with its name.
- Hourly forecast: feels-like temperature and wind; a moon instead of the sun at night, on the weather card too.
- Timers: a warning with a "Turn it up" button when the tablet's alarm volume is at zero.
- Web page: "Refresh entities" button; the entity list is read again after every reconnection to Home Assistant. "Test the crash journal" in About.
- After a fatal error the app reopens by itself two seconds later instead of staying frozen behind Android's "has stopped" window.
- Shortcuts show in the room they belong to (the room of their Home Assistant area, or the one chosen on the web page); a shortcut with no room stays on the home screen.
- A room is always laid out in the same order: cameras, shortcuts, Now playing card, then the tiles.
- Home screen chips: choose on the web page which lights, locks, doors and windows count in "10 on", "2 doors open"…; a kind with nothing ticked shows no chip.
- Electricity chip: an energy meter shows today's consumption, or what the last reading added when it is read once a day ("+65 kWh · last reading"), instead of its running total. The tile of a power or energy sensor in a room opens the Electricity window.
- Now playing card: TV icon and app name for a show or a film; choose how long it stays after a pause (not at all, 10 or 30 minutes, or as long as the pause lasts); voice assistants are unticked by default.
- Whole-house overview: appliance doors and the door state published by a lock are unticked by default.
- A media player that is on but playing nothing shows "Inactive"; the weather card rounds the temperature to the degree.
- Tablet settings: the Display tab lists what is set on the web page.

## 2026.11.6

**Skins**

- Skins: a new way to draw the whole app while keeping the theme and wallpaper. **HomeKit** (the current look), **Minimal** (thin lines, light text, coloured icon and dot when on, outlined chips), **Paper** (light paper tinted by the theme, bordered cards, serif titles), **Pastel** (large soft cards in tones from the theme), **Neon** (dark, outlined, glowing in the theme's colour, monospaced digits), **Compact** (smaller, more devices per row) and **Large print** (very large high-contrast text, 3 tiles per row). Applies to the home screen, rooms, control windows, notifications, timers and This morning, not to the settings screens. Choose it on the tablet, the web page or with the new "Skin" select in Home Assistant. Each skin is one self-contained definition in the code, so adding one is simple.
- Night skin: an optional second skin with its own time range (e.g. Paper by day, Neon in the evening). The tablet switches by itself, never under your finger or while a window is open. On the tablet, the web page and in Home Assistant ("Night skin" select).
- Large print: the header keeps its chips on one row (alerts first) with a **+N** chip that opens the full list, so the rooms are visible again. Compact: long statuses are shortened (thermostat `20.5° → 21°`).

**Home screen**

- This morning: during a chosen time range, a ☀️ icon next to the bell (blue dot until read, back when a source changes) opens a full-screen panel with the sources you choose. No card on the home screen, so it takes no room.
  - News feeds: a title and the link of any RSS / Atom feed (XML), read directly by the tablet; stories in two columns with picture, title, summary and time; tap to expand; 4–12 stories; **Test** button on the web page; one-tap suggestions for Québec news sites. Tolerates feeds that are not strict XML; a feed that fails keeps its last stories.
  - Texts: an entity's state or attribute (Markdown), shown as cards side by side.
- Electricity peaks (e.g. Hydro-Québec): chip "Peak tomorrow / today" then red "Peak now · ends HH:MM", from a chosen calendar, with an optional reminder (30 min–3 h before) in the notification center.
- Weather alerts: chips from the alert-count sensors you pick (Environment Canada warnings, watches, advisories), with details on tap.
- Custom chips: entity + states + text + colour (e.g. "🧺 Washer to empty").
- Shortcuts: large buttons for chosen scripts, scenes and buttons on the home screen.
- The weather alerts window takes the height of its text instead of most of the screen.

**Notifications**

- Notification action buttons: up to 3 buttons (`actions`: title, service, entity_id, data) that call a Home Assistant service and mark the notification read.

**Settings**

- Settings reorganised the same way on the tablet and the web page: **Display** (appearance, dashboard, screen brightness and sleep, screen saver), **Sounds & alerts** (sounds and quiet hours, notifications, camera alerts), **Connection**, **Security**. New **Brightness** setting on the tablet and the web page (it was only in Home Assistant). Settings that depend on a switch are hidden (tablet) or greyed out (web) while it is off.
- Web page, Home tab reorganised like the home screen: quick links, then Header (who's home), Chips (collections, electricity peaks, weather alerts, custom chips), Weather and calendar, Shortcuts, This morning — one topic per card. The order of floors moved to the Rooms tab, under the list of rooms. Who's home lists only the companion-app people and per-person presence sensors, with the current selection on top; room detectors and tracked devices are folded under "Other sources" with a search field.
- Home Assistant entities follow the conventions: the tablet's settings are in **Configuration**, battery and technical values in **Diagnostic**; durations, memory (now in MB) and the power source (a list of values) have proper device classes. Home Assistant may ask once to confirm the unit change of "Memory used" in its statistics.

**Fixes**

- Fix: the app could close by itself when the connection to Home Assistant was cut while it was writing to it (switching to demo mode right after another change, or changing the server). The connection is now closed cleanly, and this network-library error can no longer close the app.
- Fix: a timer that ended while the settings or a camera were open rang with no visible way to stop it; the dashboard now comes back to the front with the card.
- Fix: changing the tablet's language no longer logs "Invalid option" errors in Home Assistant for the Theme, Wallpaper and Screen saver selects. Each language now has its own MQTT state topic for these lists, and the value is published before the list, so Home Assistant never reads a value in the other language.
- Fix: the "Screen shown" sensor kept the previous language after a language change.

**Also**

- Faster and lighter: the header is recalculated once per burst of sensor changes, saved lists are decoded once, and a command from Home Assistant no longer republishes every state.
- Demo mode shows examples of every new home-screen feature (peak, weather statement, collections, washer chip, This morning, shortcuts); help page updated with new screenshots.
- Demo mode also hides the MQTT server, account and device name, and no longer lets the example values be saved over the real ones.
- Under the hood: unit tests (feeds, notifications, time ranges, translations, readability of every skin) run on every push on GitHub; the main screen's code is split by feature; two unused translations removed.

## 2026.11.5

- Notification center: every notification shows for at most 30 s (configurable, 10 s–5 min; shorter if the automation asks). One not confirmed with **OK** stays unread: a bell with a red counter appears next to the time. Tapping the bell opens the list of unread notifications (newest first, with icon, title, message and time). Open one to read it (it is then marked as read), select several (or long-press) and mark them as read, or mark all as read. Unread notifications survive restarts and updates (50 at most).
- New Home Assistant entities: sensor "Unread notifications" and number "Notification duration".
- An emoji the tablet cannot draw (too recent for Android 8) is replaced by 💬 instead of an empty box.
- Notification tags: a notification with the same `tag` replaces the previous one, and the message `clear_notification` with that tag removes it from the tablet (like on phones), e.g. when the vacuum is back on its base.
- Quiet hours (default 22:00–07:00): no notification sound except red alerts, and the screen saver turns black. Switch "Quiet hours" in Home Assistant.
- Kitchen timers: timer button next to the time, quick durations (1 min to 1 h) or a custom one, several timers at once with +1 min, pause and cancel; the remaining time shows in the header; when one ends, an alarm rings (up to 2 min) with a large card until OK.
- Collection chips on the home screen: "Recycling tomorrow / today" (blue bin) and "Garbage tomorrow / today" (green bin), from a calendar and a keyword chosen for each on the web page (Home tab).
- Photo frame screen saver: photos from an Immich album or your favourites, read directly from Immich with an API key of the app (encrypted on the tablet), changing every 30 s (10 s–5 min), with the time and weather in a corner. Videos are skipped.
- Camera alerts also go to the notification center: title with the camera name, time, and a thumbnail of the camera captured a few seconds after the detection (no description). Open one to see the capture large. At most one entry per camera and type per minute; captures are deleted once read.
- Notification sounds switch: turn every notification sound off at all times (timers still ring). Also a switch in Home Assistant.
- Settings reorganised: a new **Sleep & sounds** tab (sleep, screen saver, sounds and quiet hours, notifications, camera alerts); the Display tab keeps appearance and dashboard options. The web page uses the same groups.
- When Home Assistant does not respond: the tiles are greyed out (last known state) under the "Offline · retrying…" banner, and tapping a device says the command can't be sent instead of doing nothing. The app reconnects by itself (tested: about 15 s after the network came back, MQTT a few seconds later).
- Help page (README): new sections for notifications (with a ready-made helper script), kitchen timers, and sleep / screen saver / sounds; new screenshots (notification center, timers, Sleep & sounds tab, collection chips).
- Fix: the agenda showed some events one day early ("Today" for tomorrow evening), and the forecast labelled tomorrow as "Today" in the evening.

## 2026.11.4

- Eufy cameras: the live view now turns on the camera's RTSP stream switch itself, waits for the stream address, and turns it back off when closed (the switches reset to off whenever the integration restarts).
- New camera alert: when a room camera detects a person (Eufy `event.<camera>_detection` with event_type person, or a `binary_sensor` person detector), its live view opens full screen for 20 s (10–60 s, setting in Display → Cameras and on the web page). The countdown starts with the first video frame; touching the screen keeps the live view open. Option "Trigger on: person only / any motion"; the banner says "Person detected" or "Motion detected".
- Doorbell alert: when someone rings a doorbell camera (`event.<camera>_doorbell` ring, or `binary_sensor.<camera>_ringing`), its live view opens with a "Someone is at the door" banner, whatever the person/motion setting. Can be turned off separately.
- Wake on motion (optional, off by default, only on tablets with a front camera): the front camera watches for someone in front of the tablet at very low resolution and prevents or ends dimming. Frames are analysed in memory and never saved or sent. Needs the camera permission, asked on the tablet.
- Notifications from Home Assistant (`notify.send_message` on the tablet's notify entity) now appear in a card centred over the dashboard: optional title, emoji icon, accent colour, camera snapshot, sound and duration (JSON message), countdown bar, OK button. A message received while another screen is open is shown on return.
- Screen saver choice: a black screen, or the time (no seconds), date and current weather, drifting slightly every minute to avoid burn-in. Adjustable brightness for the time-and-weather screen (1–60 %). Available in the tablet settings, on the web page and as Home Assistant entities (select "Screen saver", number "Screen saver brightness").
- Robot vacuums (`vacuum.*`): tile with state and battery (e.g. "Docked · 100 %"), new "Cleaning" category, and a control window with Start/Resume, Pause, Stop and Return to base; the current action is highlighted.
- Long device names wrap onto two lines on the tiles instead of being cut; on the web page, hovering a device shows its full name and ID.
- Tablet battery next to the time: percentage and a small battery icon (green with a bolt while charging, red under 20 %). Can be hidden in the settings, on the web page or from Home Assistant (switch "Show battery").
- Updates now live in the About tab (tablet and web page); the tablet settings tabs are Rooms, Display, Connection, Kiosk and About.
- Help page (README) updated with new screenshots: notifications, screen saver, vacuum controls, chip quick actions, About tab.

## 2026.11.3

- Home screen: the summary chips only show what needs attention (lights on, unlocked locks, open doors and windows).
- Tapping a chip lists those devices with a quick action button (turn off / on, lock / unlock); the list updates live.
- New About tab in the tablet settings and on the web page: version, build, GitHub links (repository, release notes, issues), tablet, Android and Home Assistant versions, connection status, uptime, license.

## 2026.11.2

- Fix: Wi-Fi updates now show Android's install confirmation (the installer's answer never reached the app on Android 8+).
- TileHouse reopens by itself after an update.
- An installation error is no longer hidden by the next automatic update check.

> 2026.11.1 cannot update itself over Wi-Fi: install 2026.11.2 manually once (download the APK and open it).

## 2026.11.1 — first public release

- HomeKit-style dashboard for Home Assistant: rooms, tiles, long-press controls (lights, fans, covers, thermostats, media).
- Home screen: greeting, who's home (person, device_tracker and room-presence sensors such as ESPresense/Bermuda),
  weather with 5-day forecast, calendar, house summary, rooms grouped by Home Assistant floors.
- Header chips for temperature, humidity, motion, doors, windows, leaks and locks, with details on tap.
- Cameras: snapshots, full-screen live view (RTSP or HLS), PTZ by swiping (PTZ buttons or ONVIF).
- Web configuration page on port 8080: rooms, devices, custom names, home screen, display, connection, PIN, backup/restore, updates.
- Tablet exposed to Home Assistant via MQTT discovery (battery, charging, screen, brightness, theme, notifications, update entity…).
- 18 season and holiday themes, 5 wallpapers.
- Updates over Wi-Fi: GitHub releases (checked every 6 h), Home Assistant update entity, or APK upload from the web page.
- Demo mode with a fictional house.
- English and French interface.
- Secrets encrypted with the Android Keystore.
