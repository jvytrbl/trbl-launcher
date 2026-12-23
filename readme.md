![Orbl, a smoky, liquid-glass Android launcher](assets/readme/banner.png)

# Orbl

**Orb**it + tr**bl**. A personal Android launcher with home pages, synced lyrics and a calm,
smoky-glass look, built on top of [Kvaesitso](https://github.com/MM2-0/Kvaesitso).

Made and tuned for a Google Pixel 7. Runs on Android 8.0 or higher; the full glass effect needs
Android 13.

| Phone status widget | trblwave widget |
|---|---|
| ![Battery, storage, memory, connection, screen time and data use on glass cards of several sizes](assets/readme/phone-status.png) | ![The current sound with on, off and Normal buttons](assets/readme/trblwave.png) |

<sub>Drawn by the app's own code, with example values.</sub>

## Features

### Home
- **Page 1** for the clock and your widgets, **app pages** with a 4 × 6 grid, and a **dock** for five
  apps.
- **Folders** that grow out of their icon. Drop one app on another to make one, tap the name to
  rename it.
- **Drag and drop** between cells, pages, folders and the dock, or straight from the app list.
- **Widgets of any size** on every page. Apps under them move aside.
- **Smoke mono icons:** white symbols on dark circles, also for apps without a one-colour icon.

### App list
- One sheet of smoky glass, grouped by letter. Slide along the letters on the right to jump.
- Search finds apps, and only apps.

### Music
- A glass music card, a mini bar on the app pages, and a full-screen player with colours that flow
  from the cover.
- **Synced lyrics**, word by word where available, with their own page left of page 1 while music
  plays. Text size, font, glow and motion can be changed.

### Glass
- Cards, dock and app list blur the wallpaper behind them, with a lens effect at the edge.
- Sliders for **smoke, blur and colour tint**, with a live preview.
- Other apps' widgets can become smoke glass too. Their pictures keep their colours.

### Widgets of its own
- **Phone status:** battery, storage, memory, connection, screen time and data use. The larger it
  is, the more it shows.
- **trblwave:** on, off and Normal for the
  [trblwave](https://github.com/jvytrbl/sound-equalizer) equalizer.

## Privacy

- No access to files, contacts, calls or your exact location, and no accessibility service.
- Calendar, approximate location, notifications and usage access are optional. You are asked, or
  turn them on yourself, only for the features that need them.
- Connections are encrypted. To find lyrics, the title, artist, album and length of the song are
  sent to LRCLIB and Better Lyrics.
- No ads, no tracking, no account.

## Installation

There is no public download yet. To try Orbl, build it yourself, see below. Then set it as your home
app: Settings → Apps → Default apps → Home app.

It installs next to Kvaesitso, not over it.

## Building

You need JDK 17 or newer and the Android SDK.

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
