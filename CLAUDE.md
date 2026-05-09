# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Build & Run

```bash
# Debug build
./gradlew assembleDebug

# Run unit tests
./gradlew test

# Run a single test class
./gradlew test --tests "com.example.firstcc.ExampleUnitTest"

# Run instrumented tests (requires connected device/emulator)
./gradlew connectedAndroidTest

# Lint
./gradlew lint
```

The project uses KSP (not KAPT) for annotation processing. When adding new Room DAOs or Hilt modules, ensure the `ksp` plugin is applied and use `ksp(...)` in dependencies, not `kapt(...)`.

## Architecture

This is an Android app (minSdk 28, targetSdk 36) built with Jetpack Compose, Hilt DI, Room, and Kotlin Coroutines/Flow. It follows a clean architecture layering:

```
ui/          → Compose screens + HiltViewModels (StateFlow-based UiState)
domain/      → Use cases + domain models (pure Kotlin, no Android deps)
data/        → Repositories, Room entities/DAOs, remote API, preferences
di/          → Hilt modules (currently only DatabaseModule)
```

### Core data flow

The app is an AI diary generator. Each day it:
1. Reads call logs (`CallRecordingRepository` via `CallLog.Calls` ContentProvider), matches audio files from MediaStore by last-7-digits of phone number
2. Reads device notes (`NotesRepository`) and calendar events (`CalendarRepository`)
3. Transcribes matched call recording files via Android's `SpeechRecognizer` (`SpeechRecognitionService`) — runs on `Dispatchers.Main` because `SpeechRecognizer` requires the main thread
4. Sends all data to the DeepSeek API (`ClaudeApiService` — despite the class name, it calls `api.deepseek.com`) to generate a diary entry
5. Persists the result in Room (`DiaryRepository` → `DiaryEntryDao`)

`ProcessDayUseCase` orchestrates steps 1–5 for a single date. `SyncHistoricalDataUseCase` wraps it in a Flow to process a date range, emitting `SyncProgress` per day.

### Navigation

Three bottom-nav tabs: **Home** (trigger diary generation / historical sync), **Notebook** (browse/search diary entries), **Profile** (set DeepSeek API key and user email). Routes are defined in `BottomNavItem`. The only non-tab route is `diary_detail/{entryId}` (Long).

### API key storage

The DeepSeek API key is stored in DataStore Preferences (`UserPreferences`, key `claude_api_key`). `ProcessDayUseCase` reads it at invocation time via `userPrefs.apiKey.first()` and throws `IllegalStateException` if blank.

### Entity ↔ domain mapping

`DiaryEntryEntity` stores dates as ISO-8601 strings and timestamps as epoch millis. `DiaryRepository` owns the mapping between entity and `DiaryEntry` domain model (using `LocalDate.parse` / `Instant.ofEpochMilli`).

### Database

Single Room database `diary_db`, version 1, `fallbackToDestructiveMigration()` — schema migrations will destroy data. The database has one table: `diary_entries`.
