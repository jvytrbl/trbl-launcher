# Orbl Lyrics

The music player, the lyrics and two widgets, as a small app of its own, for any launcher.

- **Widgets:** *Player* and *Player, slim*. Both can be stretched in all directions and arrange
  themselves to fit. They are updated when the song changes, or starts or stops, and at no other time.
- **Player:** cover, buttons and lyrics that light up word by word. Lyrics of your own can be written,
  pasted, opened from a file or scanned from Orbl Lyrics Studio.

## What it must stay

- Light. It keeps no covers: whoever shows one holds it, and it is gone with them (`music/Covers.kt`).
  Every list that lives as long as the app has a limit, and everything that is registered is
  unregistered.
- Measured before it is handed out: dozens of songs on a virtual phone, with the memory read after
  each few, in the player and on the home screen. The line has to stay flat.
- It reads no notifications. The access is only there because Android tells nobody else what plays.

The player and the lyrics came from the launcher in this repository, which is a fork of Kvaesitso.
Same license.
