# Tick Tock Passcode

High-tension Android TV local multiplayer bomb-defusal party game built in Kotlin & Jetpack Compose for TV (targeting Android 12+ / Chromecast with Google TV).

## Features
- **Tactical Bomb-Defusal HUD & Zero-Asset Audio**: Glowing LCD passcode slots, hazard-stripe accents, pulsing red bomb core, explosion screen shake, and synthesized PCM `AudioTrack` SFX (ticking, letter reveal, buzz alarm, defusal chime, explosion boom).
- **Phone-Only Local Wi-Fi Controllers**: Embedded **NanoWSD** HTTP + WebSocket server on port `8080` with TV lobby URL & QR code (zero app install on phones, 2–6 players).
- **6 Bomb Defusal Engineers** (exclusive lockout, custom vector/SVG badges, full phone UI color theming):
  - **Wire-Cutter Wyatt** (`#00E5FF`)
  - **Microchip Maya** (`#FFB300`)
  - **Circuit-Breaker Chloe** (`#00E676`)
  - **Voltage Vince** (`#D500F9`)
  - **Fuse-Master Felix** (`#FF1744`)
  - **Hazmat Hannah** (`#2979FF`)
- **396 Family-Friendly Phrases**: 1 random unique letter revealed every 5 seconds; never reveals 100% (auto-detonates 5s after the second-to-last unique letter).
- **Final 10-Second Phone Alert**: Broadcasts `FINAL_COUNTDOWN` when `<= 2` unique letters (`<= 10s`) remain, triggering accelerating Web Audio ticks + `navigator.vibrate(40)` on all phones.
- **Dead-Quiet 6-Second Buzz-In Window**: Freezes the bomb timer, locks out other phones, flashes the engineer's portrait/name/color, immediately mutes all TV & phone audio, and runs Web Speech API with automatic fallback to an autofocused text / OS-keyboard-mic input on plain HTTP.
- **Fuzzy Scoring & Match Flow**: Normalizes target & guess (lowercase, strip punctuation & leading `a`/`an`/`the`) with Levenshtein distance `<= 2`. Correct = `+200` per unrevealed unique letter; Wrong/Timeout = `-1,000` (can go negative) + red screen shake & phone vibration `[500, 100, 500]`.

## Sideloading onto Chromecast with Google TV
1. Download `app-release.apk` from the latest **Actions → Build Android TV Release APK** artifact.
2. Enable **Developer Options** and **USB / Wireless Debugging** on your Chromecast with Google TV.
3. Connect and install via `adb`:
   ```bash
   adb connect <CHROMECAST_IP>:5555
   adb install -r app-release.apk
   ```
