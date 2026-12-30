<p align="center">
  <img src="docs/logo.svg" width="96" alt="TileHouse logo">
</p>

<h1 align="center">TileHouse</h1>

<p align="center">
  <b>A lightweight, HomeKit‑style Home Assistant dashboard for wall‑mounted Android tablets.</b><br>
  Native Android app · No WebView · Runs smoothly on old 2 GB tablets
</p>

<p align="center">
  <a href="https://github.com/gharl77/TileHouse/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/gharl77/TileHouse?label=release&cacheSeconds=300"></a>
  <img alt="Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-3ddc84">
  <img alt="License: MIT" src="https://img.shields.io/badge/license-MIT-blue">
</p>

<p align="center">
  <img src="docs/screenshots/home.png" width="860" alt="TileHouse home screen">
</p>

TileHouse turns an Android tablet into a kiosk panel for [Home Assistant](https://www.home-assistant.io/).
You build the dashboard **inside the app**: pick your rooms and devices, rename them for the tablet only, and get a clean, touch‑friendly
interface inspired by Apple Home. It is not a Lovelace dashboard in a browser: it is a native app written to stay fast and
memory‑light on aging hardware (developed on a Samsung Galaxy Tab A 10.1, SM‑T580, Android 8.1, 2 GB RAM).

> All screenshots on this page come from TileHouse's built‑in **demo mode**: a fictional house with invented devices.

---

## Contents

- [Highlights](#highlights)
- [Installation](#installation)
- [First setup](#first-setup)
- [Features in detail](#features-in-detail)
  - [Home screen](#home-screen)
  - [Safety alarms, everyday helpers and home health](#safety-alarms-everyday-helpers-and-home-health)
  - [Rooms](#rooms)
  - [Detailed controls](#detailed-controls)
  - [Cameras](#cameras)
  - [Notifications](#notifications)
  - [Kitchen timers](#kitchen-timers)
  - [Sleep, screen saver and sounds](#sleep-screen-saver-and-sounds)
  - [Header sensors](#header-sensors)
  - [Themes and wallpapers](#themes-and-wallpapers)
  - [Skins](#skins)
  - [Web configuration page](#web-configuration-page)
  - [Tablet settings](#tablet-settings)
  - [The tablet as a Home Assistant device (MQTT)](#the-tablet-as-a-home-assistant-device-mqtt)
  - [Demo mode](#demo-mode)
  - [Backup and restore](#backup-and-restore)
  - [Languages](#languages)
- [Updating over Wi‑Fi](#updating-over-wifi)
- [When Home Assistant is unreachable](#when-home-assistant-is-unreachable)
- [Security and privacy](#security-and-privacy)
- [Performance](#performance)
- [Building from source](#building-from-source)
- [Versioning](#versioning)
- [License](#license)

---

## Highlights

- **HomeKit‑style tiles** for lights, switches, plugs, fans, covers, locks, thermostats, media players, scenes, scripts, buttons and sensors.
- **Home screen** with greeting, weather and 5‑day forecast, calendar, who's home, and rooms grouped by Home Assistant floors.
- **Cameras** with periodic snapshots and a full‑screen **live view** (HLS or RTSP), including **PTZ by swiping**.
- **Camera alerts**: the live view pops up when a camera sees a person or when someone rings the doorbell.
- **Notifications from Home Assistant** in a card in the middle of the screen, with title, icon, colour and camera snapshot, and a
  **notification center** (bell with an unread counter) for the ones nobody confirmed.
- **Screen saver** with the time and weather, a comic-book **night city**, a radar sweep of the house, a photo frame or a black screen, and optional **wake on motion** with the tablet's front camera.
- **Robot vacuums**: state, battery, start / pause / stop / return to base.
- **Music** with Music Assistant: favourites, playlists, radio and albums, on the speakers you choose, with volume, shuffle,
  repeat, queue and transfer to another speaker.
- **Scores** of your teams (TeamTracker), with the two logos, in the top bar and on the screen saver.
- **Kitchen timers**, **collection reminders** (recycling, garbage) and a **photo frame** screen saver (Immich).
- **Quiet hours**: silent notifications and, if you want, a black screen at night.
- **Smoke and carbon monoxide alarm**: full red screen and siren when a detector goes off, until someone silences it.
- **Family messages**: short notes pinned at the top of the home screen, written on the tablet or from the web page.
- **Everyday helpers**: tracked appliances (3D printer, washer, oven…), a good-night summary, a birthday banner, a screen-cleaning mode and a confirmation before unlocking a door or opening the garage.
- **Home health**: chips for low batteries and devices offline, only when there is a problem.
- **Two ways to get around** (*Appearance → Navigation*): **Rooms on the home screen** — the home screen lists the rooms and the tools sit at the top right — or **Rooms on the left of the screen** — the rooms stay in a rail on the left, and in a room the camera and the players sit side by side, with idle players on a single line. Independent of the skin. With the rooms on the left the home screen also shows previews of the tools (lists, running timers, the game in progress), your favourite devices as tiles and the cameras you choose (*Home → Home favourites*, *Tool previews* and *Home cameras* on the web page).

  | Rooms on the left: home | Rooms on the left: a room |
  |---|---|
  | <img src="docs/screenshots/side-home.png" alt="Home screen with the room rail on the left"> | <img src="docs/screenshots/side-room.png" alt="A room with the camera and the player side by side"> |

  <img src="docs/screenshots/side-home-extras.png" width="860" alt="Home screen with list previews, favourite devices and cameras">
- **Sections shown**: hide what you do not use — weather, agenda, shortcuts, electricity chip… — in the settings or on the web page (*Appearance → Sections shown*); a hidden section keeps its settings.
- **Top buttons**: each tool next to the clock — scores, timers, lists, Music, This morning, the notification bell — can be removed (*Appearance → Top buttons*); its home card or preview goes with it, and without the bell notifications still pop up when they arrive.
- **Home screen by priority** (optional): a *Needs attention* area, quiet chips, and cards you choose, size and order for each time of day — weather, calendar, news, electricity, now playing, a room, a device, a camera.
- **Header chips** summarising temperature, humidity, motion, doors, windows, blinds and curtains, leaks, smoke detectors and locks, tap for the details and quick actions.
- **Web configuration page** served by the tablet itself: set everything up comfortably from a computer or phone.
- **MQTT discovery**: the tablet shows up in Home Assistant as a device (battery, charging, screen, brightness, theme, notifications, updates…).
- **18 themes** for seasons and holidays, plus 5 wallpapers.
- **Updates over Wi‑Fi** from GitHub releases, from Home Assistant, or by uploading an APK.
- **English and French**, automatic by default.
- **Demo mode** to try everything without Home Assistant.
- Secrets (HA token, MQTT password, PIN, Immich, Music Assistant, TMDB and YouTube keys) **encrypted with the Android Keystore**.

---

## Installation

### What you need

| | |
|---|---|
| Tablet | Android **8.0 or newer** (API 26+). Tested on Android 8.1. |
| Home Assistant | Any recent version reachable on your network. |
| Optional | An MQTT broker (e.g. the Mosquitto add‑on) to expose the tablet in Home Assistant. |

### 1. Download the APK

On the tablet, open the [latest release](https://github.com/gharl77/TileHouse/releases/latest) in the browser and download
`TileHouse-<version>.apk`. (You can also download it on a computer and copy it to the tablet over USB.)

### 2. Allow the installation

Android blocks apps that don't come from the Play Store by default. When you open the APK, Android shows a prompt:

1. Tap **Settings** in the prompt.
2. Turn on **Allow from this source** for the app you used to open the APK (your browser or file manager).
3. Go back and tap **Install**.

> On Samsung tablets the setting lives under *Settings → Biometrics and security → Install unknown apps*.

### 3. Open TileHouse

The first screen offers two choices: **Open settings** to connect your Home Assistant, or **Try the demo** to explore with a fictional house.

### 4. Make it a kiosk (recommended)

In TileHouse: *Settings → Kiosk → Set as home app*, choose **TileHouse** and **Always**.
TileHouse now starts with the tablet, and the Home button always brings you back to it. On Android 10 and later this is also what
brings the dashboard back by itself after an update, and what keeps the timers and the alarms running: Android may pause an app
that is not in front.

Other useful Android settings for a wall tablet:

- *Display → Screen timeout*: set it to the maximum. TileHouse keeps the screen on and dims it itself after the delay you choose.
- *Developer options → Stay awake* (while charging), if the tablet is always plugged in.
- Battery optimisation: exclude TileHouse so Android never stops it.

### Install from a computer (optional)

With [ADB](https://developer.android.com/tools/adb) and USB debugging enabled:

```bash
adb install TileHouse-<version>.apk
```

---

## First setup

1. **Create a long‑lived access token** in Home Assistant: click your profile (bottom left) → **Security** tab →
   **Long‑lived access tokens** → **Create token**. Copy it.
2. **Connect the tablet.** The easiest way is the **web configuration page**: TileHouse shows its address on the welcome screen
   (for example `http://192.168.1.42:8080`). Open it from a computer on the same Wi‑Fi, go to **Connection**,
   enter your Home Assistant address (for example `http://homeassistant.local:8123`) and paste the token.
3. **Add rooms.** Click **Import HA areas** to create one room per Home Assistant area with its main devices, or **+ Add a room** to build
   them by hand. Then pick devices from the list on the right.
4. **Set up the home screen** (weather, calendars, people) in the **Home** tab, and the floor order in the **Rooms** tab.
5. **Set a PIN** on the tablet (⋮ → settings → **Access**) so nobody else on your network can change the configuration. The first
   PIN is chosen on the tablet itself; the web page can change it afterwards.

Everything can also be done directly on the tablet, from the ⋮ menu in the top‑right corner.

---

## Features in detail

### Home screen

<img src="docs/screenshots/home.png" width="860" alt="Home screen">

- **Greeting** that follows the time of day (or the active holiday theme), with **who's home** underneath.
- **Weather card**: current condition, temperature, humidity and wind, plus a **5‑day forecast**
  (any `weather.*` entity, via `weather.get_forecasts`). **Tap it** for the next 24 hours, hour by hour: condition, temperature,
  feels-like temperature (when it differs by 2° or more), chance of rain and wind (when the weather source provides hourly
  forecasts). At night a moon replaces the sun, even when the weather source says "sunny" (from Home Assistant's `sun.sun`).
- **Calendar card**: upcoming events from the calendars you choose (today and the next few days), colour‑coded by calendar.
  **Tap an event** to see its end time, place and description, and to ask for a **reminder** (15 min or 1 h before, the day
  before at 7 pm; for an all-day event, the day before or that morning). The reminder arrives in the notification center with a
  sound, is kept on the tablet across restarts, and can be cancelled from the same window. A small bell marks the events
  that have a reminder. If the event moves, its reminder follows. If it is no longer on the calendar when the reminder is due,
  the reminder still rings, in orange, and says that the event may have been cancelled.
- **Music** (♪ next to the lists, needs the Music Assistant integration): pick the Music Assistant speakers you want on the web
  page (*Tools & media → Music*); the icon appears and turns to the accent colour while one of them plays music from Music Assistant (not when the speaker
  is playing something else, such as AirPlay from a phone or the TV's sound; the window then marks it "Other source"). The window has the
  speakers on the left (**where to play**: tick one, or several to play together, each with its volume), the library on the
  right (favourites, playlists, radio, albums, and a search field) and what is playing at the bottom with shuffle, repeat
  (off, whole queue, one title), previous, pause and next, plus the title that comes next and the position in the queue
  ("Up next: … · 3 of 442"). A **progress bar** shows the position in the title; drag it to move. The **queue button** lists
  the titles to come (tap one to jump to it): Home Assistant does not expose the queue, so this asks the Music Assistant
  server directly and needs a token from Music Assistant, pasted on the web page (*Tools & media → Music → Queue*; the server
  address is guessed from Home Assistant's, port 8095, and can be changed there). Without a token everything else works.
  **Transfer** moves the music that is playing to another speaker, where it carries on from the same spot.
  When Music Assistant refuses a title, or a speaker accepts the music but does not start within ten seconds, the window says
  so in red instead of waiting. The covers are downloaded from the addresses Music Assistant gives, which are often your music
  service's servers on the internet.

  <img src="docs/screenshots/music.png" width="860" alt="Music window">

- **Scores** (🏆 in the top bar, needs Home Assistant's TeamTracker integration): pick the sensors of your teams on the web page
  (*Tools & media → Sports*). The icon appears when one of them is playing (it turns to the accent colour), starts within twelve
  hours or finished less than eight hours ago. Tap it for the two team logos with the score between them, the period and
  clock (or the start time, or "Final") and the last play. The **screen saver** shows the same score under the weather.
- **Shopping and to-do lists** (☑ next to the timer): the Home Assistant to-do lists you choose on the web page
  (*Tools & media → Shopping and to-do lists*) open from a header icon that shows how many items are left. Tick an item, add one with
  the keyboard, remove the ticked ones; several lists become tabs. Changes made elsewhere (phone, voice assistant) show up, and
  the other way round. A grocery list is sorted **by aisle** (fruit & vegetables, dairy, meat, bakery, frozen, drinks, pantry,
  household), recognised from common French and English words; a list that isn't groceries stays as it is. **Long-press an
  item** to remove it from the list, or to start a kitchen timer with its name ("Bread · 45 min").

  The weather window shows the active weather alerts first, then the next hours, then the **next days** with highs, lows and the
  chance of rain. Its **Radar** button shows the image of a radar camera of Home Assistant (for example Environment Canada's,
  to enable there), found by its name or chosen on the web page (*Home → Weather alerts*).

  | Lists | Weather window |
  |---|---|
  | <img src="docs/screenshots/lists.png" alt="Shopping list"> | <img src="docs/screenshots/hourly-forecast.png" alt="Hourly forecast"> |

  <img src="docs/screenshots/event-detail.png" width="640" alt="Calendar event with its reminder choices">
- **Header summary** for the whole house, showing only what needs attention: lights on, unlocked locks, open doors, open windows, open blinds or curtains
  (nothing at all when everything is off, locked and closed). Tap a chip to see which devices, with a **Turn off** / **Lock** button
  on each one that can be controlled.
  **You choose what counts** on the web page (*Home → Whole-house overview*): the lights, locks, doors, windows and blinds or curtains of your rooms
  are listed by kind with their room, all ticked at first. Untick a device and it no longer counts (an inside door that is
  always open, a night light); untick a whole kind and its chip disappears. Appliance doors (fridge, freezer, washer…) and the
  door state published by a lock are **unticked by default**, marked as such in the list; tick them again if you want them.
  **You choose the normal state** in the same card, for lights, doors, windows and blinds: *normally off / closed* (the default)
  or *normally on / open*. A chip disappears when everything is in its normal state and only reports the exceptions: with
  blinds normally open, *8 blinds open* gives way to *2 blinds closed* once you close two. This applies to every chip — the
  classic home screen, the home screen by priority and the header of each room. A device that cannot be reached counts neither way.
  With blinds *normally open*, the chip says *curtains closed*, *blinds closed* or *blinds and curtains closed*, as it does for
  what is open. **A device you untick no longer counts in its room either**: the chip in the room's header follows the same list.
- **Rooms by floor**: rooms are grouped using your Home Assistant floors, in the order you choose. Rooms without a floor appear under *Other rooms*.
- **Collection reminders**: "Recycling tomorrow" (blue bin) or "Garbage today" (green bin) chips. On the web page
  (*Home → Collections*) pick a calendar and a keyword for each: an event counts when its title contains the keyword
  (case and accents ignored; empty = every event of that calendar). Both can use the same calendar.
- **Electricity peaks** (e.g. Hydro-Québec): "Peak tomorrow 06:00–09:00" the day before and the same day, then a red "Peak now ·
  ends 09:00" during the peak, from the calendar you pick (*Home → Electricity*). An optional reminder (30 min to 3 h
  before) goes to the notification center.
- **Electricity**: tick power or energy sensors on the web page (*Home → Electricity*). The first one makes a chip ("2.4 kW";
  for an energy meter that only counts up, the consumption since midnight — "42 kWh today" — or, when the meter is read once a
  day like Hydro-Québec's, yesterday's consumption, since today's stays at zero: "65 kWh yesterday"). In a room, the tile of a power or energy
  sensor opens the same window with that sensor's curve. Tap the chip, or the peak chip, for the **Electricity window**: the peak in progress or coming, every ticked sensor, and the last
  24 hours of the first one (a curve for a power sensor, consumption per hour for an energy meter). A meter that is read
  once a day, like Hydro-Québec's, shows the **last 14 days** instead, one bar per day, with the daily average.

  <img src="docs/screenshots/energy.png" width="640" alt="Electricity window">
- **Weather alerts**: pick the sensors that count the alerts in effect (Environment Canada: warnings, watches, advisories); a chip
  appears when one is above 0 (red for a warning), tap it for details.
- **Custom chips**: show a chip when an entity is in a given state, e.g. "🧺 Washer to empty" when the washer status is *To empty*.
  On the web page (*Home → Custom chips*) each chip is shown as it will look, with its rule in plain words; open it to edit:
  - the **states** are picked from the ones the entity can really take (the options of a drop-down helper, plus its current
    state), with a field for any other state;
  - an **icon** from a set of about fifty that the tablet can draw, with a search by name; each shows its Unicode code
    (`U+1F9FA` for the laundry basket). Any other emoji can be pasted at the start of the text — the tablet (Android 8) draws
    those up to [Emoji 5](https://emojipedia.org/emoji-5.0);
  - a **colour** among nine: neutral, orange, red, yellow, green, teal, blue, purple and pink. Orange and red are alerts and
    come before the other chips.
- **Shortcuts**: large buttons for the scripts, scenes and buttons you choose. A shortcut shows **in the room it
  belongs to, under the cameras** — the room of its Home Assistant area, or the one you pick next to it on the web page (*Home → Shortcuts*) — and
  stays on the home screen when it has no room (or when you pick *Home*). A scene that already has its tile in the room isn't
  shown twice.
- **This morning** (☀️ next to the bell): during a time range (default 05:00–10:00), a sun icon appears at the top, with a blue
  dot until you have read the content. Tap it to open a full-screen panel with the sources you choose (*Tools & media → This morning* on
  the web page):
  - **News feeds**: a title and the link of any RSS or Atom feed (XML). The tablet reads the feed itself (no Home Assistant
    integration needed) and shows the stories in two columns, with picture, title, start of the summary and time
    ("2 h ago"); tap a story to read its whole summary. Choose how many stories (4–12). The **Test** button checks the link.
    Feeds are re-read every 20 minutes; a feed that doesn't answer keeps its last stories. Suggestions in one tap: Radio-Canada,
    La Presse, Le Devoir, Journal de Montréal, Journal de Québec, TVA Nouvelles.
  - **Texts**: the state or an attribute of an entity (Markdown), e.g. the sections of a morning summary generated in Home
    Assistant, shown as cards side by side.

  The dot comes back when a source changes (a new story or a new summary).

  <img src="docs/screenshots/morning-card.png" width="860" alt="This morning: weather, commute and local news">

- **Kitchen timers** (⏱ next to the time), **This morning** (☀️) and the **notification bell** with the number of unread notifications — see
  [Kitchen timers](#kitchen-timers) and [Notifications](#notifications).
- **Clock and date** (optional) in the top‑right corner, with the **tablet's battery** next to the time (optional; green with a bolt
  while charging, red under 20 %).
- After 3 minutes in a room, the tablet returns to the home screen by itself.

<img src="docs/screenshots/home-floors.png" width="860" alt="Rooms grouped by floor">

<img src="docs/screenshots/chip-detail.png" width="860" alt="Lights that are on, with a Turn off button on each and Turn all off at the bottom">

The details of the *lights on*, *blinds open* and *unlocked* chips end with one button: **Turn all off**, **Close all** or
**Lock all**. It only ever turns off, closes or locks, and disappears once there is nothing left to do. A chip whose normal state
is *on / open* counts what is off or closed: its window lists exactly those, and has no such button.

**Who's home** accepts several kinds of entities, so it works with any presence setup:

| Entity | Counts as "home" when… |
|---|---|
| `person.*` (companion app) / `device_tracker.*` | state is `home` |
| `binary_sensor.*`, `input_boolean.*` | state is `on` |
| Room‑presence sensors (ESPresense, Bermuda…), e.g. `sensor.riley_presence` | state is anything but an absence (`not_home`, `away`, `unknown`…) |

A sensor that is `unavailable` says nothing: the person is counted neither at home nor away until it answers again.

### Safety alarms, everyday helpers and home health

**Safety alarms.** When a smoke, carbon monoxide or gas detector placed in a room turns on, the tablet wakes up, sounds a siren
and shows a full red screen with the detector, its room and the time, until someone taps *Silence the alarm*. A **water leak**
detector does the same in blue, with a softer two-beep sound. Both ignore quiet hours and the notification sound switch, come in
front of the settings or a camera, and leave an entry in the notification centre. If the tablet's alarm volume is too
low to be heard, a real alarm raises it: below half of the maximum for smoke, carbon monoxide and gas, at its lowest for a water
leak. A detector that **stops answering during its alarm** (burnt, unplugged, Home Assistant restarting) does not stop it:
the siren goes on and the screen says *the detector no longer responds*. *Test the alarm* (tablet and web page, *Alerts & sounds*)
shows the same screen with the same sound.

| Smoke or carbon monoxide | Water leak |
|---|---|
| <img src="docs/screenshots/safety-alarm.png" alt="Full red alarm screen with a Silence the alarm button"> | <img src="docs/screenshots/leak-alarm.png" alt="Full blue water leak alarm screen"> |

**Confirm before unlocking.** Tapping a locked lock (its tile, or its line in the chip details) asks *Unlock?* with the name of
the door. Nothing is sent without the second tap, and the window closes by itself after 15 seconds. Locking stays immediate.
The tile of a closed garage door or gate asks *Open?* in the same way; closing it stays immediate.

**Family messages.** Short notes pinned at the top of the home screen ("Dinner at grandma's at 6"). Write one on the tablet with
the **+** (keyboard, who signs it, and how long it stays: until midnight, until tomorrow night, or until erased) or from the web
page (*Home → Family messages*). Tap a note to read it in full or erase it. Up to six notes; they stay on the tablet.

| Unlock confirmation | New family message |
|---|---|
| <img src="docs/screenshots/unlock-confirm.png" alt="Unlock? window with Cancel and Unlock buttons"> | <img src="docs/screenshots/family-note.png" alt="New message window with the text, the signature and the duration"> |

**Tracked appliances.** A 3D printer, a washer, an oven: give the entity that holds the appliance's state (web page, *Tools &
media → Tracked devices*); progress, time left, job name and an image (a camera or an image entity) are optional. Attached to a room, the appliance
has a card there, always visible, with its picture, the job, a progress bar and the time left. Without a room, it makes a chip on
the home screen only while it is working ("Washer: Washing · 25 min left"). Idle states (`idle`, `off`, `initial`, `finish`,
`Inactive`…) are recognised automatically, and each appliance can send a notification when it has finished.

<img src="docs/screenshots/tracker-printer.png" width="860" alt="A 3D printer card in a room, with its camera, the job name, a progress bar and the time left">

**Good-night summary.** Ten seconds after the *Good night* shortcut is tapped on the tablet, a window lists what is still on,
unlocked or open, room by room. What the tablet can do has its button (*Turn off*, *Lock*), and *Fix everything* does it all at
once; an open door or window is marked *close it by hand*. An item that gets settled turns green. When nothing is left, the
window says *The house is ready* and closes by itself. Otherwise it closes after one minute without a touch (the ring at the top
right empties as the minute passes), so it does not stay on screen all night. The shortcut is recognised by its name, or chosen
on the web page (*Home → Shortcuts*). **The window only affirms what has answered**: a lock that has just moved reads *Checking…*
for up to a minute; one that does not answer reads *Not responding*, with its last known state, *check in person* — and the house
is never said to be ready until every lock has confirmed. Doors and windows whose sensor does not answer are named. When the
tablet cannot reach Home Assistant, the window says so instead.
The automatic detection needs the full *Good night* in the name (or *Bonne nuit*, *dodo*, *coucher*), so a scene called *Movie night*
does not open it. The same window can follow **any shortcut**: turn on its *Check afterwards* switch on the web page
(*Home → Shortcuts*), for example on a leaving shortcut. The window then carries the shortcut's name. It opens whether the
shortcut is tapped on the tablet or run elsewhere (a phone, a voice assistant, an automation).

**Launch sequence** (scenes only, off by default). After a scene is tapped, a short full screen lists the devices it sets and
follows their **real state**. For a scene created in Home Assistant, TileHouse reads the states the scene asks for: a line turns
to *OK* only when the device really is in that state, and stays *pending* otherwise. For a scene whose content cannot be read
(YAML, an integration), a line turns to *OK* when the device changes and reads *already done* if it did not move. Then *Ready*. The members of a group are listed one by one. A device that cannot be reached is marked *pending*.
A tap closes the sequence at any time. Scripts and buttons have no sequence: a scene says itself which devices it sets, a script
does not. In the shortcuts table, the **▶** button next to a scene's switch plays its sequence on the tablet without activating
the scene.

**The shortcuts table** (web page, *Home → Shortcuts*): one row per shortcut, with where it shows (automatic, the home screen or a
room), a switch for the **launch sequence** (scenes only) and a switch for the **check afterwards**, which opens the window
described above ten seconds after the tap. When a room holds a scene as a tile, a last row has a switch for those tiles.

<img src="docs/screenshots/launch-sequence.png" width="860" alt="Launch sequence of a scene: its devices listed, two of them already OK, and a progress bar">

**Birthday banner.** On the day of an event in your birthday calendar, a banner shows at the top of the home screen: an event named
with a first name gives "Happy birthday, Léa"; a title that already mentions a birthday is shown as is. The calendar is found by
its name, or chosen on the web page (*Home → Calendar*).

**Screen cleaning.** Long-press the clock (or the date): the touch screen is frozen for 30 seconds, with a countdown, so the tablet
can be wiped. Hold a finger still on the panel for 3 seconds to finish early.

| Good-night summary | Screen cleaning |
|---|---|
| <img src="docs/screenshots/night-summary.png" alt="Good night window listing lights on, an unlocked door and open windows"> | <img src="docs/screenshots/cleaning-mode.png" alt="Screen locked for cleaning, with a countdown"> |

**Home health.** Chips that exist only when there is a problem, each with its list on tap: **low batteries** (every battery of the
house at or below a level you choose; phones and tablets are not counted; when a doorbell, a camera, a lock or a smoke, gas or
water detector is among them, the chip names it: *Smoke Detector: battery 4 % · +1*), **devices offline** (devices of your rooms that Home
Assistant can no longer reach; players and cameras are not counted) and **vacuum maintenance** (a filter, a brush or the water
tank of a vacuum that exposes them, such as Dreame, near the end of its life).

**Temperature and humidity history.** In a room, tap the temperature or humidity chip to see the last 24 hours as a curve, with
the current value, the minimum and the maximum.

<img src="docs/screenshots/sensor-history.png" width="640" alt="Temperature of a room over the last 24 hours">

### Rooms

<img src="docs/screenshots/room-living.png" width="860" alt="A room">

- Tap a room on the home screen to open it; the **←** arrow brings you back. **Swipe left/right** to move between rooms.
- **Order of a room**: the cameras always come first, then the shortcuts of the room, then the player cards, then the tiles.
- **Player cards**: every speaker or TV of a room has a card instead of a tile. The card is always there: sober, in a quiet slate tone, when the player is off or
  idle (with a button to turn it on, and its applications), and while it is playing it shows the **poster**, the title, the show or
  artist (with season and episode when the player gives them), the app, a progress bar you can drag when the player gives a
  duration, pause, previous, next, volume, an **applications** button for a player that lists them (an Apple TV: tap one to launch
  it) and, for a player that can be turned off, a power button. The card takes half the width of the room, so two players sit side
  by side. A **TV icon in the top bar** appears while a player is playing; tap it to see the poster in large with the title.
  When several players are playing, the icon shows how many and the window shows all their posters side by side, each with
  its title and its player (up to four, the most recent first; turn the icon off on the web page, *Tools & media → Now playing*). The image frame always has the same size, in the card and in the window; the image fills it, cropped at the edges when its shape differs (a portrait poster, a square cover); only a logo is shown whole. From TMDB the wide image of the show is preferred to the portrait poster. **Where the picture comes from**:
  for **music**, the **artist's photo**, looked up by name on Deezer's public search (the cover Home Assistant gives is used when no photo is found); for everything else, the image Home Assistant gives when there is one; for YouTube, the thumbnail of the video (when the player only gives the
  title and the channel, as an Apple TV does, the tablet looks them up on YouTube's search page and takes the first video;
  this is not an official interface and may stop working, and an optional YouTube Data API key makes it use the official
  search instead); for a **game**, when the title names two teams of the same league (NHL, NFL, NBA, MLB, MLS; English
  nicknames and the usual French ones), their **two logos** side by side, from ESPN's public team lists; otherwise a search
  by title on TVmaze (shows) and iTunes (films, music, podcasts). An optional TMDB key gives better film and series posters
  (test it with the button next to the field). **A result is kept only when it really is the programme**: search engines always
  answer something close, so the title found must be the one that is playing — case, accents, punctuation, a leading article and
  a year in brackets aside; *œ* counts as *oe*, *&* as *and*, *II* as *2*, and titles in any alphabet are compared. A slightly
  longer title is accepted when at least two words agree (*Grande traversée Pacifique* finds *Grande traversée*), but never when
  what is left over is a number: a sequel is not the first film. A person is never kept. With a TMDB key the search goes further: when no visible title matches — a **dubbed film or series** that TMDB
  lists under another name — the tablet reads the full record of the first three results and compares with all their titles,
  original, translated and per country (Quebec's included); and when several series share a title on a TV channel, the one
  **aired by that channel** wins. Among equals, the exact title comes first, then a series on a TV channel, then a Canadian or
  French-language production, then the most popular. **Live TV** (Bell Fibe TV on an Apple TV gives the programme title and the
  channel code): the card shows the channel — and its number once you have typed it on the web page (*Tools & media → Now playing → TV channels*:
  Fibe gives a code, not the number; the codes already seen are listed there) —, the search also tries the part of the title before a dash or a colon
  (*Series - Episode*, *Series: episode*), even a single word — except for a game (*Cup - Reds vs Blues*) —, and when nothing is
  found the **channel's logo** is shown, from a public collection of Canadian channel logos. A channel that collection does not
  have, or whose logo does not load, gets a plate with its name; a name typed under *TV channels* can also bring a logo. A search
  that found nothing is tried again after six hours.
  A **log** on the web page (*Tools & media → Now playing → Log*) keeps the last 150 titles played in your rooms, as each player
  reported them, with a thumbnail of the poster found and where it came from. A title is noted when it starts, even if nobody looks
  at its poster; the poster itself is only searched for when the tablet shows it (a card, the TV icon's window, the screen saver),
  or right away with *Search for the poster* in the log. The log stays on the tablet.
  It says how TMDB recognised a title (*TMDB · original title: The Lost Lighthouse*, *TMDB · aired by TVA*).
  **You have the last word**: each title whose poster came from a search (TMDB, TVmaze, iTunes) has a *Wrong poster* button in
  the log. A refused title is no longer searched and shows the channel's logo; *Restore* undoes it. It applies the next time
  the title plays. **Posters found are kept on the tablet for thirty days**, so after a restart they show at once, without a new search.
  When nothing is certain the channel's logo is shown rather than a doubtful poster; without one, the card keeps an icon. The search sends the title of what is
  playing to those sites: untick *Look for the poster on the internet* to keep to Home Assistant's image. The home screen doesn't show the cards. **You choose which players have a card** on the web page (*Tools & media → Now playing*): every speaker and TV of your rooms is listed and ticked at first, except voice assistants, which "play" at every answer; untick one and it goes back to being a plain tile.
- Devices are shown as tiles, **grouped by category** (Cameras, Scenes, Lights, Climate, Blinds & shades, Media, Plugs & switches,
  Security, Sensors…), or in your own order if you turn grouping off.
- A speaker or TV that is on but playing nothing (an Apple TV on its home screen) shows **Inactive**, which is why it has no
  *Now playing* card.
- **Tap** a tile to toggle it (light, switch, cover, lock, scene, media play/pause…). Active tiles turn white with a coloured icon,
  just like Apple Home; coloured lights use their real colour.
- **Long‑press** a tile for detailed controls.
- Long names wrap onto two lines instead of being cut.
- Names are shortened automatically: *Living Room Ceiling Light* becomes *Ceiling Light* inside the Living Room. You can also give any
  device a custom name **for the tablet only** (Home Assistant is never modified).

<img src="docs/screenshots/room-garage.png" width="860" alt="Garage with a camera, a garage door and a charger">

### Detailed controls

Long‑press a tile to open its control panel:

| Light: brightness slider | Thermostat: target in its arc, current temperature |
|---|---|
| <img src="docs/screenshots/light-dialog.png" alt="Light control"> | <img src="docs/screenshots/thermostat-dialog.png" alt="Thermostat control"> |

| Blind: comes down from the top | Curtain: closes from both sides |
|---|---|
| <img src="docs/screenshots/blind-dialog.png" alt="Blind control"> | <img src="docs/screenshots/curtain-dialog.png" alt="Curtain control"> |

- **Lights**: large vertical brightness slider and power button. A dimmable light can also be set straight from its tile:
  **slide left or right on the tile** and the level fills it; release to apply (all the way left turns it off).
- **Fans**: speed slider.
- **Blinds, shades, shutters and curtains**: a drawn window shows the real position: a blind comes down from the top, a
  curtain closes from both sides (device class `curtain`, or a name with "rideau" / "curtain"). Drag in the drawing to
  set the position; open / stop / close buttons below (up and down arrows for a blind, sideways arrows for a curtain).
  Stop and the drag only appear when the cover supports them. For a garage door or a gate, opening asks for a confirmation here
  too, when *Locks and garage doors* is on.
- **Thermostats** are a chip at the top of their room (current temperature → target), not a tile, and are not shown on the home screen; a tap on the chip opens the card: the target in large inside an arc you can drag, a flame (or a snowflake) that
  lights up while it really heats or cools, and an on/off button; on the right, the current temperature between the
  two arrows that raise and lower the target (step taken from the entity). Mode pills are shown only when there is
  more than one mode besides off.
- **Media players**: volume slider, previous / play‑pause / next and power.
- **Robot vacuums**: the tile shows the state and battery; tap it for Start / Resume, Pause, Stop and Return to base. For a vacuum
  whose integration lists its rooms (Dreame), the rooms appear as chips: pick some, then *Clean N rooms*.

<img src="docs/screenshots/vacuum-dialog.png" width="860" alt="Robot vacuum controls">

### Cameras

- Every camera in a room shows its **latest snapshot**, refreshed every minute while visible.
- Battery cameras that can't produce a snapshot on demand (some Eufy models, for example) fall back to the camera's latest event image
  from Home Assistant.
- Under its name, each camera says **how old its picture is**: *just now*, *26 min ago*, *3 days ago*. A battery camera often
  gives the picture of its last event rather than a live one; TileHouse recognises it and dates it from that event. When the
  camera is **offline**, it says so, with its battery when it is low (*Offline · 3 days ago · battery 4 %*, in amber), and its
  live view says *Camera offline* right away instead of *Loading…*.
- **Tap a camera** for a full‑screen **live view**. TileHouse tries the camera's own **RTSP** stream first when the integration
  publishes one, then Home Assistant's **HLS** stream if the camera offers one. Hardware decoding is used; 1080p streams are
  recommended on older tablets.
- **PTZ cameras**: **swipe** on the live view to pan or tilt. TileHouse finds the camera's PTZ buttons
  (e.g. `button.<camera>_pan_left`) or uses the **ONVIF** `onvif.ptz` service.
- The live view closes itself after 5 minutes so a stream is never left running.
- **Eufy**: when a camera's `switch.<camera>_rtsp_stream` is off, TileHouse turns it on for the live view, waits for the stream
  address, and turns it off again afterwards.
- **Person alert** (*Alerts & sounds → Camera alerts*): when a room camera detects a person, its live view opens full screen for 20 seconds
  (10–60 s) with a red "Person detected" banner. Detections come from `event.<camera>_detection` entities (`event_type: person`)
  or `binary_sensor` person detectors. Option: *Trigger on person only / any motion*. The countdown starts with the first video
  frame; touching the screen keeps the live view open.
- **Doorbell alert**: when someone rings a doorbell camera (`event.<camera>_doorbell` ring, or `binary_sensor.<camera>_ringing`),
  its live view opens with a "Someone is at the door" banner.

<img src="docs/screenshots/camera-live.png" width="860" alt="Full-screen camera view">

### Notifications

Home Assistant can show messages on the tablet with the **Message** notify entity of the tablet (see
[MQTT](#the-tablet-as-a-home-assistant-device-mqtt)). A message appears in a card in the middle of the screen, wakes a dimmed screen,
and closes after the notification duration or with **OK**.

Example:

```yaml
action: notify.send_message
target:
  entity_id: notify.kitchen_tablet_message
data:
  message: "Dinner is ready! 🍝"
```

For more, send a JSON object as the message (Home Assistant's MQTT notify entity only passes the message text, so the title
goes inside it):

```yaml
action: notify.send_message
target:
  entity_id: notify.kitchen_tablet_message
data:
  message: >-
    {"title": "Laundry done", "message": "The washer finished its cycle.", "icon": "🧺",
     "color": "green", "duration": 45, "image": "camera.front_door", "sound": true}
```

| Key | Meaning |
|---|---|
| `title` | bold title |
| `message` | text |
| `icon` | an emoji, shown in a coloured circle (default 💬) |
| `color` | accent colour: `red`, `orange`, `yellow`, `green`, `blue`, `purple`, `amber` or `#RRGGBB` |
| `duration` | seconds before it closes (default and maximum: the tablet's notification duration, 30 s unless changed) |
| `image` | a camera or image entity whose snapshot is shown in the card |
| `sound` | `true` plays the tablet's notification sound (not during quiet hours, except red alerts) |
| `tag` | replaces an older notification with the same tag; with the message `clear_notification`, removes it |
| `actions` | up to 3 buttons next to **OK**: `[{"title": "Lock", "service": "lock.lock", "entity_id": "lock.front_door"}]` (optional `data`). Tapping one calls the service and marks the notification read. A button that unlocks, opens a garage door or a gate, or disarms an alarm asks for a confirmation first (*Alerts & sounds → Locks and garage doors*) |

<img src="docs/screenshots/notification.png" width="860" alt="A notification card with a camera snapshot">

A message longer than **16,000 characters** is ignored, and so is a command sent with the MQTT *retain* flag: the broker would send it
again at each reconnection.

**Notification center.** A notification stays on screen for at most **30 seconds** (configurable in *Alerts → Notifications* on the tablet,
*Alerts & sounds* on the web page, or with the number entity *Notification duration*; a shorter `duration` from the automation wins). If nobody taps
**OK**, it stays **unread** and a **bell** with a red counter appears next to the time. Tap the bell to see every unread
notification, newest first:

- tap one to open it again (it becomes read and leaves the list);
- **Select** (or long‑press a notification), tick several, then **Mark as read**;
- **Mark all as read**.

**Tags.** Add `"tag": "vacuum_stuck"` to a notification: a new one with the same tag replaces the old one, and sending the message
`clear_notification` with that tag removes it from the tablet, like the companion app does on phones (e.g. when the vacuum is back
on its base). With the helper script below, use its `tag` field.

**Camera alerts** (person detected, doorbell, motion) are kept in the notification center too, like Home Assistant's camera
notifications but without a description: the camera name, the time and a **thumbnail** captured a few seconds after the
detection. Open one to see the capture large. There is at most one entry per camera and type per minute, and the capture is
deleted from the tablet when the alert leaves the history.

Unread notifications are kept across restarts and updates (50 at most). The sensor *Unread notifications* gives their number to
Home Assistant, e.g. to light a lamp while messages are waiting. Emoji newer than the tablet supports are shown as 💬.

**History**: the last 20 notifications you have read are kept too. While there are some, the bell stays in the header (dimmed,
without a counter); the **Read** button of the notification center lists them, and tapping one shows it again. **Clear history**
empties the list, and `clear_notification` with a tag removes that notification from the history as well.


<img src="docs/screenshots/notification-center.png" width="860" alt="Notification center with camera alerts">

**A helper script** keeps automations short. Create it once in Home Assistant (*Settings → Automations & scenes → Scripts*, YAML mode),
replacing the notify entity with yours:

```yaml
alias: Notify the tablet
mode: parallel
fields:
  message: {required: true, selector: {text: {multiline: true}}}
  title: {selector: {text: null}}
  icon: {selector: {text: null}}
  color: {selector: {text: null}}
  duration: {default: 30, selector: {number: {min: 0, max: 3600}}}
  sound: {default: false, selector: {boolean: {}}}
  tag: {selector: {text: null}}
  actions: {selector: {object: {}}}
sequence:
  - action: notify.send_message
    target:
      entity_id: notify.kitchen_tablet_message
    data:
      message: >-
        {{ {'title': title | default(''), 'message': message, 'icon': icon | default('💬', true),
            'color': color | default('amber', true), 'duration': duration | default(30) | int(30),
            'sound': sound | default(false) | bool, 'tag': tag | default(''),
            'actions': actions | default([], true)} | to_json }}
```

Then, in any automation:

```yaml
- action: script.notify_the_tablet
  continue_on_error: true   # never block the automation if the tablet is off
  data:
    title: Laundry done
    message: The washer finished its cycle.
    icon: 🧺
    color: green
```

With a button:

```yaml
- action: script.notify_the_tablet
  continue_on_error: true
  data:
    title: Front door
    message: Could not lock after 5 tries.
    icon: 🔒
    color: red
    actions:
      - title: Lock
        service: lock.lock
        entity_id: lock.front_door
```

### Kitchen timers

<img src="docs/screenshots/timers.png" width="860" alt="Kitchen timers">

- Tap **⏱** next to the time, then a quick duration (1 min to 1 h) or set your own with − / + and **Start**.
- **Favourite timers**: named timers started with one tap ("Pasta · 10 min"), set on the web page (*Tools & media → Favourite
  timers*). The name shows in the list and on the card when it rings.
- In Home Assistant: the sensors *Running timers* and *Next timer ends*, and the event *Timer finished* (with the timer's name),
  e.g. to announce on a speaker elsewhere that the pasta is ready.
- Several timers can run at once; each has **+1 min**, pause / resume and cancel. The next one to end counts down in the header
  (e.g. `4:32 +1`).
- When a timer ends, the screen wakes up, an **alarm** rings (up to 2 minutes, at the tablet's alarm volume) and a large card stays
  until you tap **OK**. Timers ring even when notification sounds are off or during quiet hours: you started them yourself.
- If the settings or a camera's live view are open at that moment, the dashboard comes back to the front with the card, so the
  **OK** button is always there to stop the alarm.
- **Timers survive a restart** of the app or of the tablet: they keep counting. One that ended meanwhile rings when the app is back
  if it was less than ten minutes ago; otherwise a notification says *Timer ended while the tablet was off*.
- The alarm uses Android's **alarm volume** (*Android settings → Sounds → Volume → Alarm*). If it is at 0, timers would be
  silent: the timers window then shows a warning with a **Turn it up** button.
- **Long-press an item of a list** to start a timer with its name (or to remove the item).

### Sleep, screen saver and sounds

Everything here is in the tablet's **Screen** and **Alerts** tabs and on the web page (*Screen & sleep*, *Alerts & sounds*).

**Screen saver:** after the idle delay the screen shows the **time, date and current weather** (moving a little every
minute so nothing burns in, at a brightness you choose, 1–60 %), the **night city**, a **radar**, a **photo frame**, or a **black screen**. A touch wakes it.
The **night city** is a comic-book page: an inked skyline under a dotted night sky, the moon in its real phase, and one lit window
for each light on in the house (the house's own windows first). The time sits in a tilted gold caption, the date in a cream one, and
the same panels as the time-and-weather screen saver (weather with a comic illustration and its sound effect — *BRRR!*, *DRIP DROP!*
—, scores, what is playing) are inked panels; a *Zzz…* floats over the roofs and everything drifts a little every minute.
Under the time and the date, a row of roomy panels shows the weather, the **score** of the teams you follow (the two logos, up to two games) and **what
is playing** (a small image, the title, the player, the app and the channel), and when several players are playing they take turns every ten seconds.
The photo frame shows an **Immich** album or your favourites, changing photo every 30 seconds (10 s to 5 min), with the time and
weather in a corner. TileHouse talks to Immich directly with its own API key: on the web page (*Screen & sleep → Screen saver → Photo
frame*) enter the Immich address (e.g. `http://192.168.1.20:2283`) and an API key (Immich → *Account settings → API keys*; read
access to albums and assets is enough), then pick the album. The key is encrypted on the tablet and never shown again. Only photos
are shown (videos are skipped), in Immich's "preview" size.

The **radar** is a slow sweep on a black screen: each room with something on or open is a dot — amber for lights, red for an open
door or window, or for a lock that is unlocked or does not answer — that brightens as the sweep passes. Beside it: the time, the
weather, the house's status lines (lights on, doors or windows open, locks), the score of the teams you follow and what is
playing. The dots are spread around the circle in room order; it is not a floor plan. The radar counts what the chips count: the
devices you unticked are left out, and so is what you set as *normally on / open*. **It only affirms what it knows**: *Locks
secured* shows when every lock has confirmed it, and a lock that does not answer shows as *Lock not responding* — a lock that has
just been operated gets a minute first, because many go silent for some twenty seconds. *All quiet* needs every sensor to answer,
and without Home Assistant the radar says *Home Assistant is not answering*.

<img src="docs/screenshots/screensaver-radar.png" width="860" alt="Radar screen saver: a sweep with one dot per room, the time, the weather and the house's status lines">

**Notification sounds:** turn it off and no notification makes a sound, at any time. Timers still ring, since you
started them yourself.

**Quiet hours** (default 22:00–07:00): notifications make no sound, except red alerts (leak, lock, window…), and the
screen saver is black whatever style you chose (uncheck *Black screen saver during quiet hours* to keep the clock or the
photos and only mute the sounds). Also available as the switch *Quiet hours* in Home Assistant.

**Smoke and carbon monoxide alarm**: when a smoke, carbon monoxide or gas detector placed in a room turns on, the tablet
wakes up, sounds a siren and shows a red screen with the detector and its room until someone taps *Silence the alarm*.
It ignores quiet hours and the notification sound switch, and raises the tablet's alarm volume if it is below half.
*Test the alarm* (tablet and web page) shows the same screen with the same siren.

<img src="docs/screenshots/screensaver.png" width="860" alt="Screen saver with the time, the date, the weather and what is playing">

**Wake on motion** (only on tablets with a front camera, off by default): the front camera watches the room at very low
resolution (about 2 frames per second) and treats someone passing in front of the tablet like a touch, so the screen doesn't dim,
or wakes up if it already has. Frames are compared in memory and thrown away; nothing is saved or sent. Android asks for the camera
permission when you turn it on.

### Header sensors

Sensors don't take tile space: temperature, humidity, motion, presence, doors, windows, water leaks, smoke, carbon monoxide and gas detectors and locks are summarised as
**chips under the room name**. Chips turn orange when something needs attention (door open, motion, leak, unlocked, or a lock
that no longer answers: *Lock not responding*; just after an operation it reads *Checking the lock…* for up to a minute). The
chips for lights, doors and windows only appear when something is on or open, and the smoke chip only when a detector is in alarm or
no longer answers (*Detector not responding*) (the Cockpit skin keeps a lamp for each of them on the classic home screen). **Garage doors and gates** that Home Assistant can
operate (`cover` of class `garage`, `gate` or `door`) count as doors, with those that only have a sensor. Tap any chip to see the
individual devices; the line of an open garage door has a *Close* button, never one to open it.

A device whose state Home Assistant does not know reads **Unknown state** on its tile (*Not responding* for a lock), greyed out —
never *Closed*, *Dry* or *OK*. Tapping a blind in that case opens its window instead of moving it.

<img src="docs/screenshots/chip-detail.png" width="860" alt="Chip details">

### Themes and wallpapers

The background is **a theme or a wallpaper, one or the other**: choosing one turns the other off, and the settings show a single
*Background* choice (Theme / Wallpaper) with the matching list underneath.

- A **wallpaper** is one of 5 gradients (Night, Dawn, Ocean, Forest, Graphite) or **your own photo**. Send the photo from the web
  page (*Appearance → Background → Choose a photo*, JPEG, PNG or WebP up to 25 MB) or pick a file on the tablet itself
  (*Appearance → Background → My photo*). It is reduced to the screen size, kept only on the tablet, and covered with a veil that
  depends on the skin so the text stays readable (dark for most skins, light paper for Paper). Pastel and Neon take their
  colour from the photo. A photo taken sideways by a phone is straightened. Demo mode never shows your photo.
- A **theme** is one of 18 that add a gradient, a few discreet decorations and a matching greeting. A holiday's wish
  (*Merry Christmas*) shows on the day itself; the days before, the greeting counts down (*19 days until Christmas*, in French
  *J-19 avant Noël*), and after the day it goes back to the usual greeting. Coming back from a wallpaper
  to *Theme* brings back the last theme used, or the season's.

- **Automatic theme**: pick *Automatic (season and holidays)* and the theme follows the date by itself — a holiday when its day
  comes (Christmas from December 1 to 26, Halloween from October 25 to 31, Easter from Good Friday to Easter Monday, Thanksgiving
  weekend…), otherwise the season. Tick the holidays you follow on the web page; the default list depends on the tablet's country.
  Lunar New Year and Hanukkah move every year and are picked by hand. If a Home Assistant automation also sets the theme, it will
  replace *Automatic*: use one or the other.
- **Immich photo of the day** as the wallpaper: a new photo from the album of the photo frame every day (*Another photo* on the
  web page for a different one right away). Needs Immich and an album chosen in the screen saver settings.
- **Veil on the photo**: lighter to let the photo stand out, stronger for more readable text (tablet, web page, Home Assistant).

Themes can also be switched by hand (from the tablet, the web page, or a Home Assistant automation):

- **Seasons**: Spring, Summer, Autumn, Winter
- **Holidays**: New Year, Lunar New Year, Valentine's Day, St. Patrick's Day, Easter, Mother's Day, Father's Day,
  Quebec's Fête nationale, Canada Day, Independence Day (US), Thanksgiving, Halloween, Hanukkah, Christmas

| Halloween | Christmas |
|---|---|
| <img src="docs/screenshots/theme-halloween.png" alt="Halloween theme"> | <img src="docs/screenshots/theme-christmas.png" alt="Christmas theme"> |

Nothing is animated, so themes cost nothing in battery or CPU.

### Home screen by priority

On the web page, *Home → Home screen layout* chooses how the home screen is organised. **Classic** shows every chip, then the
cards, always in the same order. **By priority** sorts things by what they ask of you:

- **Needs attention**: at most three cards for what needs an action or a check — an open door or window, a lock that is unlocked
  or no longer answers, smoke, low batteries, an electricity peak, and your custom chips coloured orange or red. The most
  serious comes first. Each card says what and where — and since when, for doors, windows and locks — and a tap opens the same
  list as the chip did. **Two cards act on the spot**: an unlocked lock has a *Lock* button, and lights (when you raise them to
  a card) have *Turn off* or *Turn all off* — never a button to unlock, and none when lights are *normally on*. With
  nothing to report, a green line says *All is well*, followed by what was checked: *Locks secured · Doors and windows closed ·
  Lights off* — only what is true, and only for what the house has. As long as a lock has not confirmed, an alerting door or
  window is open, or Home Assistant does not answer, the line stays grey and says less. A lock that does not answer has its card,
  with its last known state, and no *Lock* button.
- **Quiet chips** for everything else: one quiet chip per subject (lights on, blinds open, power, collections…), each
  with its icon in a coloured dot — yellow for lights, blue for blinds, green for electricity — and its own tap: *9 on* opens
  the list of lights with *Turn all off*. They fit on two rows; a *+N* chip opens the rest. *No smoke* is never shown:
  smoke only matters when detected, and it is then a red card.
- **Cards that follow the day**: one list of cards per time of day — morning, day and evening to start with, and as many
  others as you add.

With *By priority* on, a group **Home by priority** appears right below, with three cards (also in the *Home* sub-menu).

**1. Needs attention.** One row per kind of chip, with two choices:

| Choice | Values |
|---|---|
| Where it shows | *Red alert*, *Needs attention (amber)*, *Quiet chip* or *Hidden* |
| After how long | right away, or after 2, 5, 10, 15, 30 or 60 minutes |

The kinds are smoke and carbon monoxide, unlocked lock, doors, windows, lights, blinds and curtains, low batteries, offline
devices, vacuum maintenance, electricity peak, weather alert, waste collection and electricity. To start with nothing changes:
doors and windows become a card after 5 minutes, lights and blinds stay quiet chips, smoke is red. A lock that is
jammed or a peak in progress stay red even when set to *amber*. Smoke, waste collection and electricity have no delay: the first
must never wait, the other two are always there. A delay on batteries, offline devices or weather starts again
when the app restarts, because those have no known start time.

<img src="docs/screenshots/web-card-attention.png" width="640" alt="Web page — Needs attention: one row per kind of chip, with where it shows and after how long; below, the folded list of doors and windows that alert">

**2. Doors and windows that alert.** Each door and window of your rooms has an *alert* switch. To start with, windows and the
doors that lead outside alert (a room or a name that says entrance, hall, garage, patio, garden, front, back…), as well as garage
doors and gates; an inside door, a fridge, a washer or a cupboard does not, and stays a quiet chip when open. The list is folded;
its summary says how many alert.

**3. Times of day and cards.** Pick a time of day, then, for each card: switch it on or off, drag ⠿ or tap ▲▼ to reorder (the arrows work
on a phone, where dragging does not), choose its **size** and press **Adjust** to choose when it shows and what it shows.

**Times of day are yours.** You start with morning (5 a.m.), day (10 a.m.) and evening (7 p.m.). *＋ Add* creates another one —
*Back from school*, *Weekend morning* — up to twelve. Each has a **name**, a **start time to the minute** and its **days**: every
day, weekdays or the weekend. Outside its days a time of day is ignored and the previous one goes on, so *Back from school* at
3:30 p.m. on weekdays does not exist on Saturday. A new one starts from the cards of the one you are looking at; *Remove this
time of day* deletes it with its list of cards. Before the first one of the day, the last one of the day before goes on.

**Cards on condition.** In *Adjust*, the first line, *Show*, is *Always* or one condition; the choice shows as a small label
next to the card's name.

| Card | Conditions |
|---|---|
| Cameras, an added camera | on motion; when someone rings — and for five minutes after |
| Calendar | if an event is left today |
| For the night | if something is left to turn off or lock |
| Electricity | during a peak; above the red-zone threshold (*Home → Electricity*, 5 kW by default) |
| Weather | when there is a weather alert |
| A room | when a light is on there; when someone is there (and for five minutes after) |

*On motion* looks at the motion and presence sensors of the rooms the cameras are in, not at the image: a camera whose room
has no such sensor never shows with that condition. A condition your house cannot meet is greyed out, with what is missing (*no
power sensor*, *no doorbell*…), and a card that has nothing to show says why. A hidden card gives its place to its neighbours; a
card that has to appear or disappear waits until the screen has not been touched for three seconds. Weather and Calendar only pair
up side by side when neither has a condition.

| Card | What *Adjust* offers |
|---|---|
| Birthday of the day, Family messages, Shortcuts, Tool previews | — |
| Weather | forecast: none, 3 or 5 days |
| Calendar | today, today and tomorrow, the next 7 days or everything; number of events (3 to 10) |
| For the night | the bedtime-scene button, the *Turn all off* button, a reminder of unlocked locks |
| Favourites, Cameras | which devices or cameras (the same choice as their own card under *Home → Cards*); like *Tool previews*, they need the rooms on the left of the screen |
| Electricity | current power, meter consumption; a tap opens the electricity window |
| Now playing | only when something is playing; a tap shows the posters |
| News | number of headlines (2, 4, 6 or 8) and which feeds |
| A room (added) | which groups of devices: lights, plugs and switches, climate, blinds, locks, others |
| A device (added) | — |
| A camera (added) | when it shows |

- **Weather and Calendar are two cards.** Next to each other in the list and both full width, they sit side by side as before;
  apart, each takes the full width. A plan saved by an earlier version keeps the calendar right after the weather.
- **Add a room, a device or a camera** with the three *＋ Add* menus, as many as you like. A room card shows the room's name
  (a tap opens the room) and its devices as tiles. Devices added one after the other share one row of tiles; cameras, one row
  of thumbnails. The same device can be on several cards: each one follows its state. When a room or a device is deleted, its card
  leaves the list.
- **Size**: *Full width*, *Half width* or *One third*. Smaller cards that follow each other share a row — two halves, three
  thirds — with the same height and the same top line. The last card of a row that is not full stretches to fill it, and a
  card that hides itself (no birthday, *Now playing* when nothing plays) leaves its place to its neighbours.
- **News** shows the latest headlines of the *This morning* feeds, all feeds together, in two columns — one when the card is
  narrower, with a smaller image: the image, the feed's name, the title and its age. A story repeated by two feeds shows once; one without an image gets a tile with the feed's
  initial. Tap a story to read its summary; **More news** opens a *News* window with all the stories of your feeds, without
  the morning texts. The feeds themselves are still set under *Tools & media → This morning*.
- **▶ Preview on the tablet** shows the selected time of day for two minutes, whatever the hour, with a small *Preview* label;
  changing a setting meanwhile redraws it, and the screen does not go to sleep. The tablet then returns to the real time of day.
- *Always keep the same order of cards* keeps the cards of *Day* from morning to night (or of the first time of day, if you
  removed *Day*). *Back to the original settings* asks for a confirmation, then forgets everything in these three cards.

What *Adjust* and *Size* set — condition included — applies all day; only the order and the presence of the cards change with the time of day. It
combines with either way of navigating and any skin. The classic home screen stays the default.

| By priority, in the evening | By priority, fixed order |
|---|---|
| <img src="docs/screenshots/home-priority.png" alt="Home screen by priority in the evening: three attention cards, the quiet chips and the For the night card"> | <img src="docs/screenshots/home-priority-day.png" alt="Home screen by priority with the fixed order: attention cards, quiet chips, family messages, weather and calendar"> |

| Cards of different sizes | The settings |
|---|---|
| <img src="docs/screenshots/home-priority-cards.png" alt="Home screen by priority: electricity and now playing side by side, weather, calendar and For the night in thirds, then the news in two columns"> | <img src="docs/screenshots/web-card-priority.png" alt="Web page — Times of day and cards: time of day, preview button, and the cards with their arrows, size, Adjust button and switch"> |

### Skins

A skin changes **how everything is drawn**: tiles, chips, cards, control windows, notifications, timers and *This morning*.
The structure stays the same (only Cockpit and Comic book move the chips under the header, and Cockpit redraws the weather card), and so do the theme and wallpaper you chose. The tablet's settings screens are not affected.

- **HomeKit** (default): glass tiles; a device that is on turns its tile white.
- **Minimal**: no filled tiles, thin lines under each device, light typography; a device that is on gets a coloured icon and
  a dot. Chips are outlined.
- **Paper**: warm, light paper tinted by the theme or wallpaper, bordered white cards, serif titles and clock; a device that is
  on turns butter yellow. Control windows sit on a sheet of paper.
- **Pastel**: large, very rounded cards in soft tones taken from the theme's colour; a device that is on turns pastel with dark
  text. Warning chips use soft orange and red.
- **Neon**: a very dark background, outlined tiles and cards; a device that is on glows in the theme's colour (e.g. orange for
  Halloween or Autumn). Monospaced clock and temperatures, easy to read in the evening.
- **Cockpit**: an instrument panel. The chips become a panel of **warning lamps** in identical cells across the full width:
  *Lights*, *Locks*, *Doors*, *Windows* and *Smoke* keep their place on the classic home screen, unlit when all is well, amber or
  red otherwise (on the home screen by priority, only what there is to see shows). The weather card shows three **needle dials**: outside temperature, the home's power in kW (the wind when no power sensor is chosen)
  and humidity. Lights, plugs and fans are **toggle switches** with an indicator lamp; the clock uses **seven-segment digits**;
  scenes and scripts are large square buttons; cards and tiles have cut corners, amber for what is on and cyan for the rest. In
  control windows, a light, a blind or the volume is set with a **lever** in a graduated slot, and a thermostat with a graduated
  scale and a pointer. Two extras belong to this skin: a red **Alert** lamp blinks in the header as soon as a red warning appears
  (tap it to acknowledge; a new one lights it again), and during an electricity peak the power dial has a **red zone** above a
  threshold you choose (*Home → Electricity*, 5 kW by default).
- **Compact**: the HomeKit look, smaller, with more devices per row (7 instead of 5 on a 10" tablet), for rooms with many devices.
  Long statuses are shortened (a thermostat shows `20.5° → 21°`).
- **Large print**: the HomeKit look with very large, high-contrast text and 3 tiles per row, readable from across the room.
  The header keeps its chips on one row, alerts first; a **+N** chip opens the full list.
- **Comic book**: a comic-book page at night, in the style of the *Comic Book* dashboards made for Home Assistant. The page is
  night blue with a **dot screen**, whatever the theme; cards, chips and control windows are night-blue panels **outlined in ink
  with a hard shadow**, each one slightly **tilted**, as if drawn by hand. The screen's title sits in a tilted **gold caption**;
  the rooms on the left are tabs, the one shown in gold. Titles use comic lettering (Bangers) in capitals, section and card
  titles sit in **cream captions** (*LIGHTS*, *WEATHER*, *MESSAGE*), the author of a family message is a gold tag, a message less
  than three hours old wears a **NEW!** star and you write one with the **WRITE!** star. Devices are **rows**, two per line: a
  round icon, which moves into a **gold star** when the device is on, and for a dimmable light a **hatched slider** filled in gold
  up to its brightness. Stickers tell what is going on: an open door, window or unlocked lock gets a red **OPEN!** stamp, the
  robot vacuum talks (*Zzz…* on its base, *Cleaning!*, *Heading home!*, *Help!* in red when stuck), the card of what is playing
  wears an **ON AIR!** star, cameras are **framed panels** (the picture outlined in ink in a cream margin, with a hard shadow, a
  *MEANWHILE… GARAGE* caption and a white *CAMERA · 3 MIN AGO* tag) and the live view has a **LIVE!** caption, and the low
  batteries window a **FLAT!** star. A room shows its page number under its name (*– 1 –*) and opens with a cream caption
  (*MEANWHILE… SOMEONE'S HERE · 2 LIGHTS ON*). Chips are cream captions in comic lettering (gold when something is on, red for an
  alert), icons are outlined in ink, the rooms in the side bar have **colour illustrations** (sofa, bed, bath, pot, desk, stairs,
  tree…, chosen from the room's name; a room named after someone in the house is a kid's bedroom), the top buttons are cream
  circles whose icon has the **colour of its object** (gold bell, black note, yellow sun, silver stopwatch, green ticks), with the
  count in a small badge on the corner, the weather card has **comic illustrations** that move for a few seconds when the page appears (the sun turns, clouds drift) with its sound
  effect, the agenda is a column of dates with each event on a tilted **cream slip**, a game shows its score in big inked figures
  with a *GAME ON!* sticker, round buttons are inked circles, the sliders of the control windows are hatched, and the
  timers, lists, notifications and music panels use inked boxes. Text uses Comic Neue.
  The home screen is a **magazine cover**: the name of the house (the one set in Home Assistant, under *Settings → System →
  General*) in the gold caption, with snow and a Santa hat at Christmas; touch it for a *KAPOW!*. Next to it, a ribbon names the
  edition of the moment (*CHRISTMAS EDITION*, *HALLOWEEN EDITION*, *AUTUMN EDITION*…, in the colour of the holiday). Under it,
  between two rules, the issue line *NO. 340 · SUNDAY, DECEMBER 6, 2026* (the issue number is the day of the year) and the cover
  price: *$0.00*, or a cost of the house that you choose in *Appearance → Cover price* (for example the average electricity bill
  per day). Then the greeting in a tilted yellow narrative caption and the family's avatars: their **profile photo** from Home Assistant, in
  colour with a star when at home, greyed out with an *OUT!* bubble when away; touch one to read *Sam is here! (office)*. A
  red *My battery! 12 %* bubble appears when a person's phone is almost flat. A presence sensor takes the photo of the person
  with the same first name; in the web page, under *Who is home*, you can pick another person's photo or upload an image for
  each one (it stays on the tablet). The house's red alerts (smoke, water…) appear in a **BREAKING NEWS!** star, with a parcel
  announced by a notification and an outside door or a fridge left open for ten minutes or more, and the bottom
  of the page ends with *To be continued… · Story: Home Assistant*. A giant sound effect bursts on screen for a few seconds
  when something happens: **DING DONG!** at the doorbell, **DRIP DROP!** for a water leak, **VROOM!** when the vacuum starts,
  **SLAM!** when a door opens, **VROOM! Léa is home!** when someone comes back after at least five minutes away, **GOAL!** and
  **VICTORY!** for the team you follow. If the screen is asleep, arrivals and goals wait for it to wake up, five minutes at most.
  Next to the greeting, an **episode title** follows the house: the game being played, the weather, or the time of day (*Les
  Érables in the snow!*). When everybody is out, the house *holds the fort* and the episode goes on *without its heroes*; a red
  **SECURITY ARMED** stamp appears only if an alarm is armed. At the bottom, *In the next episode: …* names what comes first in
  the next seven days: an event, a collection, a game or an electricity peak.
  Tiles answer too: touched, a tile sinks into its shadow with a small sound effect (*TA-DA!*, *CLICK!*, *WHIRR!*, *GO!*…); a lock,
  a blind, a window or a door that moves makes its own (*CLICK-CLACK!*, *FLOOP!*, *BLAM!*), and a device that changed without
  you touching its tile wears a **NEW!** star for five minutes.

Pastel and Neon follow the active theme (or wallpaper): changing it changes their colour.

| Minimal | Paper |
|---|---|
| <img src="docs/screenshots/skin-epure.png" alt="Minimal skin"> | <img src="docs/screenshots/skin-papier.png" alt="Paper skin"> |

| Pastel | Neon |
|---|---|
| <img src="docs/screenshots/skin-pastel.png" alt="Pastel skin"> | <img src="docs/screenshots/skin-neon.png" alt="Neon skin"> |

| Compact | Large print |
|---|---|
| <img src="docs/screenshots/skin-compact.png" alt="Compact skin"> | <img src="docs/screenshots/skin-confort.png" alt="Large print skin"> |

| Comic book: home screen | Comic book: a room |
|---|---|
| <img src="docs/screenshots/skin-bd.png" alt="Comic book skin: the home screen as a magazine cover, with the house name in a gold caption with a Santa hat, a Christmas edition ribbon, the issue line with its price, the greeting caption and the family avatars"> | <img src="docs/screenshots/skin-bd-room.png" alt="Comic book skin in a room: device rows with a gold star for what is on and hatched brightness sliders"> |

| Cockpit: home screen | Cockpit: a room |
|---|---|
| <img src="docs/screenshots/skin-cockpit.png" alt="Cockpit skin: warning lamps, three needle dials and a seven-segment clock"> | <img src="docs/screenshots/cockpit-room.png" alt="Cockpit skin in a room: toggle switches with indicator lamps"> |

| Cockpit: a light | Cockpit: a thermostat |
|---|---|
| <img src="docs/screenshots/cockpit-light.png" alt="Cockpit skin: a light set with a lever in a graduated slot"> | <img src="docs/screenshots/cockpit-thermostat.png" alt="Cockpit skin: a thermostat with a graduated scale and a pointer"> |

Choose it in the tablet's settings (*Appearance*), on the web page (*Appearance*), or with the **Skin** select in
Home Assistant.

**Night skin**: optionally pick a second skin and a time range (default 19:00–07:00), for example Paper by day and Neon in the
evening. The tablet switches by itself at the set times, never while you are touching it or while a window is open. Set it in
the same three places (**Night skin** select in Home Assistant).

### Web configuration page

The tablet runs a small web server (port **8080**). Open the address shown in the settings from any browser on the same network.

<img src="docs/screenshots/web-home.png" width="860" alt="Web page — the Home section">

A **menu on the left** lists nine sections in three groups; on a phone it becomes a drop-down list. Each section is a single
column of settings: the name on the left, the value on the right (below it on a phone). Choosing several things never uses plain checkboxes:
- **toggle chips** for short lists (calendars, shopping lists, holidays of the automatic theme, *Now playing* players): tap a
  chip to turn it on or off;
- **tokens with a search field** for long lists (people and presence sensors, electricity sensors, weather-alert sensors,
  shortcuts): what you chose is on top, each with a ✕ to remove it, and the field below suggests what you can add. Drag a token
  to change the order — the first electricity sensor makes the home-screen chip, and shortcuts show in that order;
- **switches by room** for the whole-house overview: a filter per kind (lights, locks, doors, windows, blinds, smoke detectors) with its count, then the
  devices room by room, with *Turn all on / off* per room.

Long explanations sit behind *Learn more*.

| Toggle chips and tokens | Switches by room |
|---|---|
| <img src="docs/screenshots/web-home.png" alt="Web page — who's home as tokens, calendars as toggle chips"> | <img src="docs/screenshots/web-card-overview.png" alt="Web page — whole-house overview: a filter per kind, the devices room by room, and the normal state of the chips"> |

| Custom chip: states, icon and colour | This morning: sources and suggestions |
|---|---|
| <img src="docs/screenshots/web-card-chips.png" alt="Web page — editing a custom chip"> | <img src="docs/screenshots/web-card-morning.png" alt="Web page — This morning sources"> |

| Electricity sensors | The shortcuts table |
|---|---|
| <img src="docs/screenshots/web-card-electricity.png" alt="Web page — electricity sensors as tokens"> | <img src="docs/screenshots/web-card-shortcuts.png" alt="Web page — the shortcuts table: placement, launch sequence switch with its preview button, and check afterwards switch"> | The **search field** above the menu finds a setting by its name and takes you to it.

In the side menu, the open section unfolds one link per card (for example *Alerts & sounds* → *Safety alarms*, *Locks*, *Camera
alerts*…); opening another section folds the previous one. A link scrolls to its card. When a section has groups, their names
(*Layout*, *Cards*, *Chips*…) stand above their links, as on the page. Card titles are plain text, without emoji.

A page opened while the tablet was restarting used to list only part of the devices (lights, locks and blinds, but no doors,
windows or smoke detectors, which are recognised by their state). It now completes those lists by itself as soon as the tablet
has the states — never while you are typing.

**Content**
- **Rooms**: add, rename, delete and reorder rooms (drag ⠿ or ▲▼). For the selected room, search all your Home Assistant devices
  by name, area or type, add them with one click, reorder them, rename them for the tablet, and show hidden/diagnostic entities if needed.
  **Import HA areas** creates rooms from your areas automatically. **Floors** sets the order of the floors the home screen
  groups the rooms by.
- **Home**: everything about the main page, in groups. **Layout** — the home screen layout (classic or by priority) and,
  with *By priority*, the group **Home by priority** — needs attention, doors and windows that alert, times of day and cards.
  **Cards** — weather, calendar (and the birthday calendar), favourites,
  cameras, tool previews and shortcuts (one table: placement, launch sequence and check afterwards). **Chips** — the
  whole-house overview (which devices count, and the normal state), home health (the low-battery, offline and
  vacuum-maintenance chips), collections, electricity (with the Cockpit dial's red zone), weather alerts and radar, and custom
  chips. **Header** — who's home. **Messages** — family messages.
- **Tools & media**: **Tools** — shopping and to-do lists, favourite timers, This morning, sports and **tracked appliances**
  (3D printer, washer, oven…) — and **Media** — music (the Music Assistant speakers offered, and the server token for the
  queue) and Now playing (posters and their optional keys, TV channels, log, which players have a card and count).

**Tablet**
- **Appearance**: language, navigation, skin and night skin, the sections shown, *Rooms and clock* (group devices by category, show the time and the battery) and the background (theme or wallpaper, your photo).
- **Screen & sleep**: brightness, sleep delay, wake on motion (front camera, or Home Assistant presence sensors), brightness by room
  (the screen dims when the lights of its room are all off), and the screen saver (including the Immich photo frame).
- **Alerts & sounds**: safety first — **Safety alarms** (smoke, carbon monoxide, water leak, and the test), **Locks and garage doors** (confirm before
  unlocking or opening) and **Camera alerts** — then **Notifications** and **Sounds and quiet hours**.

The room editor shows one clean row per device: drag ⠿ to reorder, and ✎ (rename for the tablet only) and ✕ (remove) appear
when you point at a row — they are always visible on a touch screen. Device types are filter chips, and a device that is
already in another room says so. In *This morning*, each source is a compact row (title, site, number of stories, and whether
the feed answered) that you drag to reorder and open to edit; suggestions are grouped into news feeds and Home Assistant texts.

**System**
- **Connection**: Home Assistant address and token, demo mode, and MQTT.
- **Access & backups**: PIN (the first one is chosen on the tablet), export and restore. The tablet also keeps an **automatic copy
  of the configuration every week** (the last six, without the token, the passwords or the PIN); download or restore one, or make
  one right away.
- **About**: version, GitHub links, tablet and Home Assistant information, and **updates** (check, install, upload an APK).

| Rooms | Tools & media |
|---|---|
| <img src="docs/screenshots/web-rooms.png" alt="Web page — rooms"> | <img src="docs/screenshots/web-tools.png" alt="Web page — tools and media"> |

<img src="docs/screenshots/web-sound.png" width="640" alt="Web page — safety alarms, locks and camera alerts">

| Appearance | Screen & sleep |
|---|---|
| <img src="docs/screenshots/web-display.png" alt="Web page — appearance"> | <img src="docs/screenshots/web-screen.png" alt="Web page — screen and sleep"> |

| Connection | Access & backups |
|---|---|
| <img src="docs/screenshots/web-connection.png" alt="Web page — connection"> | <img src="docs/screenshots/web-security.png" alt="Web page — access and backups"> |

<img src="docs/screenshots/web-about.png" width="640" alt="Web page — about">

Changes are applied to the tablet instantly. If the configuration was changed elsewhere in the meantime (on the tablet or in another
browser), the page reloads it instead of overwriting it. Deep links work too: `http://<tablet>:8080/#rooms`, `#home`, `#tools`, `#display`, `#screen`, `#sound`, `#conn`, `#security`, `#about`.

### Tablet settings

The same options are available on the tablet itself (⋮ menu → settings), protected by the PIN if you set one.

The **About** tab shows the version, GitHub links (repository, release notes, issues), the tablet and Android version, the
Home Assistant version and connection, memory use, and the **last crash** if there was one (date, version and error; the web
page shows the full trace and can clear it). After a fatal error the app **reopens by itself** two seconds later, instead
of staying frozen behind Android's "TileHouse has stopped" window (if it crashes again within two minutes, Android's window is
left in place so it doesn't restart in a loop). **Test the crash journal** (web page) causes a real crash on purpose, to check
that it is recorded, that the app comes back and that Home Assistant is told.

**↻ Refresh entities**, at the top of the web page, reads the list of devices, calendars, lists and sensors again from Home
Assistant, for instance right after creating a to-do list. The list is also read again by itself after every reconnection.

Eight tabs, named and grouped like the web page: **Rooms**, **Appearance**, **Home** (sections shown, tool previews), **Screen**
(brightness, sleep, screen saver), **Alerts** (safety alarms and their test, locks, camera alerts, home health, notifications,
sounds and quiet hours), **Connection**, **Access** (web page, PIN, kiosk mode) and **About**. What needs a list of entities
(tracked appliances, wake sensors, the lights of the room, calendars) is set on the web page. A setting that depends on a switch (quiet-hours times, alert trigger and duration)
only shows when that switch is on; on the web page it is greyed out.

| Rooms | Appearance |
|---|---|
| <img src="docs/screenshots/settings-rooms.png" alt="Settings — rooms"> | <img src="docs/screenshots/settings-display.png" alt="Settings — appearance: language, skin, navigation, home and night skin"> |

| Alerts | Connection |
|---|---|
| <img src="docs/screenshots/settings-sleep.png" alt="Settings — safety alarms, locks and camera alerts"> | <img src="docs/screenshots/settings-connection.png" alt="Settings — connection"> |

| Access | About |
|---|---|
| <img src="docs/screenshots/settings-kiosk.png" alt="Settings — access"> | <img src="docs/screenshots/settings-about.png" alt="Settings — about"> |

### The tablet as a Home Assistant device (MQTT)

If you use MQTT (for example the **Mosquitto broker** add‑on), TileHouse registers the tablet through **MQTT discovery**. No custom
integration or YAML needed: enter the broker address, user and password in the web page (*Connection → Tablet in Home
Assistant*), and the device appears under *Settings → Devices & services → MQTT*. Its **Visit** link opens the web configuration page.

The entities follow Home Assistant's conventions: what you use every day is shown first, the tablet's settings are under
**Configuration** and technical information under **Diagnostic** on the device page.

| Entity | Type | Use |
|---|---|---|
| **Controls and sensors** | | |
| Screen brightness | number (5–100 %) | |
| Screen asleep | switch | turn the screen off/on (e.g. at night or when nobody is home) |
| Back to home | button | |
| Message | notify | show a notification card in the middle of the screen (`notify.send_message`, see [Notifications](#notifications)) |
| Screen shown | sensor | which screen/room is displayed |
| Unread notifications | sensor | number of unread notifications |
| Theme shown | sensor | the theme on screen (useful with the automatic theme) |
| Running timers, Next timer ends | sensors | how many kitchen timers run, and when the next one ends |
| Timer finished | event | fires when a kitchen timer ends, with its name and duration |
| **Configuration** | | |
| Skin / Night skin | selects | |
| Background / Theme / Wallpaper | selects | Background is *Theme* or *Wallpaper*; picking a theme or a wallpaper switches it. E.g. the Christmas theme on December 1st. An automation that sets the theme can first check that Background is *Theme*, so it does not replace a wallpaper you chose |
| Veil on the wallpaper photo | number (0–100 %) | |
| Group by category, Show clock, Show battery | switches | |
| Dim after | number (min) | |
| Screen saver, Screen saver brightness | select, number | time and weather, radar, photo frame or black screen; its brightness |
| Notification sounds, Quiet hours | switches | all notification sounds on or off; quiet hours on or off (e.g. on holidays) |
| Notification duration | number (s) | how long a notification stays on screen |
| TileHouse | update | installed / latest version, **Install** button |
| **Diagnostic** | | |
| Battery | sensor (%) | e.g. smart charging: turn a smart plug on below 30 %, off above 80 % |
| Charging | binary sensor | |
| Power source | sensor (AC / USB / wireless / unplugged) | |
| Battery temperature, Wi‑Fi signal, IP address, Memory used (MB) | sensors | |
| Last start, Last crash | sensors (date and time) | when the app last started; when it last closed on an error (with a short summary), to notice a problem on a tablet nobody watches |

The device stays the same even if you reinstall the app or move your configuration to another tablet (its ID is kept in backups).

### Demo mode

Turn on **Demo mode** (tablet: *Settings → Connection*; web page: *Connection*), or tap **Try the demo** on the welcome
screen. TileHouse then shows a fictional house with 10 rooms, about 70 devices, cameras, weather, calendars and people. Everything
reacts to touch, but nothing leaves the tablet. Your own configuration and notifications are kept aside and come back as soon as
you leave the demo (or save a real Home Assistant connection).

### Backup and restore

In the web page (*Access & backups*), **Export configuration** downloads a JSON file with your rooms, devices, custom names,
order, home screen and display settings. Secrets are excluded unless you tick the box, which takes a PIN on the tablet. **Restore a
backup…** applies such a file: handy after a reinstall or to set up a second tablet. Without a PIN, a backup that sends a saved token
or password to another machine makes the tablet forget it, and the backup's own PIN only applies to a tablet that is still empty.

### Languages

The interface, the web page and the MQTT entity names are available in **English** and **French**. By default TileHouse follows the
tablet's language; you can force one in *Appearance → Language*.

---

## Updating over Wi‑Fi

TileHouse checks GitHub for a new release **every 6 hours**. There are three ways to install it:

1. **From Home Assistant**: the **TileHouse** update entity shows the new version. Click **Install**.
2. **From the tablet**: *Settings → About → Updates → Install*.
3. **From the web page**: *About → Update*. Use **Check for updates** / **Install**, or **Upload an APK…** to send an
   APK file directly from your computer (useful for test builds or without internet access).

Android always asks for a **confirmation on the tablet** (one tap on *Install*). The very first time, Android also asks you to allow
TileHouse to install apps: turn on **Allow from this source**, go back, and start the update again.

**Google Play Protect** may also step in, because TileHouse is not distributed through the Play Store. Choose **Scan app**: the APK is
checked by Google and the installation continues. Depending on the Play Protect version, *More details → Install anyway* may also be offered.
TileHouse reopens by itself once the update is installed.

> **"Harmful app blocked"?** Play Protect is wary of new apps that are not on the Play Store and that can install updates
> themselves, so it may block over‑the‑air updates even when installing the same APK by hand works. Two fixes:
> - install the new APK by hand once (download it from the releases page in the tablet's browser and open it), or
> - on a dedicated wall tablet, turn off scanning: *Play Store → profile picture → Play Protect → ⚙️ → Scan apps with Play Protect*.
>   Wi‑Fi updates then install normally. You can turn it back on at any time.

> Updates must be signed with the same key as the installed app. Official releases are all signed with the same release key, so
> they always install over each other. If you build the app yourself with a different key, uninstall the official app first
> (export your configuration before).

---

## When Home Assistant is unreachable

- A red **"Offline · retrying…"** banner appears and the tiles are greyed out: they show the last known state, which may be out of date.
- Tapping a device shows "Home Assistant is not responding" instead of silently doing nothing; nothing is queued, so a command
  is never sent late by surprise.
- TileHouse reconnects by itself (after 2 s, then up to every 30 s); a dead connection is detected within about 25 s. Back on
  line, the states are refreshed and the MQTT device comes back a few seconds later.
- Timers, the clock, the screen saver (except weather) and the web page keep working; camera live views, alerts and
  notifications need Home Assistant.

## Security and privacy

- TileHouse talks to your Home Assistant, your MQTT broker and GitHub (to check for updates), plus the services you turn on
  yourself: your Immich server (photo frame), the feeds you add to This morning, and for music your Music Assistant server and
  the servers that host the covers (usually your music service), and for posters and artist photos TVmaze, iTunes, Deezer, YouTube (search page and image server), ESPN (team lists and logos), GitHub (channel logos) and,
  with your keys, TMDB and the YouTube Data API. No analytics, no accounts.
- The Home Assistant token, the MQTT password, the PIN, the Immich key, the Music Assistant token and the TMDB and YouTube keys are **encrypted at rest** with a key kept in the Android Keystore.
  They are never displayed again once saved, and never included in a backup unless you ask for it.
- **Wake on motion** is off by default. When you turn it on, the front camera's frames are compared in memory at very low resolution
  and thrown away: nothing is recorded, saved or sent.
- The web page requires the **PIN** when one is set: 4 digits at least, and 5 wrong attempts from a device make it wait, longer each
  time. The PIN asked on the tablet itself waits the same way. Use a PIN on any shared network.
- The image of a news story is only fetched from the Internet, or from the machine of a feed hosted at home, for its own stories: a
  feed from the Internet cannot make the tablet call your router or another device of your home, not even by redirecting to it.
- **Without a PIN**, anyone on your Wi‑Fi can open the page, but not take your tokens and passwords out of the tablet: they cannot
  be exported; changing the address of Home Assistant, MQTT, Immich or Music Assistant to another machine asks for its token or
  password again, so a saved one is never sent elsewhere; and the first PIN can only be chosen on the tablet (a backup restored on
  a tablet that holds no token or password yet brings its own).
- The web page only accepts JSON requests from itself (basic CSRF protection) and can only be embedded in a frame by Home Assistant.
  Without a PIN, it only answers to the tablet's own address or a local name, so that a website cannot pass itself off as the tablet.
- A notification or a tile cannot unlock a door by accident: with the confirmation on, its button asks first.
- A web page left open follows app updates: it notices the new version and reloads by itself (or offers a *Reload the page* button
  if you are typing), and says so while the tablet restarts. The version stamp it reads is the only thing, with the translations,
  that is served without the PIN.
- Traffic to Home Assistant uses whatever you configure: use `https://` if your instance supports it.

---

## Performance

TileHouse was written for old tablets with little memory:

- Native Android views only (no WebView, no Jetpack Compose, no AppCompat); about **65–75 MB** of RAM in use, screen buffers included.
- Home Assistant's `subscribe_entities` with a filter: the tablet only receives the entities it displays, in compressed form.
- Large responses are parsed in a streaming way and trimmed; the full device list is only loaded while you edit rooms.
- Snapshots are decoded at screen size in RGB_565, and only refreshed while visible.
- The video player is only loaded when you open a live view, and released when you close it.
- While the screen saver is shown, the dashboard underneath is not drawn, and the radar redraws only the sector it sweeps.

---

## Building from source

Requirements: JDK 17 and the Android SDK (platform 36).

```bash
git clone https://github.com/gharl77/TileHouse.git
cd TileHouse
./gradlew assembleRelease          # signed with the debug key
adb install -r app/build/outputs/apk/release/app-release.apk
```

To sign with your own release key, create `keystore.properties` at the project root (it is git‑ignored):

```properties
storeFile=keystore/release.jks
storePassword=…
keyAlias=…
keyPassword=…
```

then build with `./gradlew assembleRelease -Pdistribution`.

The version is set in [`app/build.gradle.kts`](app/build.gradle.kts) (`appVersion`); the version code is derived from it.

**Tests**: `./gradlew testReleaseUnitTest` runs the unit tests on your computer, without a tablet (news-feed parser, notification
parsing, time ranges, devices that do not answer, translations of every text, and a readability check of every skin). GitHub runs them and builds the app on every push
([`.github/workflows/build.yml`](.github/workflows/build.yml)).

**Code layout**: `MainActivity.kt` holds the dashboard's state, life cycle, navigation and sleep; its features live next to it in
`MainHome.kt` (home screen), `MainRoom.kt` (a room), `MainChips.kt` (header chips and their windows) and `MainOverlays.kt`
(timers, notifications).

**Adding a skin**: write one `SkinDef` in [`Skin.kt`](app/src/main/java/com/homepanel/kiosk/Skin.kt) (colours, fonts, sizes,
surfaces and the look of a tile, on or off) and add it to the list. The screens only read the current skin, so nothing else changes.

**Testing on a tablet that is in use**: `tools/tablet-snapshot.sh save http://TABLET:8080 file.json` copies its configuration
(without secrets) before you switch to demo mode, another language or another skin, and `… restore …` puts it back and checks
the result. Take the copy after installing the version you are testing: a setting added by a newer version is not in an older
copy (the script says so). `… diff …` shows what has changed on the tablet since the copy without modifying anything: run it
before `restore`, which would overwrite a setting someone changed in the meantime.

---

## Versioning

TileHouse uses **calendar versioning**: `YEAR.MONTH.N`, where `N` is the release number within that month.
`2026.11.1` is the first release of November 2026. See the [changelog](CHANGELOG.md).

---

## License

[MIT](LICENSE) © 2026 gharl77

The fonts of the Comic book skin, Bangers and Comic Neue, are under the [SIL Open Font License](app/src/main/assets/licences/).

TileHouse is not affiliated with Home Assistant, Nabu Casa or Apple. "Home Assistant" is a trademark of its respective owner.
