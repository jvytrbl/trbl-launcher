# Orbl

**Orb**it + tr**bl**: a personal Android launcher with a smoky, liquid-glass look, built on top of
[Kvaesitso](https://github.com/MM2-0/Kvaesitso). It adds home pages, a music experience with synced
lyrics, and a calmer, minimal style, and leaves out what a personal launcher does not need.

Made for a Google Pixel 7, it runs on Android 8.0 or higher.

## What's different from Kvaesitso

### Home pages
- **Page 1** is a clean overview: clock and your widgets, ending above the page dots.
- **App pages** after it hold a 4 × 6 grid of apps. The rows fill the page down to the dots.
- **Dock** with up to 5 apps, the same on every app page. It slides away on page 1.
- **Folders:** drop an app onto another to make one, then tap the name to rename it.
- **Rearranging:** hold an app or an empty spot. Drag apps between cells, pages and the dock. Hold
  at the screen edge to go to the next page; past the last page, a new one is added. Drag onto
  Remove, App info or Uninstall at the top.
- **Drag from the app list** straight onto a page, or use **Add to home** in an app's menu.
- **Widgets on app pages**, from the launcher or other apps, in any size. Resize them with the
  corner handle and move them by holding. Apps under a widget move to free spots.
- **Home button** always goes back to page 1.

### App list
- All apps on one sheet of smoky glass, grouped by first letter. Slide along the letters on the
  right to jump.
- **Search finds apps, and only apps.** Kvaesitso's search for files, contacts, events, places,
  Wikipedia, websites and units is removed, with its permissions.

### Widgets
- **Phone status:** battery, storage, memory, connection, screen time and data use, more of it the
  larger the widget.
- **trblwave:** the current sound of the [trblwave](https://github.com/jvytrbl/sound-equalizer)
  equalizer, with on/off and Normal.
- **Other apps' widgets as smoke glass:** dark, light and colourful ones. Pictures keep their
  colours. Turn it off under Settings → Home screen → Smoke glass widgets.

### Smoke mono icons
White symbols on dark smoky circles, with a fine rim and a soft shadow, on the home pages, dock and
folders. Apps without a one-colour icon get a silhouette in the same style. The app list keeps the
apps' own colours. Turn it off under Settings → Home screen → Home page icons.

### Music
- **Glass music card** on page 1, and a **mini music bar** above the dots on the app pages.
- **Music player:** a full-screen player with a sharp cover, "Playing from" (playlist or player),
  shuffle, repeat and output device, on slowly flowing colours taken from the cover.
- **Synced lyrics** with a word-by-word glow. Tap a line to jump to it.
- **Lyrics settings:** text size, font, glow strength and background motion (or none).
- **Lyrics page:** while music plays or is paused, a page left of page 1 shows the lyrics
  centred, the current line large with the lines around it fading out, and one slim pill of
  controls. It has no search bar.

### Glass and wallpaper
- Glass cards and dock that blur the wallpaper behind them.
- **Your glass:** sliders for smoke, blur and colour tint, with a live preview, under Settings → Home
  screen → Wallpaper.
- The wallpaper is picked with the launcher's own picker and cropper (search bar menu →
  Wallpaper). The launcher tells you if the wallpaper was changed somewhere else.

### Smoother
- Icons on the home pages load only while shown, and the screens stop listening for updates while
  the launcher is in the background.
- Calmer swipe detection: scrolling page 1 no longer opens search by accident, and widgets with a
  search field don't open the keyboard by themselves.
- The charging animation is off by default. It can be turned on again in Settings.

### Private and safe
- No access to files, contacts, calls or exact location. Only encrypted internet connections.
- No calendar, location, notification or usage access unless you allow it.

### Diagnostics
Settings → Diagnostics records smoothness per screen, memory, processor time per minute and per
part of the launcher, notification updates, search speed, and how warm and fast the phone itself is. **Copy** or **Share** gives a plain
text report.

## Installation

Download the APK and open it on your phone. Android asks you to allow installs from that app the
first time. Then set Orbl as your home app (Settings → Apps → Default apps → Home app).

The app id is `com.jvytrbl.launcher.release`, so it installs next to Kvaesitso, not over it.

## Building

```
./gradlew :app:app:assembleDefaultRelease
```

The APK is written to `app/app/build/outputs/apk/default/release/`. A release build needs your
own signing key, which is never committed.

## Thanks to

- [Kvaesitso](https://github.com/MM2-0/Kvaesitso) by MM2-0 and its contributors, which this
  launcher is built on
- [LRCLIB](https://lrclib.net) and [Better Lyrics](https://docs.betterlyrics.org) for synced lyrics
- [@EliotAku](https://github.com/EliotAku) for Kvaesitso's app icon

## License

This software is free software licensed under the GNU General Public License 3.0, like Kvaesitso.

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
