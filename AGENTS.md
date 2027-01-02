# Training Hub — Agent Instructions (`AGENTS.md`)

## Project Overview
- **App:** Standalone, local-first native Android strength & conditioning app (`com.traininghub.app`) built with **Kotlin, Jetpack Compose, Material 3, and Room SQLite** (`compileSdk = 36`, `targetSdk = 36`, `minSdk = 26`).
- **Core Features:** Native Strength Workout Runner (rest timer, unilateral L/R tracking, deduplicated PRs, per-exercise volume, crash-proof checkpointing, HR + Exercise Timeline Overlay), Recovery / Deload Workouts & Recovery Sets (`R`, counted in volume/frequency, excluded from e1RM/PRs), Local Exercise Library (155 curated exercises incl. optional 40-exercise Tonal pack, custom exercises, rename/merge, smart volume math), Local Routines/Folders & Starter Packs, Hands-Free Voice Logging (3 trigger modes + offline parser + optional Gemini fallback + Coach voice dictation), Natural-Language AI Reports (offline-refreshable Saved Reports, Dashboard Pinned Reports, and 1080px PNG report sharing), Customizable Dashboard & Full History screens, and Encrypted Portable Backup & Restore (Google Drive SAF / Quick Share).
- **Hardware & Ecosystem Integrations:** Direct Garmin/BLE Heart Rate Strap (`0x180D` + `0x180F`), direct REP Strive Air Bike BLE FTMS (`0x1826`), bidirectional Google Health / Android Health Connect (including historical HR fallback), in-app Gemini AI Coach, and Multi-LLM Share & Import Bridge (Claude, ChatGPT, Gemini consumer apps).
- **Optional Migration / Import Paths:** Hevy CSV import (Free & Pro), one-time selective Hevy Pro API import (auto-disconnect recommended), and optional Strava Personal API legacy ride import. No external fitness API is required to use the app.
- **Local-First Security:** All optional API keys, OAuth tokens, and user preferences are encrypted on-device in `SecureCredentialStore` (`AES-256-GCM`). No external backend server or telemetry.

## Required Development, Testing & Release Workflow
Always follow this workflow when implementing a GitHub issue or feature:

1. **Branch off latest `main`:**
   - Pull `main` and create a feature branch (e.g., `feat/issue-<N>-<short-slug>`). Do not commit feature changes directly to `main`.
2. **Bump version in `app/build.gradle.kts`:**
   - Increment `versionCode` by 1 and bump `versionName` (e.g., `1.0.15` -> `1.0.16`).
3. **Update documentation for new features & releases:**
   - Always check and update `README.md` whenever a release ships a new feature, changes user-facing behavior, or adds integrations (feature descriptions, setup/usage notes, and release tag examples).
   - Keep `AGENTS.md` in sync (Project Overview, current Room DB schema version, and Hardware & Domain Notes).
4. **Verify locally before pushing:**
   - Run `./gradlew testDebugUnitTest assembleDebug`.
   - **Skip local release signing.** Production signing credentials live in GitHub Actions Secrets (`ANDROID_KEYSTORE_*`) used by `.github/workflows/release.yml`. Never ask the user to upload `release.jks` or paste keystore passwords.
5. **Build a signed pre-release APK for on-device testing first:**
   - Push the feature branch to `bSharpCyclist/training-hub` and trigger a signed test build:
     ```bash
     gh workflow run release.yml -R bSharpCyclist/training-hub --ref <branch-name>
     ```
   - Watch the run to completion (`gh run watch <run-id> -R bSharpCyclist/training-hub --exit-status`) and share the run link so the user can install the signed APK over their existing app (preserving all data and keys) and test on their phone/hardware.
   - **Do NOT open/merge the PR or push a `vX.Y.Z` tag until the user confirms their device test passed.**
6. **Merge & cut the official release after user approval:**
   - Open a PR targeting `main` with `Closes #<N>` in the body.
   - Squash-merge and delete the feature branch (`gh pr merge <pr> -R bSharpCyclist/training-hub --squash --delete-branch`).
   - Pull `main`, create an annotated tag `v<versionName>`, and push the tag (`git push origin v<versionName>`).
   - Watch `.github/workflows/release.yml` finish and verify that `TrainingHub-v<versionName>-release.apk` is attached to the GitHub Release.

## Database & User Data Guardrails
- `TrainingHubDatabase` is currently at **version 8** (`MIGRATION_1_2` through `MIGRATION_7_8`).
- Any schema change **must**:
  1. Increment the Room DB version in `TrainingHubDatabase.kt` and update `CURRENT_DB_SCHEMA_VERSION` in `BackupModels.kt`.
  2. Provide a **lossless** `Migration(old, new)` (never use destructive fallback migrations for shipped schema changes).
  3. Verify exact SQL (`CREATE TABLE` / `CREATE INDEX` / `ALTER TABLE`) against KSP-generated `TrainingHubDatabase_Impl.java`.
  4. Add or extend migration verification tests in `app/src/test/java/com/traininghub/app/DatabaseMigrationTest.kt`.
- Cloud sync resets / cache clears must **never** delete locally recorded user data (`source = 'LOCAL'` rows in `workouts`, `workout_sets`, `routines`, `routine_folders`, `exercise_templates`, `body_measurements`, plus `hr_sessions`, `local_rides`, `hc_exports`, `saved_reports`) or `SecureCredentialStore` keys/settings.

## Hardware & Domain Notes (Do Not Regress)
- **REP Strive Air Bike (`REP-ABIKE-5500-00001` in test fixtures, FTMS `0x1826`):**
  - `0x2AD2` (`flags = 0x0BFC`) broadcasts Speed, Cadence, Avg Cadence, Distance, VPR Resistance, Power, Avg Power, Calories, Bike HR, and Elapsed Time.
  - Firmware reports `0x2AD6` as `10..250 inc 10` while sending unscaled discrete integer VPR levels (`1..8`) in `0x2AD2`. Keep `FtmsIndoorBikeParser.scaleResistanceLevel` and its hardware-packet regression test in `FtmsAirBikeTest.kt` intact.
- **Dual BLE Concurrency:**
  - Garmin BLE HRM (`0x180D`, `BleConnectionManager`) and REP Strive Air Bike (`0x1826`, `BleBikeClient`) maintain independent `BluetoothGatt` connections, with automatic fallback to bike-relayed FTMS HR if no strap is directly connected.
- **Air-Bike Interval Engine (`AirBikeIntervalEngine`):**
  - Schedule is strictly `Warm-up -> (Sprint -> Easy) x N -> Cool-down` (every sprint `1..N`, including the final sprint, is followed by its configured `EASY` recovery segment with 3-2-1 countdown and phase transition cues).
- **Air-Bike Targets (`TrainingConfig.kt`):** `80 rpm` target (green highlight) and `85 rpm` level-up signal.
- **Smart Volume & Unilateral Tracking:**
  - Preserve historical imported Hevy volume via `LEGACY_HEVY`.
  - Keep `PER_HAND_BILATERAL` (`(W × 2) × reps`) and `UNILATERAL_SINGLE_SIDE` (`W × reps` per set, numbered `1L/1R`, `2L/2R`, auto-starting rest only after both Left and Right sides complete) intact.
- **Recovery / Deload Workouts & Recovery Sets (`isRecovery`, `setType = "recovery"`):**
  - Counted in `computeSetVolumeLb`, weekly volume/frequency, KPIs, and session counts.
  - Excluded from `computeSetE1rmLb`, Main Lift Progress, Exercise Detail e1RM trends, and live/historical PR detection.
  - Exposed in the AI reporting SQL sandbox (`is_recovery`, `e1rm_lb = NULL`, `volume_lb` preserved).
  - Previous-session baseline skips newer recovery sessions for normal workouts (falling back with an `R ` prefix when only recovery history exists).
- **Tonal Equipment Pack (`showTonalEquipmentPack`):**
  - Defaults to `false` for clean onboarding of non-Tonal users; never hide Tonal exercises that already have logged workout history or routine usage.
- **Health Connect:** Keep bidirectional sync intact (reads sleep/stages, RHR, overnight HRV RMSSD, steps/calories, body composition, external workouts, and historical workout HR fallback; writes lifting workouts with exercises, air-bike rides with VPR/distance/calories, and 1 Hz HR streams).

## Cloud VM Build Tips
- JDK and Android SDK (`/opt/android-sdk`, including `android-36` and `build-tools/35.0.0`) are preinstalled in the cloud VM.
- If `repo.maven.apache.org` returns HTTP `429` rate limits, configure Google's official Maven Central mirror (`https://maven-central.storage-download.googleapis.com/maven2`) in `~/.gradle/init.d/maven-mirror.init.gradle.kts` rather than editing `settings.gradle.kts`.
