# Training Hub (Native Android)

Personal native Android app (**Kotlin + Jetpack Compose + Room SQLite**) combining **Hevy Pro**, **Strava**, and **Gemini AI Coach** into a single local-first training hub.

## Features
- **Unified Training Dashboard:** 28-day KPIs, barbell Main Lift e1RM chart & Best/Latest table, Monday-start Weekly Sessions & Hevy-exact Total Volume (warm-ups + historical Hevy bodyweight on weighted/assisted bodyweight moves), Air-Bike Intervals (auto-detected sprints + 80/85 rpm reference lines), and Recent Workouts with Strava Avg/Max HR.
- **Per-Ride Sprint-by-Sprint Breakdown:** Tap any ride in the Air-Bike section to inspect the second-by-second power/cadence/HR profile (with shaded sprint windows) and every individual sprint's duration, avg/min RPM, avg/peak Watts, and HR.
- **Gemini AI Coach:** Grounded directly in your synced Hevy workouts, bodyweight, routines, and Strava air-bike history. Ask for post-workout feedback, sprint analysis, or new/updated routines.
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
4. Tap **Sync Now** on the Dashboard or Settings.

## Easy Future Tweaks
- **Add another Main Lift (e.g. Trap Bar Deadlift):** Add one entry to `TrainingConfig.MAIN_LIFTS` in `app/src/main/java/com/traininghub/app/TrainingConfig.kt`.
- **Adjust Air-Bike targets or sprint thresholds:** Edit `AIRBIKE_TARGET_RPM`, `AIRBIKE_LEVEL_UP_RPM`, or `SPRINT_*` constants in `TrainingConfig.kt`.

## Building & Signing
- Open `/home/antigravity/TrainingHub` in Android Studio, or run from terminal:
  ```bash
  ./gradlew testDebugUnitTest assembleRelease
  ```
- Signed APK output: `app/build/outputs/apk/release/app-release.apk` (also copied to `TrainingHub-v1.0.0-release.apk`).
- **Keep `release.jks` and `keystore.properties` backed up safely outside git**—reusing the same signing key lets future updates install cleanly over earlier builds and lets you register with Google's free Limited Distribution account or Google Play Internal Testing anytime.
