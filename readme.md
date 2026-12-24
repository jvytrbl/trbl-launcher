![Orbl, a smoky, liquid-glass Android launcher](assets/readme/banner.png)

# Orbl

**Your home screen, made of smoke and glass.**

Orbl is an Android launcher that keeps things calm. Your apps, widgets and music sit on dark, softly
blurred glass, with one quiet icon style for all of them. It is free, open source, and has no ads, no
tracking and no account.

| Home | Apps | Lyrics |
|---|---|---|
| ![Page 1 with an orbit clock, a music card, a phone status card and the calendar on smoky glass](assets/readme/home.png) | ![An app page with white symbols on dark circles, and the dock](assets/readme/apps.png) | ![Lyrics that light up word by word, with a small player below](assets/readme/lyrics.png) |

<sub>Song, cover and lyrics are examples.</sub>

## Why Orbl

- **One look for everything.** White symbols on dark circles, also for apps that have no such icon.
  Even widgets of other apps can turn to smoke.
- **Glass that is yours.** Pick a wallpaper, then set the smoke, the blur and the colour while you
  watch the glass change.
- **Nothing in the way.** Hold an app and drag it: to another page, into a folder, onto the dock, or
  straight out of the app list.
- **Music at home.** A card, a full-screen player, and lyrics that light up word by word where they
  are available.
- **It adapts.** Slower phones get a lighter glass by themselves.

## What is inside

**Home pages.** A page for the clock and your widgets, as many app pages as you like, folders that
grow out of their icon, and a dock. Widgets can have any size, and apps move aside for them.

**App list.** All your apps from A to Z on one sheet of glass. Slide along the letters to jump, or
type to find an app.

**Music.** Playback controls on the home screen, a player whose colours flow from the cover, and
synced lyrics with their own page. Text size, font, glow and motion are up to you.

**Phone status.** Battery, storage, memory, connection, screen time and data use in one widget. The
larger it is, the more it shows.

![Phone status cards in several sizes](assets/readme/phone-status.png)

**trblwave.** On, off and Normal for the [trblwave](https://github.com/jvytrbl/sound-equalizer)
equalizer, if you use it.

## Privacy

Your home screen sees a lot, so Orbl asks for little.

- No access to files, contacts, calls or your exact location, and no accessibility service.
- Calendar, approximate location, notifications and usage access are optional, and only for the
  features that need them.
- To find lyrics, the title, artist, album and length of the song are sent to LRCLIB and Better
  Lyrics. If you use the weather, the place is sent to the weather service, MET Norway unless you
  choose another one.
- Connections are encrypted.

## Get Orbl

The first public beta is on its way. Until then you can [build it yourself](#building).

Orbl needs **Android 8** or newer. The full glass effect needs **Android 13**; older versions get a
simpler one. Set it as your home app in Android's settings under *Default apps → Home app*, and go
back the same way at any time.

## Building

You need JDK 17 or newer and the Android SDK.

The beta described here is still on the branch `claude/smoother-launcher`, so check that out first:

```
git checkout claude/smoother-launcher
```

Then build it:

```
./gradlew :app:app:assembleDefaultDebug
```

For a release build, use `:app:app:assembleDefaultRelease` with your own signing key. Keys are never
part of this repository.

| Folder | What is in it |
|---|---|
| `app/ui` | Everything you see: home pages, app list, player, widgets, settings |
| `core` | Shared basics: preferences, permissions, strings |
| `data` | Apps, calendar, weather, widgets, notifications |
| `services` | Icons, music and lyrics, badges, search |

If something feels slow, **Settings → Diagnostics** makes a report you can copy: smoothness per
screen, memory, processor time, and how warm the phone is.

## Thanks to

- [Kvaesitso](https://github.com/MM2-0/Kvaesitso) by MM2-0 and its contributors, which Orbl is built
  on. If you like Orbl, consider [sponsoring MM2-0](https://github.com/sponsors/MM2-0).
- [LRCLIB](https://lrclib.net) and [Better Lyrics](https://docs.betterlyrics.org) for synced lyrics.

## License

Free software under the [GNU General Public License 3.0](LICENSE.txt), like Kvaesitso.

```
Copyright (C) 2021–2026 MM2-0 and the Kvaesitso contributors
Modifications copyright (C) 2026 the Orbl contributors

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program.  If not, see <https://www.gnu.org/licenses/>.
```

The plugin SDK modules (`plugins/sdk` and `core/shared`) are licensed under the Apache License 2.0.
