# Training Hub (Native Android)

Personal native Android app (**Kotlin + Jetpack Compose + Room SQLite**) combining **Hevy Pro**, **Strava**, and **Gemini AI Coach** into a single local-first training hub.

## Features
- **Unified Training Dashboard:** 28-day KPIs, barbell Main Lift e1RM chart & Best/Latest table, Monday-start Weekly Sessions & Hevy-exact Total Volume (warm-ups + historical Hevy bodyweight on weighted/assisted bodyweight moves), Air-Bike Intervals (auto-detected sprints + 80/85 rpm reference lines), and Recent Workouts with direct BLE 1 Hz HR curves (taking priority over Strava summary HR).
- **Direct Garmin / BLE Heart Rate Strap Integration:** Pair any standard GATT `0x180D` heart rate strap (Garmin HRM-Dual, HRM-Pro, HRM-Pro Plus, HRM 200/600), monitor live BPM & battery (`0x180F`), record 1 Hz HR in the background via a foreground service with ongoing live BPM notification (working concurrently alongside Hevy), auto-attach streams to synced Hevy workouts by overlapping timestamps, and inspect scrubbable lifting HR curves + 5-zone time breakdowns.
- **Direct REP Strive Air Bike Integration (BLE FTMS `0x1826`):** Pair your REP Strive Air Bike directly over Bluetooth FTMS (`0x2AD2` / `0x2AD6`) alongside your Garmin BLE HR strap (with automatic fallback to bike FTMS HR). Run Wahoo-style full-screen live rides with configurable intervals (default `8 × 20s/60s` or Free Ride), 3-2-1 audio countdown cues, live RPM (color-coded for 80/85 rpm targets), Watts, HR zones, live VPR resistance level tracking, and a 90s power/cadence sparkline — saving 1 Hz streams locally for immediate Sprint-by-Sprint Breakdown, Gemini Coach analysis, and one-tap Share to Google Health without Wahoo or Strava.
- **Google Health / Android Health Connect Integration:** Bidirectionally sync with Google Health (formerly Fitbit) via Android Health Connect — pull sleep duration & stages, resting HR, overnight HRV (RMSSD), daily steps & calories, body composition, and external activities onto your Dashboard and into Gemini Coach context, and share Training Hub workouts, air-bike rides, and 1 Hz Garmin HR curves back to Google Health with one tap.
- **Per-Ride Sprint-by-Sprint Breakdown:** Tap any ride in the Air-Bike section to inspect the second-by-second power/cadence/HR profile (with shaded sprint windows) and every individual sprint's duration, avg/min RPM, avg/peak Watts, and HR.
- **Gemini AI Coach:** Grounded directly in your synced Hevy workouts, bodyweight, routines, Strava & direct BLE air-bike history (including VPR resistance), BLE HR recovery/peak/zone data, and Health Connect sleep/RHR/HRV recovery metrics. Ask for post-workout feedback, sprint analysis, or new/updated routines.
- **Routine Review & Approve Editor:** Inspect and edit every set's weight (in lb), warmup/working type, fixed reps or rep ranges (with automatic Hevy rep-range consistency), rest timer, notes, and folder before approving to create/update directly in Hevy.
- **Local-First Security:** All API keys and Strava OAuth tokens are encrypted locally via Android Keystore (`AES-256-GCM`). No external server or MCP host required.

## First-Time Setup in the App
1. **Hevy Pro API:** Get your key at `hevy.com/settings?developer` (or Hevy app → Settings → Developer), paste into **Settings → 1. Hevy Pro API**, and tap **Save Key** & **Test Connection**.
2. **Strava Personal API:**
   - Visit `https://www.strava.com/settings/api` and create a free personal app.
   - Set **Authorization Callback Domain** to `traininghub.local`.
   - Copy your **Client ID** and **Client Secret** into **Settings → 2. Strava Personal API**, then tap **Connect Strava**.
   - After connecting, the app auto-selects your `REP Strive Airbike` gear (adjustable in Settings).
3. **Gemini API:** Paste your Google AI Studio Gemini API key into **Settings → 3. Gemini AI Coach**, optionally tap the refresh icon to pick the latest live Gemini model, and save.
4. **Garmin / BLE Heart Rate Strap (Optional):** Wear your HRM strap, open **Settings → 4. Garmin / BLE Heart Rate Strap**, tap **Scan for HR Straps** to pair & save it, optionally set your Max HR for 5-zone calculations, then use one-tap **Record HR** on the Dashboard during workouts.
5. **REP Strive Air Bike (Optional):** Pedal briefly to wake the Strive console, open **Settings → 5. REP Strive Air Bike (FTMS)**, tap **Scan for Air Bike** to pair & inspect live FTMS diagnostics (Watts, RPM, VPR resistance), then tap **Ride** on the Dashboard for live intervals or Free Ride.
6. **Google Health / Health Connect (Optional):** Open **Settings → 6. Google Health / Health Connect**, tap **Connect Health Connect** to grant read/write permissions.
7. Tap **Sync Now** on the Dashboard or Settings.

## Easy Future Tweaks
- **Add another Main Lift (e.g. Trap Bar Deadlift):** Add one entry to `TrainingConfig.MAIN_LIFTS` in `app/src/main/java/com/traininghub/app/TrainingConfig.kt`.
- **Adjust Air-Bike targets or sprint thresholds:** Edit `AIRBIKE_TARGET_RPM`, `AIRBIKE_LEVEL_UP_RPM`, or `SPRINT_*` constants in `TrainingConfig.kt`.

## Building & Releasing Signed APKs

### Automated Signed Releases (Recommended — GitHub Actions)
Release signing credentials are stored as encrypted GitHub Actions secrets (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`) on this repository, so you do **not** need `release.jks` locally to ship an update that preserves installed app data and API keys.

To ship a new signed release from any machine or Antigravity conversation:
1. Increment `versionCode` and update `versionName` in `app/build.gradle.kts` (and add a lossless Room `Migration` if changing the database schema).
2. Verify tests and compilation:
   ```bash
   ./gradlew testDebugUnitTest assembleDebug
   ```
3. Commit and push to `main`, then push a version tag (or create a GitHub Release with release notes):
   ```bash
   git tag v1.0.4
   git push origin v1.0.4
   ```
   GitHub Actions (`.github/workflows/release.yml`) automatically runs unit tests, builds and signs the APK with the production keystore (verifying the certificate SHA-256 fingerprint), and attaches `TrainingHub-v1.0.4-release.apk` directly to the GitHub Release.
4. You can also run **Actions → Build & Sign Release APK → Run workflow** manually on any branch to produce a signed pre-release APK artifact without creating a release tag.

### Local Building
- Open the project in Android Studio, or run from terminal:
  ```bash
  ./gradlew testDebugUnitTest assembleDebug
  ```
- Signed local builds (`./gradlew assembleRelease`) require `release.jks` and `keystore.properties` in the repo root (both are gitignored).

