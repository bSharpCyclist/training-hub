# Training Hub — Implementation Plan for Issues #3 & #4
## Standalone Workout Tracker (Hevy Replacement) & Hands-Free Voice Logging

> **Context:** Issues #5 (REP Strive Air Bike BLE), #6 (Garmin BLE HRM), #7 (Health Connect), and #9 (Encrypted Backup & Restore) are already complete. This plan builds directly on those foundations so Hevy, Wahoo, and Strava can be cleanly retired while preserving 100% of historical data.

> **Status: Shipped (`v1.0.9`–`v1.0.15`).** Phases 1–5 are complete and live in the app, followed by Dashboard customization & full history screens (`v1.0.14`) and new-user onboarding, Hevy CSV/API import, Tonal Equipment Pack toggle, and Health Connect HR fallback (`v1.0.15`). This document is kept as architectural reference along with deferred notes for Option B (on-device LAN MCP) and Option C (cloud-bridged MCP).

---

## 1. Locked-In Design Decisions

| Area | Decision |
|---|---|
| **Bilateral Dumbbells / Kettlebells** | Log **weight per hand** (e.g., `20 lb` per DB for curls). Display `lb / hand (×2 vol)`. Volume = `(weight × 2) × reps`. |
| **Unilateral (Single-Arm / Single-Leg)** | Log **each side as a separate set** (e.g., Set 1 `L`, Set 2 `R` on Single-Arm Rope Curl). Volume = `weight × reps` per set (no double counting). Optional auto-alternating `L`/`R` tag. |
| **Tonal Movements** | Enter the **exact weight shown on Tonal's screen** (per-arm on dual-handle moves → `× 2` volume; total on Smart Bar/Rope → `× 1`; single-arm → separate L/R sets at `× 1`). **No subscription weight modes** (Eccentric/Chains/Smart Flex omitted to keep UI clean). |
| **Bodyweight Exercises** | Two distinct exercise types: **Bodyweight** (e.g., *Pull-Up (Bodyweight)*) counts bodyweight (`BW × factor × reps`), and **Weighted Bodyweight** (e.g., *Pull-Up (Weighted)*) counts `(BW × factor + added) × reps`. Assisted counts `max(0, BW × factor - assist) × reps`. |
| **Bodyweight Factor Defaults** | Pure bodyweight defaults to `1.0` for pull-ups/chin-ups/dips, `0.65` for push-ups, and `0.0` for core/timed holds (all editable per exercise). |
| **Historical Hevy Data** | **Keep original Hevy volume untouched** (`loadBasis = LEGACY_HEVY` for existing imported sets) so historical weekly charts and KPIs remain continuous. |
| **Exercise Media** | Skip exercise images/videos for now (can be added later). Focus on fast logging, max weight / e1RM / volume stats, and live PR notifications. |
| **Previous Reference & Layered Notes** | Show **previous weights, reps, AND previous session notes** right inside the active workout, keeping **two note layers**: persistent routine/setup notes (added when building a routine or pinned on an exercise) + live session notes added mid-workout (which become "last time's note" next session). |
| **Heart Rate + Exercise Overlay** | Auto-start Garmin BLE HRM recording with the workout, hard-link the HR session to the workout, and **overlay exercise blocks + set timestamps directly on the post-workout HR curve**. |
| **LLM Integration (Selected Now)** | **Option A** (Phone Share & Import Loop for Claude / Gemini / ChatGPT subscriptions) + **Option D** (Existing In-App Gemini Coach, updated to save locally). Options B & C kept below for future reference. |
| **Voice Triggers (Issue #4)** | Build **all 3 trigger modes** (Tap-to-Talk button, Bluetooth earbud media button, and Hands-Free continuous mode) on one shared command pipeline so you can test and pick your favorite. |

---

## 2. Smart Volume & PR Engine

### Volume Formulas (`TrainingAnalyticsEngine`)

| `loadBasis` | Typical Equipment / Examples | Weight Input Hint | Set Volume Formula (lb) |
|---|---|---|---|
| `TOTAL_LOAD` | Barbell, Trap Bar (56 lb Rogue TB-3), EZ-Bar, Cable Stack, Tonal Smart Bar/Rope | `total lb` | `W × reps` |
| `PER_HAND_BILATERAL` | Bilateral Dumbbell/Kettlebell (DB Bench, DB Curl), Tonal Dual Handles | `lb / hand (×2)` | `(W × 2) × reps` |
| `UNILATERAL_SINGLE_SIDE` | Single-Arm Tonal Rope Curl, 1-Arm DB Row, Bulgarian Split Squat (logged L/R separately) | `lb (L/R set)` | `W × reps` |
| `BODYWEIGHT_ONLY` | Pull-Up (Bodyweight), Dip (Bodyweight), Push-Up | `BW` | `(BW × f) × reps` |
| `BODYWEIGHT_WEIGHTED` | Pull-Up (Weighted), Dip (Weighted) | `BW + lb` | `(BW × f + W) × reps` |
| `BODYWEIGHT_ASSISTED` | Pull-Up (Assisted) | `BW - lb` | `max(0, BW × f - W) × reps` |
| `DURATION_ONLY` / `WEIGHT_DURATION` | Plank, Dead Hang, Farmer's Carry | `sec` / `lb × sec` | `0` (tracked by duration / load×sec) |
| `LEGACY_HEVY` | Previously synced Hevy history | — | Exact existing Hevy formula (unchanged) |

*Note:* Bodyweight (`BW`) is resolved using the latest weigh-in dated on or before the workout date (merging local weigh-ins, Health Connect scale data, and historical Hevy weigh-ins).

### Personal Records (PR) & Exercise Stats
Computed per exercise template (excluding warm-up sets):
- **Heaviest Weight PR** (max logged weight for ≥ 1 rep; for dumbbells displayed naturally as e.g. `50 lb/hand`)
- **Best e1RM PR** (Epley formula for sets of 1–10 reps; uses total effective load for weighted bodyweight)
- **Best Single-Set Volume PR** (highest `volumeLb` in a single set)
- **Best Session Volume PR** (highest cumulative volume for that exercise in one workout)
- **Best Reps PR** (for pure bodyweight / reps-only exercises)
- Live PR trophy badges appear immediately when a set is checked off and are highlighted in the Finish Workout summary.

---

## 2b. Exercise Identity (Tonal vs. Gym vs. Free Weight) & Initial Database

### Clean Separate Identity Without `- Tonal` Name Hacks
Instead of cramming equipment into the title like Hevy (`"Bicep Curl - Tonal"`), each trackable movement has its **own unique template `id`** with structured fields:
- `title`: Clean movement name (e.g., `"Bicep Curl"`, `"Lat Pulldown"`, `"Bench Press"`) — duplicate titles across different equipment are allowed and intentional.
- `equipment`: First-class category (`TONAL`, `BARBELL`, `TRAP_BAR`, `EZ_BAR`, `DUMBBELL`, `KETTLEBELL`, `CABLE`, `MACHINE`, `BODYWEIGHT`, `BAND`, `OTHER`).
- `tonalAttachment`: When `equipment == TONAL`, distinguishes `HANDLES`, `SMART_BAR`, `ROPE`, `ANKLE_STRAP`, or `NONE`.
- `variantTag` *(optional)*: Extra differentiator when needed (e.g., `"Single-Arm"`, `"Rogue TB-3"`, `"Neutral Grip"`, `"Commercial Gym"`).

**Why separate records per `(movement + equipment + attachment)` work so well:**
- **Completely isolated tracking:** *Bicep Curl · Tonal (Rope)*, *Bicep Curl · Tonal (Handles)*, and *Bicep Curl · Cable* each have their own independent **Previous** column, **PRs**, **e1RM curve**, and **`loadBasis`**—so 40 lb on Tonal never collides with 40 lb on a gym cable stack.
- **Clean UI & unambiguous exports:** In the app, exercises render as **`Bicep Curl`** + a colored badge (**`Tonal · Rope`** vs. **`Cable`** vs. **`Dumbbell`**). In plain-text exports (Health Connect, AI Coach prompts), they format cleanly as `"Bicep Curl (Tonal · Rope)"` vs. `"Bicep Curl (Cable)"`.
- **1-Tap "Clone to Another Equipment":** From any exercise, duplicate it into a sibling variant (e.g., clone *Lat Pulldown · Cable* → *Lat Pulldown · Tonal (Smart Bar)*), copying muscle groups and rest timers while auto-selecting the right `loadBasis`.

### How the Initial Exercise Database Is Built (3 Tiers)
1. **Tier 1 — Preserve 100% of Existing Hevy Templates & Custom Exercises:**
   - Every exercise already in local `exercise_templates` keeps its original `id` so all past workout history stays linked without breaking.
   - A one-time smart classifier infers initial `equipment`, `tonalAttachment`, and `loadBasis` for future workouts **without** altering historical `LEGACY_HEVY` set volumes, and any imported exercise can be edited anytime.
2. **Tier 2 — Curated Bundled Starter Catalog (`app/src/main/assets/seed_exercises.json`):**
   - A focused, high-signal starter library (~130–160 staples) pre-tagged with muscles, rest timers, and `loadBasis`:
     - **Free Weights (~70):** Barbell, Trap Bar (56 lb default), EZ-Bar, Bilateral & Unilateral Dumbbells, Kettlebells.
     - **Bodyweight (~25):** Paired Bodyweight + Weighted Bodyweight staples (Pull-Up, Chin-Up, Dip, Push-Up, Inverted Row) + Core/Abs.
     - **Tonal (~45):** Handles (`PER_HAND_BILATERAL`), Smart Bar (`TOTAL_LOAD`), Rope (`TOTAL_LOAD`), and Single-Arm (`UNILATERAL_SINGLE_SIDE`).
     - **Gym Cable / Machine basics (~20):** Standard commercial-gym equivalents tracked separately from Tonal.
   - Smart de-duplication on first load skips any seed item that already matches an existing template by normalized `(title + equipment + attachment)`.
3. **Tier 3 — Fast On-the-Fly Creation:**
   - Create a custom exercise (or use **Clone to Equipment**) in seconds from the Exercise Library or mid-workout—`loadBasis` auto-fills based on equipment + attachment and can be overridden anytime.

---

## 3. Data Schema Evolution (Room v5 → v6, Lossless)

All changes in `Entities.kt` and `TrainingHubDatabase.kt` are strictly additive with a verified `MIGRATION_5_6` (plus unit tests in `DatabaseMigrationTest.kt`):

- **`exercise_templates`** (added columns with safe defaults):
  - `loadBasis: String` (`TOTAL_LOAD`, `PER_HAND_BILATERAL`, `UNILATERAL_SINGLE_SIDE`, `BODYWEIGHT_ONLY`, `BODYWEIGHT_WEIGHTED`, `BODYWEIGHT_ASSISTED`, `DURATION_ONLY`, `WEIGHT_DURATION`)
  - `bodyweightFactor: Double` (default `1.0`)
  - `implementWeightLb: Double?` (e.g., `45.0` Olympic bar, `56.0` Rogue TB-3 trap bar)
  - `tonalAttachment: String?` (`HANDLES`, `SMART_BAR`, `ROPE`, `ANKLE_STRAP`, `NONE`)
  - `variantTag: String?`
  - `secondaryMusclesJson: String` (default `"[]"`)
  - `defaultRestSeconds: Int` (default `90`)
  - `notes: String?`
  - `isArchived: Boolean` (default `false`)
  - `source: String` (`HEVY` for migrated rows, `SEED`, `LOCAL`)
- **`workouts`** (added columns):
  - `source: String` (default `"HEVY"` for existing rows; `"LOCAL"` for workouts logged in Training Hub)
  - `routineId: String?`
  - `isInProgress: Boolean` (default `false`; enables crash-proof resume)
- **`workout_sets`** (added columns):
  - `loadBasis: String` (default `"LEGACY_HEVY"` for existing rows; snapshots template `loadBasis` on new local sets)
  - `bodyweightFactor: Double` (default `1.0`)
  - `side: String?` (`"L"`, `"R"`, or `null`)
  - `completedAtEpochMs: Long?` (exact timestamp when each set is logged — powers the HR chart exercise overlay)
  - `isCompleted: Boolean` (default `true` for existing rows; `false` until checked off during live session)
- **`routines` & `routine_folders`** (added column):
  - `source: String` (default `"HEVY"` for existing rows; `"LOCAL"` for app-created/owned routines)
- **`body_measurements`** (added column):
  - `source: String` (default `"HEVY"` for existing rows; `"LOCAL"` for in-app manual entries)
- **Guardrails:**
  - `clearAllTrainingCache()` in `Daos.kt` only clears cloud-synced cache rows and **never** deletes `source = 'LOCAL'` workouts, routines, folders, exercises, body measurements, `hr_sessions`, `local_rides`, or `hc_exports`.
  - `BackupModels.kt` updated to `CURRENT_DB_SCHEMA_VERSION = 6` with backwards-compatible restore of v5 archives.

---

## 4. Multi-LLM Subscription Integration (Claude, Gemini & ChatGPT)

### Why This Differs From Hevy
1. **Consumer subscriptions vs. Developer API keys:** Paid consumer subscriptions (**Claude Pro/Max**, **ChatGPT Plus/Pro**, **Google AI Pro / Gemini**) work inside Anthropic/OpenAI/Google's *own* apps and do not expose a third-party mobile OAuth API.
2. **Local-first phone DB vs. Hevy's cloud DB:** Training Hub has no backend server—your SQLite database lives strictly on your phone.

### Option A (**Selected — Phase 2**): Phone-to-Phone "Share & Import" Loop
*Works on your phone with **Claude**, **Gemini**, and **ChatGPT** mobile apps. Zero servers, zero API keys, works anywhere.*

```mermaid
flowchart LR
    subgraph Phone["Your Android Phone"]
        TH["Training Hub\n(Local SQLite DB)"]
        AI["Claude / Gemini / ChatGPT App\n(Your Existing Subscription)"]
        REV["RoutineReviewScreen\n(Match Exercises & Save)"]
    end

    TH -- "1. Tap 'Share to AI Coach'\n(Android Share Sheet or Clipboard:\nWorkouts + PRs + HR + Recovery + JSON Schema)" --> AI
    AI -- "2. Chat normally &\nAI outputs Routine JSON" --> REV
    REV -- "3. Paste / Share back\n-> 1-tap Save to Room DB" --> TH
```

### Option D (**Selected — Already Built, Updated Phase 2**): In-App Gemini Coach
*Lives directly inside `CoachScreen.kt` via a Gemini API key (Google AI Studio offers a free tier for Gemini Flash). Updated in Phase 2 to save approved routine proposals locally without requiring Hevy.*

---

### Future Reference Options (Deferred — Not Built Yet)

#### Option B (*Future Reference*): Phone-Hosted Local MCP Server (Home Wi-Fi)
*A toggleable embedded MCP server running inside Training Hub while switched ON over home Wi-Fi, allowing desktop/CLI clients (**Claude Desktop**, **Claude Code**, **Gemini CLI**) to call live MCP tools against your phone's DB. Does not work directly with Claude/ChatGPT cloud-hosted mobile/web connectors.*

```mermaid
flowchart LR
    subgraph HomeWiFi["Your Home Wi-Fi Network (Private LAN)"]
        subgraph Laptop["Your Mac / PC"]
            CLIENT["Claude Desktop / Claude Code\n/ Gemini CLI\n(Your Existing Subscription)"]
        end
        subgraph Phone["Your Android Phone"]
            MCP["Training Hub Embedded MCP Server\nhttp://192.168.x.x:8765/mcp\n(Toggle ON/OFF + Bearer Token)"]
            DB["Room SQLite DB\n(Workouts, PRs, HR, Routines)"]
            MCP <--> DB
        end
    end

    CLIENT -- "MCP Tool Calls:\nget_recent_workouts, get_recovery,\ncreate_routine, update_routine" --> MCP
    MCP -- "Live JSON Results\n& Saved Routines" --> CLIENT
```

#### Option C (*Future Reference*): Cloud-Bridged MCP for Mobile/Web Connectors
*Only needed if you later want **Claude Mobile/Web** or **ChatGPT Mobile/Web** to invoke remote MCP tools from anywhere via a lightweight personal cloud bridge (e.g., free Cloudflare Worker or Tailscale Funnel).*

```mermaid
flowchart LR
    Phone["Training Hub\n(Phone Local DB)"]
    Cloud["Your Personal Cloud Bridge\n(e.g. Free Cloudflare Worker\nor Tailscale Funnel)"]
    LLM["Claude Mobile/Web or\nChatGPT Mobile/Web\n(Anthropic / OpenAI Cloud)"]

    Phone <-- "Sync workouts & pull\nnew AI routines (HTTPS)" --> Cloud
    LLM <-- "Remote MCP Connector\n(Public HTTPS + Auth)" --> Cloud
```

| Option | Works With | Runs On | API Key Needed? | Cloud Server Needed? | Status |
|---|---|---|---|---|---|
| **A. Share & Import Loop** | Claude, Gemini, ChatGPT (Mobile & Web) | Your Phone only | No | No | **Shipped — Phase 2 (Revisit UX / native plugins later)** |
| **D. In-App Gemini Coach** | Gemini API (in-app chat) | Direct HTTPS to Google AI | Yes (or free AI Studio tier) | No | **Shipped — Updated Phase 2** |
| **B. On-Device LAN MCP** | Claude Desktop, Claude Code, Gemini CLI | Phone (while toggled ON) + Home Wi-Fi | No | No | **Revisit — Native AI Plugin Path** |
| **C. Cloud-Bridged MCP** | Claude Mobile/Web, ChatGPT Mobile/Web | Phone + Personal Cloudflare/Tailscale | No | Yes (your own free tier) | **Revisit — Native AI Plugin Path** |

> **Phase 2 Testing Note:** Option A works end-to-end with mobile AI apps (e.g. ChatGPT), but manually copying/pasting JSON feels technical for everyday users compared to Hevy's native MCP/AI app plugins. Keep Option A + Option D for now, and revisit native plugin / MCP connectivity (Option B / Option C) after the core workout tracker (Phase 3) ships.

---

## 5. Synchronized Heart Rate + Exercise Timeline Overlay

Building directly on `HrRecordingController`, `BleRecordingService`, and `TrainingCharts`:
- **Auto-Start & Live Display:** Starting a lifting workout automatically connects/starts your saved Garmin BLE HRM strap (with a live BPM + HR zone toggle pill in the workout header).
- **Set Timestamping:** Every completed set stamps `completedAtEpochMs` (whether tapped or voice-logged).
- **Hard-Linked Finish:** Finishing the workout stops & saves the HR session with `linkedWorkoutId = workoutId`.
- **Post-Workout & Detail HR Chart Overlay:**
  - Full 1 Hz HR curve + 5-zone breakdown + peak & 1-min recovery drop.
  - **Shaded vertical exercise bands** aligned to each exercise's active window + **set completion markers** directly on the HR line.
  - **Per-exercise HR breakdown** (avg HR / peak HR per movement) shown on the summary and included in AI Coach exports.

---

## 6. Phased Delivery Roadmap

```mermaid
flowchart LR
    P1["Phase 1\nExercise DB + Smart Volume\n+ PRs + Bodyweight (DB v6)"]
    P2["Phase 2\nLocal Routines + Option A Export/Import\n+ Option D Local Save"]
    P3["Phase 3\nLive Workout Runner + Auto HR\n+ HR Exercise Overlay + History Edit"]
    P4["Phase 4\nHevy/Strava Retirement UX\n(Optional Future: MCP)"]
    P5["Phase 5 (Issue #4)\nHands-Free Voice Logging\n(3 Trigger Modes + 2-Stage Parser)"]
    P1 --> P2 --> P3 --> P4 --> P5
```

### Phase 1 — Exercise Library, Smart Volume Engine, PRs & Local Bodyweight (`Issue #3`)
- Room v5 → v6 migration (`MIGRATION_5_6`) + `DatabaseMigrationTest` verification + Backup v6 updates.
- Bundled curated starter exercise JSON (`assets/seed_exercises.json`: Free Weight, Bodyweight + Weighted Bodyweight, Tonal Handles/Bar/Rope/Single-Arm, Gym Cable/Machine) merged non-destructively with existing Hevy templates + smart classifier for existing Hevy templates.
- Full **Exercise Library** screen (search, filter chips, create/edit/archive, 1-tap **Clone to Equipment**, and per-exercise Detail view with History, e1RM trend, and PR summary).
- Smart Volume Calculator (`LEGACY_HEVY` preservation + new `loadBasis` rules) + PR Engine + unit tests.
- Local bodyweight quick-entry (in addition to Health Connect scale sync) + local data guardrails.

### Phase 2 — Local-First Routines & Multi-LLM Subscription Workflow (`Issue #3`)
- Local-first CRUD for Routines & Folders (create, edit, duplicate, delete, reorder, supersets) without requiring a Hevy API key.
- **Option A:** 1-tap **Share to AI Coach** (formatted training/recovery/exercise context + JSON schema via Share Sheet or Clipboard for Claude / Gemini / ChatGPT) + **Import Routine** (Clipboard paste or Android Share-into-app → automatic exercise matching → `RoutineReviewScreen`).
- **Option D:** Update in-app Gemini Coach to propose & save local routines (optional Hevy push toggle during transition).

### Phase 3 — Live Active Workout Runner, Auto-HR & Exercise Overlay (`Issue #3`)
- **`ActiveWorkoutController`** backed by a typed **`WorkoutCommand` bus + Undo stack** (designed from day one for Phase 5 voice commands) and crash-proof Room auto-checkpointing (`isInProgress = true`).
- Start from any Routine or Blank Workout; persistent bottom mini-bar in `MainActivity`.
- Fast gym-friendly set logging:
  - **Previous Session Context:** Side-by-side **Previous** column (exact weight × reps from last time) alongside **Target**, plus **"Last time's note"** callout.
  - **Two-Layer Notes:** Persistent **Routine / Setup Notes** + editable **Live Workout Note** per exercise and session.
  - Clear `loadBasis` hints (`lb / hand`, `L/R`, `BW + lb`), `W`/`N`/`F`/`D` set types, RPE selector, mid-workout add/swap/reorder exercises, and live PR badges.
- Auto-starting rest timer with +/-15s/skip controls, chime/vibration, and extended `BleRecordingService` foreground notification.
- **Auto-linked Garmin BLE HRM** + **Post-Workout Summary** with **HR + Exercise Timeline Overlay Chart**, optional "Update routine with today's changes," and Health Connect export.
- Edit/delete logged workouts + user-configurable Main Lifts on Dashboard.

### Phase 4 — Legacy Sync Retirement Polish (`Issue #3`)
- Move Hevy & Strava into a collapsible **"Legacy Import / Sync"** section in Settings so both can be disconnected cleanly while preserving 100% of historical data.
- *(Future reference: Option B on-device LAN MCP server / Option C cloud bridge can be added here or as a follow-up issue if desired.)*

### Phase 5 — Hands-Free Voice Set Logging (`Issue #4`)
- Shared `VoiceSessionController` + `VoiceCommandParser` dispatching typed `WorkoutCommand`s into `ActiveWorkoutController` with one-tap/voice **Undo**:
  1. **Fast Offline Local Parser (0 ms):** Understands active exercise context & `loadBasis` (*"215 for 6"*, *"20 each hand for 12"*, *"left 25 for 10"*, *"same weight, 8 reps, RPE 8"*, *"done"*, *"rest 90 seconds"*, *"undo"*).
  2. **Optional Gemini Flash Fallback:** For complex/natural utterances when an API key is configured.
- **All 3 Trigger Modes** (selectable in Settings / active workout sheet):
  1. **Tap-to-Talk Mic Button**
  2. **Bluetooth Earbud / Media-Button Trigger** (`MediaSession`)
  3. **Hands-Free Continuous / Wake-Word Mode** (auto-paused during TTS readback)
- Concise TTS / chime confirmation + floating Undo toast.
