# Training Hub

A standalone, local-first native Android strength and conditioning app built with **Kotlin, Jetpack Compose, Material 3, and Room SQLite** — no backend server, no required account, and no recurring subscription.

Log lifting workouts hands-free, track custom exercises with accurate equipment-aware volume math, pair your BLE heart rate strap and FTMS air bike directly, sync bidirectionally with Google Health (Android Health Connect), generate custom natural-language reports & charts that refresh offline on your Dashboard, and coach yourself with your existing AI subscription or Gemini API key — with 100% of your data stored locally on your device.

> **New here?** Install the APK and start logging workouts right away. Optional integrations (BLE sensors, Health Connect, AI Coach) and legacy migrations from **Hevy** or **Strava** live neatly in Settings.

---

## Background & Built with Antigravity

Training Hub started out as a personal project to capture both strength lifting and cardio data in one place — and sync seamlessly with **Google Health (Health Connect)** — instead of juggling a bunch of separate fitness apps.

The entire app was **built with Antigravity**, and the repository is structured to stay clean, well-tested, and easy to expand upon (with architecture and release guardrails documented in [`AGENTS.md`](AGENTS.md) alongside a comprehensive unit-test suite). Feature requests and issues are welcome and may be entertained, and if you want to tailor Training Hub to your own gym equipment, sensors, or training workflow, you are encouraged to **clone or fork the repository and customize it yourself with Antigravity**.

---

## Screenshots

<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/screenshots/01-dashboard.png" alt="Training Dashboard" width="240" /><br />
      <strong>Training Dashboard</strong><br />
      <sub>Quick launchers, 28-day KPIs &amp; customizable Main Lifts</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/02-workout-hr-overlay.png" alt="HR + Exercise Overlay" width="240" /><br />
      <strong>HR + Exercise Overlay</strong><br />
      <sub>1 Hz BLE HR curve, shaded exercise blocks &amp; zones</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/03-airbike-ride-profile.png" alt="Air-Bike Ride Profile" width="240" /><br />
      <strong>Air-Bike Ride Profile</strong><br />
      <sub>Power, Cadence, HR &amp; VPR 1–8 lanes + sprint table</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <img src="docs/screenshots/04-airbike-setup.png" alt="Air-Bike &amp; Dual BLE Setup" width="240" /><br />
      <strong>Air-Bike &amp; Dual BLE Setup</strong><br />
      <sub>FTMS Air Bike + BLE HRM strap &amp; interval presets</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/05-routines-library.png" alt="Routines &amp; Multi-LLM Bridge" width="240" /><br />
      <strong>Routines &amp; Multi-LLM Bridge</strong><br />
      <sub>Exercise Library, AI Share/Import, Local &amp; Hevy routines</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/06-gemini-coach.png" alt="Gemini AI Coach" width="240" /><br />
      <strong>Gemini AI Coach</strong><br />
      <sub>Voice dictation &amp; 1-tap routine review/save proposals</sub>
    </td>
  </tr>
</table>

---

## Features

### Strength Training & Tracking
- **Native Strength Workout Runner:** Fast gym-friendly set/rep/weight/RPE logging with warm-up, normal, recovery (`R`), failure, and drop sets; auto-starting rest timer with audio/vibration cues and foreground notification; side-by-side **Previous Session** reference (automatically skipping newer recovery sessions during normal workouts or badging `R ` when only recovery history exists); two-layer persistent routine/setup notes and live session notes; unilateral L/R tracking (`1L`/`1R`, `2L`/`2R`, `R·L`/`R·R`, rest timer triggers only after both sides complete); deduplicated live PR trophy badges; per-exercise total volume; crash-proof Room auto-checkpointing; and mid-workout add/swap/reorder.
- **Recovery & Deload Workouts:** Flag an entire workout or routine as **Recovery** (live, while editing a completed workout, in the Routine Editor, or via AI Coach proposals) or tag individual sets as **Recovery (`R`)** (including voice commands like *"recovery set..."* or *"deload..."*). Recovery workouts and sets still count toward volume, working sets, minutes, and session frequency, while being excluded from e1RM calculations, Main Lift Progress, Exercise Detail e1RM trends, and PR detection. Track and filter them with teal **Recovery** badges across the Dashboard, Workout Summary, Exercise Detail, and **All Workouts** history, and tap **"Should I deload?"** in Coach for recovery-cadence guidance.
- **Local Exercise Library & Smart Volume Math:** 155 curated starter exercises (115 general barbell, trap bar, EZ-bar, dumbbell, kettlebell, cable, machine, and bodyweight movements plus an optional 40-exercise **Tonal Equipment Pack** toggled off by default). Create unlimited custom exercises, rename/merge/archive, use 1-tap **Clone to Equipment**, and inspect per-exercise history, e1RM trends, and PRs. Load-basis volume math distinguishes bilateral per-hand dumbbells (`×2`), unilateral single-side sets (`×1`), pure/weighted/assisted bodyweight (using your latest weigh-in), and duration/weighted carries while preserving imported `LEGACY_HEVY` volume math untouched.
- **Native Routines, Folders & Starter Packs:** Full local CRUD for routines and folders (create, edit, duplicate, delete, reorder, supersets, and Recovery / Deload routines that auto-enable Recovery mode on launch) plus 1-tap **Starter Routine Packs** (*Full Body A/B*, *Upper / Lower*, *Push / Pull / Legs*).
- **Hands-Free Voice Logging & Coach Voice Input:** Log weights, reps, RPE, L/R sides, recovery/deload sets, rest timers, and undo commands during active workouts using three selectable trigger modes (**Tap-to-Talk**, **Bluetooth Earbud / Media Button**, or **Continuous Hands-Free** with wake word). Uses an instant offline parser with optional Gemini Flash fallback and spoken TTS readback. Also includes voice dictation directly inside the AI Coach composer.

### Direct BLE Hardware (Dual Concurrency)
- **Garmin / Standard BLE Heart Rate Strap (`0x180D` + Battery `0x180F`):** Pair any standard GATT heart rate strap (Garmin HRM-Dual, HRM-Pro, HRM-Pro Plus, HRM 200/600), monitor live BPM and battery, auto-record 1 Hz HR streams alongside strength workouts via a foreground service, and view the post-workout **HR + Exercise Timeline Overlay** (shaded exercise blocks, set completion markers, 5-zone breakdown, peak & 1-minute recovery drop).
- **REP Strive Air Bike (`0x1826` FTMS):** Runs concurrently with your BLE HR strap (falling back automatically to bike-relayed FTMS HR if no strap is connected). Full-screen live ride computer supporting configurable intervals (`Warm-up → (Sprint → Easy) × N → Cool-down`) or Free Ride, 3-2-1 audio countdown cues, color-coded 80/85 rpm targets, Watts, HR zones, live VPR resistance level tracking (`0x2AD2`/`0x2AD6`), and a live power/cadence sparkline. Completed rides include a stacked-lane ride profile chart and **Sprint-by-Sprint Breakdown**.

### Recovery, Analytics & AI Coaching
- **Bidirectional Google Health / Android Health Connect:** Pull sleep duration and stages, resting HR, overnight HRV (RMSSD), daily steps and calories, body composition, and external activities onto your Dashboard and into AI Coach context — plus automatic Health Connect HR fallback for imported workouts. Export Training Hub strength workouts (with exercises), air-bike rides (with VPR/distance/calories), and 1 Hz HR streams back to Google Health.
- **Natural-Language AI Reports, Saved Reports & Shareable Graphics:** Ask Gemini Coach in plain English for custom breakdowns, trends, or comparisons across lifting sets, workouts, exercises, air-bike rides, HR, bodyweight, and Health Connect recovery.
  - **Air-Gapped On-Device SQL Sandbox:** Gemini generates and self-heals read-only SQL executed against a disposable in-memory SQLite reporting database (`PRAGMA query_only = ON`) that mirrors Training Hub's smart volume and e1RM math — including `is_recovery` and `set_type = 'recovery'` (`e1rm_lb = NULL` with `volume_lb` preserved) — while your main Room database is never directly writable.
  - **Interactive Report Cards:** View KPI summary tiles, interactive tap/drag bar, stacked-bar, and line charts, compact data tables with friendly formatted column headers, and collapsible SQL inspection.
  - **Saved Reports & Offline Refresh:** Save any report to re-run its query locally on-device with zero AI tokens whenever you want fresh numbers; rename, delete, or jump back into Coach to refine it.
  - **Pinned Reports on Dashboard:** Pin saved reports into a customizable **Pinned Reports** Dashboard section with ordering controls, collapsed data tables by default on charted reports, and automatic offline batch refresh whenever training, recovery, or bodyweight data updates.
  - **Shareable Report Graphics & Copy:** Export crisp 1080px branded PNG report cards via the Android Share Sheet (ready for social media or messaging) or copy formatted plain-text summaries to the clipboard.
- **Customizable Dashboard & Full History:** Reorder, collapse, or hide Dashboard sections (including **Pinned Reports**); configure tracked **Main Lifts** (e1RM chart and Best/Latest table) right inside the app; tune recent item counts; browse **All Workouts** (including **Recovery** filter & search) and **All Rides** history screens; and log local bodyweight entries.
- **Multi-LLM AI Coach (No Subscription Lock-In):**
  - **In-App Gemini Coach:** Add a Google AI Studio Gemini API key for multi-turn coaching threads, live model selection, voice dictation, athlete/equipment notes, deload readiness coaching (*"Should I deload?"*), natural-language report generation, and a **Routine Review & Approve Editor** (including `is_recovery` and `recovery` set support via `propose_routine`) that saves directly to your local database.
  - **Share & Import Bridge (Claude, ChatGPT, Gemini mobile apps):** 1-tap **Share to AI Coach** exports your training history (with `[RECOVERY]` tags and cadence summary), PRs, HR, recovery metrics, and JSON schema (including `is_recovery` / `recovery` sets) via the Android Share Sheet / clipboard so you can use your existing consumer AI subscription, then paste or share routine JSON back into Training Hub — zero API keys required.

### Privacy & Portability
- **Encrypted Portable Backup & Restore:** Export all 18 local Room tables (including Coach threads/messages and saved reports) plus preferences (including pinned Dashboard reports) as a compressed `.json.gz` snapshot to Google Drive (SAF) or via Quick Share. Supports **Merge** (great for phone ↔ tablet) and **Replace** restore modes, with optional passphrase-encrypted (`AES-256-GCM`) credential bundling.
- **100% Local-First Security:** Zero external backend servers, zero accounts, and zero telemetry. All optional API keys, OAuth tokens, and preferences are encrypted on-device in Android Keystore (`AES-256-GCM`).

---

## Installation

1. **Prebuilt APK (Recommended):** Download the latest signed `TrainingHub-vX.Y.Z-release.apk` from [GitHub Releases](https://github.com/bSharpCyclist/training-hub/releases) and install it on any **Android 8.0+ (API 26+)** device.
2. **Build from Source:** See [Building & Releasing Signed APKs](#building--releasing-signed-apks) below.

You can check the installed version, build number, and local database schema anytime in **Settings** (top-bar version badge and **About Training Hub** card at the bottom of Settings).

---

## First-Time Setup

Training Hub works immediately out of the box — **no external fitness APIs or accounts are required.**

1. **Start Lifting Immediately:** Open the **Dashboard** and tap **Start Workout**, or open the **Routines** tab to load a 1-tap **Starter Routine Pack** (*Full Body*, *Upper / Lower*, or *Push / Pull / Legs*) and browse the Exercise Library. *(Optional: enable the **Tonal Equipment Pack** toggle in Settings or the Exercise Library if you train on Tonal.)*
2. **Optional Integrations (`Settings`):**
   1. **Garmin / BLE Heart Rate Strap:** Wear your HRM strap, tap **Scan for HR Straps** to pair (`0x180D`), and optionally set your Max HR for 5-zone breakdowns.
   2. **REP Strive Air Bike (FTMS):** Pedal briefly to wake the console, tap **Scan for Air Bike** to pair (`0x1826`), and inspect live FTMS diagnostics (Watts, RPM, VPR resistance).
   3. **Google Health / Health Connect:** Tap **Connect Health Connect** to grant read/write permissions for recovery metrics, external activities, historical HR fallback, and workout exports.
   4. **Gemini AI Coach:** Paste a Google AI Studio Gemini API key, optionally refresh to pick a live Gemini model, and customize your Athlete & Equipment Notes. *(Skip this anytime and use the **Share to AI Coach** bridge in Routines with Claude, ChatGPT, or Gemini mobile apps instead.)*
   5. **Hands-Free Voice Logging:** Pick your preferred trigger mode (*Tap-to-Talk*, *Bluetooth Earbud / Media Button*, or *Continuous Hands-Free*), TTS readback, and optional Gemini fallback.
   6. **Backup & Restore:** Export encrypted snapshots to Google Drive or transfer between devices via Quick Share.

---

## Optional Data Import & Migration

Coming from another app? Expand **Settings → 7. Import Data & Migration (Optional)** to bring your history onto your device — everything is saved locally so you can keep Training Hub 100% standalone afterwards.

- **Hevy CSV Import (Free & Pro):** In Hevy go to *Profile → Settings → Export & Import Data → Export Workouts* (or *Export Measurements*), then pick the `.csv` file in Training Hub. Includes unit selection, duplicate preview, and automatic Health Connect HR fallback since Hevy CSV exports do not contain HR streams.
- **One-Time Hevy Pro API Import:** Paste your Hevy developer key from `hevy.com/settings?developer`, choose what to import (workouts, routines/folders, exercises defaulting to *used + custom only*, and bodyweight measurements), and keep *"Disconnect & clear API key after import"* checked to finish cleanly in standalone mode.
- **Strava Personal API (Optional Legacy Rides):** Create a personal app at `https://www.strava.com/settings/api` with **Authorization Callback Domain** set to `traininghub.local`, enter your Client ID & Client Secret, tap **Connect Strava**, and optionally select an air-bike gear filter.

---

## Customization & Developer Configuration

- **In-App (No Code Changes):** Dashboard section order/visibility/collapse, **Pinned Reports**, **Main Lifts** e1RM picker, recent history counts, **Tonal Equipment Pack** toggle, Max HR, Athlete & Equipment Notes, Air-Bike interval presets, and Voice trigger modes are all configurable inside the app and included in backups.
- **Source Defaults (`app/src/main/java/com/traininghub/app/TrainingConfig.kt`):** Edit `MAIN_LIFTS` for fresh-install default tracked lifts, `AIRBIKE_TARGET_RPM` / `AIRBIKE_LEVEL_UP_RPM` / `SPRINT_*` constants for air-bike sprint detection and target thresholds, or `FALLBACK_GEMINI_MODELS` for offline model defaults.

---

## Building & Releasing Signed APKs

### Local Development Build & Tests
Open the repository in Android Studio, or run from the terminal (JDK 17+ / 21 and Android SDK 36):
```bash
./gradlew testDebugUnitTest assembleDebug
```
Local signed release builds (`./gradlew assembleRelease`) require `release.jks` and `keystore.properties` in the repo root (both are gitignored).

### Continuous Integration (GitHub Actions)
- **`.github/workflows/ci.yml`** runs `./gradlew testDebugUnitTest assembleDebug` automatically on pushes and pull requests to `main` — no signing secrets required.

### Automated Signed Releases (`.github/workflows/release.yml`)
Release signing credentials live in encrypted GitHub Actions secrets (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`). Forks can supply their own signing secrets and release seamlessly (the upstream SHA-256 certificate fingerprint check is scoped to `bSharpCyclist/training-hub`).

To cut a signed release:
1. Increment `versionCode` and update `versionName` in `app/build.gradle.kts` (include a lossless Room `Migration` + unit test for any schema change, and update `README.md` for any new features or user-facing changes).
2. Verify locally with `./gradlew testDebugUnitTest assembleDebug`.
3. Trigger a pre-release signed build on your branch if testing on hardware:
   ```bash
   gh workflow run release.yml -R <owner>/training-hub --ref <branch-name>
   ```
4. After merging to `main`, create and push a version tag:
   ```bash
   git tag -a v1.0.18 -m "Release v1.0.18"
   git push origin v1.0.18
   ```
   GitHub Actions automatically runs unit tests, builds and signs the APK, and attaches `TrainingHub-v1.0.18-release.apk` to the GitHub Release.

---

## License

Released under the [MIT License](LICENSE).
