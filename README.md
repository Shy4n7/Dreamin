<img width="1774" height="887" alt="Dreamin banner" src="https://github.com/user-attachments/assets/864e837d-9656-4a94-9579-e8bf8d0aeccc" />

# Dreamin

[![Android CI](https://github.com/Shy4n7/Dreamin/actions/workflows/android-ci.yml/badge.svg)](https://github.com/Shy4n7/Dreamin/actions/workflows/android-ci.yml)
[![Latest release](https://img.shields.io/github/v/release/Shy4n7/Dreamin?label=APK)](https://github.com/Shy4n7/Dreamin/releases/latest)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF)
![Min SDK](https://img.shields.io/badge/minSdk-26-3DDC84)

Dreamin is a minimalist, ad-free Android music player built for private listening. It streams at 320 kbps, builds a radio-style queue for you, and stays out of the way.

No sponsored content. No skip limits. Just music.

## Why I built it

Every major streaming app makes the same tradeoffs: ads between songs, discovery driven by what pays, and a UI designed to keep you scrolling rather than listening. I wanted an app that just plays music. Dreamin started as something for myself and a few friends, so it is lean, fast and does not care about engagement metrics.

## Features

- **Search and stream:** find and play songs instantly at 320 kbps
- **Smart queue:** radio-style "up next" built from genre, artist and language signals
- **Recommendations:** suggestions based on what you have been listening to
- **Trending charts:** language-aware charts for Tamil, Hindi, English, Telugu and Malayalam
- **Downloads:** save songs and keep playing when you are offline
- **Spotify playlist import:** paste a Spotify playlist link to bring it into your library
- **Sound settings:** built-in equalizer with AutoEq presets
- **Android Auto:** browse and play from the car screen
- **Lock screen and notification controls:** full Media3 MediaSession support
- **Playlists, favorites, sleep timer and weekly listening stats**
- **Themes:** Sonic Nocturne, Blue Hour, Rose Dusk and Forest Night

## Design

UI explorations that guided the Now Playing and Search screens (HTML mockups in [`docs/designs`](docs/designs)):

| Now Playing (Oceanic Glass) | Now Playing (variant) | Search (bento grid) |
|---|---|---|
| <img src="docs/designs/now_playing_oceanic_glass_1/screen.png" width="240"> | <img src="docs/designs/now_playing_oceanic_glass_2/screen.png" width="240"> | <img src="docs/designs/search_bento_grid/screen.png" width="240"> |

## Install

Download the latest signed APK from [Releases](https://github.com/Shy4n7/Dreamin/releases/latest) and open it on your phone (Android 8.0 or newer). You may need to allow installs from unknown sources.

## Tech stack

### Android

| Layer | Technology |
|-------|-----------|
| Language | Kotlin |
| UI | Jetpack Compose, Material 3, Navigation Compose |
| Playback | Media3 ExoPlayer + MediaSessionService |
| Networking | Retrofit + OkHttp |
| Local storage | Room (database) + DataStore (preferences) |
| Images | Coil + Palette API |
| SDK | min 26, target 35 |

### Backend (optional admin dashboard)

| Layer | Technology |
|-------|-----------|
| Framework | FastAPI (Python 3.11) |
| Server | Uvicorn (ASGI) |
| HTTP client | HTTPX (async) |

## Architecture

```
Android app (fully standalone, streams directly)
├── MusicPlayerViewModel   single StateFlow, business logic and on-device fallbacks
├── MusicService           foreground service: ExoPlayer, MediaSession, Android Auto library
├── QueueController        radio-style queue, persistence, pre-buffering
├── Room database          playlists, favorites, history, downloads, stats
├── DataStore              user preferences, chart cache
└── On-device engine       320 kbps stream resolution, search and queueing
```

## Getting started

### Android app

1. Clone the repo and open it in Android Studio (JDK 21).
2. Connect a device or start an emulator.
3. Press **Run**, or on Windows run `run_app.bat`.

Command line build:

```bash
./gradlew assembleDebug
```

### Tests

```bash
./gradlew testDebugUnitTest          # JVM unit tests (queue, playback switching, cache, UI logic)
./gradlew connectedDebugAndroidTest  # instrumented tests (Spotify and text playlist import)
```

CI runs the build and unit tests on every pull request.

### Backend (optional)

For the local admin analytics dashboard:

```bash
cd backend
pip install -r requirements.txt
export DREAMIN_ADMIN_TOKEN="choose-a-long-random-value"   # PowerShell: $env:DREAMIN_ADMIN_TOKEN = "..."
python app.py
```

The admin page stays closed (403) until `DREAMIN_ADMIN_TOKEN` is set.

## API reference (optional backend)

| Method | Endpoint | Description |
|--------|----------|-------------|
| GET | `/` | Health check |
| GET | `/api/mobile/health` | App health check |
| POST | `/api/mobile/register` | Register device |
| GET | `/api/mobile/search?q=` | Search songs |
| GET | `/api/mobile/chart?language=` | Trending chart |
| GET | `/api/mobile/play?id=&artist=&title=` | Get stream URL |
| GET | `/api/mobile/up_next?song_id=` | Queue suggestions |
| GET | `/api/mobile/recommend?song_id=` | Recommendations |
| GET | `/admin/users?token=` | Admin monitoring dashboard |

## Project structure

```
Dreamin/
├── app/                         Android app
│   └── src/main/java/com/shyan/dreamin/
│       ├── data/                Room, DataStore, models, network, queue, recommendation, repositories
│       ├── service/             MusicService, queue, cache, equalizer, Android Auto
│       ├── viewmodel/           MusicPlayerViewModel
│       └── ui/                  Compose screens, components, themes
├── backend/                     optional FastAPI admin and analytics server
├── release/                     release signing and version file
└── .github/workflows/           CI and APK release workflows
```

## Releases

Bump the number in `release/VERSION` and merge to `main`. The Release APK workflow builds a signed APK and publishes it as `v<number>`. See [`release/README.md`](release/README.md).

## What's next

- Social listening: share what you are playing with friends
- Smarter recommendations: move beyond history toward taste modeling
- iOS support

## What I learned

- Keep all player state in one flow, so the app, lock screen and car screen never disagree.
- Playback has to survive slow networks and the app being closed, so it runs in its own service with a cache.
- Queue logic is easy to break without noticing. Unit tests catch dropped or repeated songs.
- Default secrets in code are public secrets.

## License

Personal project, not licensed for redistribution.
