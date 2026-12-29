# Anki Focus Launcher

A minimalist Android home screen that turns "five more minutes of scrolling" into vocabulary practice.
When an app's time limit runs out, opening it again means answering cards from your **AnkiDroid** deck,
and the answers go back into AnkiDroid as real reviews.

No accounts, no ads, no subscriptions, no tracking. Everything runs on the phone.

![Home screen, time limit, unlock challenges, voice commands](docs/hero.png)

**[⬇ Download the latest APK](../../releases/latest)** · Android 9+

---

## What it does

| | |
|---|---|
| 🕐 **Time limits that don't reset** | Opening a limited app starts a 5-minute budget (configurable). The clock only runs while the app is on screen, and leaving and coming back continues from what was left. Resets at midnight. |
| 🃏 **AnkiDroid unlock challenges** | After the limit runs out, the next open asks you cards from your deck. Each overrun adds more (2 → 4 → 6 …, max 20). Wrong answers count as *Again*, right ones as *Good*, right in AnkiDroid. |
| 🔁 **Both directions** | English → Russian, Russian → English, or mixed. Wrong options never include synonyms, so exactly one answer is right. |
| 🌀 **Scroll nudge** | Scroll non-stop for 45 s (configurable) and a popup suggests one of your "good" apps instead: reading, languages, music. |
| 📅 **Free-time button** | Reads your calendar (Google Calendar syncs into it). When nothing is on, a *Free until 18:00 · take a break* pill offers your leisure apps. |
| 🎙 **Voice commands** | Long-press the mic: "open Telegram", "call mom", "alarm at 7:30", "timer 10 minutes", "torch", "radio". Russian and English. Uses on-device recognition when available. |
| 🎨 **Calm home screen** | Clock, a few apps, your own background picture, color themes, monochrome mode, 4-direction swipes, lofi radio button. |
| 🚫 **Blocking** | Block now, blocking schedules, notification filter, block opening short videos. |

<p>
  <img src="docs/screenshots/home.png" width="200" alt="Home screen">
  <img src="docs/challenge.svg" width="200" alt="Unlock challenge (illustration)">
  <img src="docs/screenshots/free-time.png" width="200" alt="Free-time suggestion">
  <img src="docs/screenshots/settings.png" width="200" alt="Settings">
</p>

---

## How the limit works

```mermaid
flowchart TD
    A([Open a limited app]) --> B{Time left today?}
    B -- yes --> C[Continue the budget<br/>thin progress bar on top]
    B -- no session yet --> D{Limit already ran out today?}
    D -- no --> E[Start a 5-minute budget]
    D -- yes --> F[Unlock challenge<br/>overruns × step cards]
    F -- all answered --> E
    F -- give up --> X([App closes])
    C --> G{Budget used up?}
    E --> G
    G -- no, you leave --> P[Pause: the budget is saved]
    P --> A
    G -- yes --> H[Time's up screen<br/>overrun +1]
    H -- I need more time --> F
    H -- close --> X
```

The budget is kept per app per day and survives leaving the app, locking the screen and restarting the phone,
so "close and reopen" no longer gives you a fresh five minutes.

## How the AnkiDroid sync works

```mermaid
sequenceDiagram
    participant L as Launcher
    participant A as AnkiDroid (ContentProvider)
    L->>A: query schedule (deck, limit n)
    A-->>L: cards due today
    L->>A: query notes of the deck
    A-->>L: fronts and backs (for wrong options and practice)
    Note over L: build 4-option questions<br/>EN→RU or RU→EN, no synonyms
    L->>L: you answer
    L->>A: update schedule: answer_ease 3 (Good) or 1 (Again)
    A-->>L: saved ✓
```

- Cards **due today** come first and their answers are saved as reviews.
- When nothing is due, other cards of the deck are asked as **practice**, which doesn't touch their schedule.
- Long card backs ("Translation: … Usage: … Example: …") are reduced to the translation line.
- Cards with the Russian side on the front (reversed templates) are detected and turned around.

## How voice commands find an engine

```mermaid
flowchart LR
    M([Long-press mic]) --> R1[Last engine that worked]
    R1 -- fails --> R2[On-device recognizer]
    R2 -- fails --> R3[Installed recognition services<br/>Google first]
    R3 -- fails --> R4[System default]
    R4 -- fails --> R5[Google voice popup]
    R1 & R2 & R3 & R4 & R5 -- text --> P[Parse command] --> Run([Open app · call · alarm · timer · torch · radio])
```

Some phones (ColorOS, for example) ship a default recognizer that refuses other apps,
so the launcher tries every engine in turn and remembers the one that works.

---

## Install

1. Download `anki-focus-launcher-*.apk` from [Releases](../../releases/latest) and open it.
   If the phone asks, allow *Install unknown apps* for your browser or file manager.
2. Press Home and pick **Minimal** as the default launcher.
3. Settings → *In-app time reminder*: turn on the accessibility service and choose the apps to limit.
4. Optional: Settings → *Unlock challenges* → allow AnkiDroid access and pick your deck.

### Permissions, and why

| Permission | Used for |
|---|---|
| Accessibility service | Knowing which app is on screen, drawing the timer and challenge on top of it, spotting long scrolling |
| AnkiDroid database | Reading your deck and saving answers as reviews |
| Calendar (read) | The free-time button |
| Microphone, contacts, phone | Voice commands ("call mom") |
| Notification access | Notification filter |

No data of yours leaves the phone. The network is used only for the radio stream and, if your recognition engine is a cloud one, for speech audio.

## Build

```bash
./gradlew assembleRelease
```

Kotlin, Jetpack Compose, a single activity, no third-party libraries beyond AndroidX.
Without a `keystore.properties` the release build is signed with the debug key;
copy `keystore.properties.example` to sign with your own.

```
app/src/main/java/dev/minimal/launcher/
├── data/      Store (settings), Challenge (AnkiDroid), FreeTime (calendar), Voice (command parser), Apps
├── service/   FocusService (accessibility: limits, overlays, scroll nudge), RadioService, NotifService
└── ui/        Home, Settings, ChallengeUi, Leisure, VoiceUi, Background, …
```

Unit tests for the voice command parser: `./gradlew :app:testDebugUnitTest`.

## License

[MIT](LICENSE). Inspired by minimalist launchers; not affiliated with any of them.
