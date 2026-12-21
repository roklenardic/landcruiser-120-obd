# Android Auto Dashboard Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add an Android Auto car screen to LC120 Diag that draws the agreed "Cluster" dashboard (boost and RPM dials, coolant / intake air / battery / rail bars) with smooth live updates, plus a Details list screen.

**Architecture:** The app declares the Android Auto navigation category so it gets a drawing surface. A pure-Kotlin `DashboardModel` turns the existing `Session` readings into six gauge states (value, scale fraction, warning level, stale flag); a `DashboardRenderer` draws them on the car surface at ~30 fps with eased needles. `Session` gains poll plans (fast/slow/rare values), connection origin (phone or car), a remembered last dongle, and a foreground service keeps the link alive.

**Tech Stack:** Kotlin, Android Car App Library `androidx.car.app:app:1.7.0`, Android `Canvas` on the car `Surface`, coroutines, JUnit 4. Existing: AGP 9.5.3, Kotlin 2.5.0, compileSdk 37.2, minSdk 31.

**Spec:** `docs/superpowers/specs/2026-12-12-android-auto-dashboard-design.md`

## Global Constraints

- Dashboard values, units and scales (verbatim from spec): Boost bar overpressure (MAP − barometric) ÷ 100, negative shown as 0.0, scale 0–1.5; RPM 0–4500; Coolant °C 40–120, amber ≥105, red ≥110; Intake air °C 0–80, amber ≥60; Battery V 11–15.5, amber <12.5 or >15.0; Rail pressure MPa 0–160. Boost, RPM and rail have no warning colours.
- A value not updated for more than 3 s is shown grey; a missing value shows "—".
- Always dark theme on the car screen.
- The app never starts navigation (no `NavigationManager.navigationStarted()`), so Maps guidance is not ended.
- The app stays read-only toward the ECU; no new command may bypass `Session.blockedReason`.
- Numbers on the car screen use `Locale.US` formatting (decimal point, as in the mockup).
- Rail (`2123`) and intake air (`210F`) are `verified = false` until checked on the truck.
- The project is not a git repository: "Checkpoint" steps run the full test suite instead of committing.
- Test command: `cd /home/rok/code/lc120-obd && ANDROID_HOME=~/Android/Sdk ./gradlew testDebugUnitTest`.

## Review Focus

1. **Car Connect with no remembered dongle or no Bluetooth permission:** status text says "Connect once from the phone first" and nothing crashes. Test in Task 2 (`connectLastWithoutStoredDevice`).
2. **Dongle unplugged mid-drive:** link goes to Failed, all gauges turn grey/"—" within 3 s, Connect is offered again. Test in Task 1 (`staleAfterThreeSeconds`) and manual check in Task 6.
3. **Phone switches to Live/Raw while the car shows the dashboard:** dashboard values not in the phone's poll set go grey instead of freezing. Test in Task 1 (`staleAfterThreeSeconds`) covers the model side.
4. **Rail pressure answers NO DATA on this truck:** rail bar shows "—" permanently, the other gauges keep updating. Test in Task 1 (`missingValueShowsDash`).
5. **Unknown head unit resolution (800×480 up to 1920×720) and Android Auto's side bar:** every element is inside the visible area. Test in Task 4 (`layoutFitsCommonSizes`).

---

### Task 1: New PIDs and the dashboard model

**Files:**
- Modify: `app/src/main/java/dev/lc120/diag/toyota/Pids.kt`
- Create: `app/src/main/java/dev/lc120/diag/dashboard/Dashboard.kt`
- Test: `app/src/test/java/dev/lc120/diag/DashboardModelTest.kt`, extend `PidsTest.kt`

**Interfaces:**
- Consumes: `Reading(pid, value: Double?, raw: String, timeMs: Long)` from `session/Session.kt`; existing `Pids`.
- Produces:
  - `Pids.INTAKE_AIR` = `Pid(0x0F, "Intake air", "°C", verified = false) { it[0] - 40.0 }`
  - `Pids.RAIL` = `Pid(0x23, "Rail pressure", "MPa", verified = false, decimals = 1) { (it[0] * 256 + it[1]) / 100.0 }` (standard PID 23: (256A+B)×10 kPa)
  - `Pids.HUNT: List<Pid>` for ids `AD B6 B7 B8 B9 BA C2 DE E2 E3 E4 F1`, name `"21xx (unknown)"`, unit `""`, no decoder
  - `Pids.LIVE` gains `INTAKE_AIR` and `RAIL` (after `COOLANT`); `Pids.RAW` = current RAW + `HUNT`
  - `enum class Severity { NORMAL, WARN, ALARM }`
  - `data class Gauge(val label: String, val unit: String, val value: Double?, val text: String, val fraction: Float, val severity: Severity, val stale: Boolean)`
  - `data class Dashboard(val boost: Gauge, val rpm: Gauge, val coolant: Gauge, val intake: Gauge, val battery: Gauge, val rail: Gauge)`
  - `object DashboardModel { const val STALE_MS = 3_000L; fun boostBar(mapKpa: Double, baroKpa: Double): Double; fun build(readings: Map<Int, Reading>, nowMs: Long): Dashboard }`

- [ ] **Step 1: Write the failing tests**

In `PidsTest`: `intakeAir` decodes `"7E8 03 61 0F 47"` to 31.0; `railPressure` decodes `"7E8 04 61 23 23 F0"` to 91.84 (±0.01).

`DashboardModelTest` (helper `r(pid, value, ageMs)` builds a `Reading` with `timeMs = NOW - ageMs`, `NOW = 1_000_000L`):
- `boostIsMapMinusBaroInBar`: MAP 190, baro 98 → `boost.value == 0.92`, `text == "0.9"`, `fraction ≈ 0.92/1.5`
- `negativeBoostShowsZero`: MAP 96, baro 98 → `value == 0.0`, `text == "0.0"`
- `boostNeedsBaro`: MAP 150, no baro → `boost.value == null`, `text == "—"`
- `boostIgnoresOldBaro`: baro reading 60 s old, MAP fresh → boost not stale
- `coolantSeverity`: 104 → NORMAL, 105 → WARN, 110 → ALARM; `text == "105"`
- `intakeSeverity`: 59 → NORMAL, 60 → WARN
- `batterySeverity`: 12.4 → WARN, 14.1 → NORMAL (`text == "14.1"`), 15.1 → WARN
- `fractionIsClamped`: RPM 5000 → `fraction == 1f`; coolant 20 → `fraction == 0f`
- `staleAfterThreeSeconds`: RPM aged 3001 ms → `stale == true`; aged 2999 ms → `false`
- `missingValueShowsDash`: empty map → every gauge `value == null`, `text == "—"`, `stale == true`
- `railInMpa`: rail 91.84 → `text == "92"`, unit `"MPa"`

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests 'dev.lc120.diag.DashboardModelTest' --tests 'dev.lc120.diag.PidsTest'`
Expected: FAIL (unresolved references `DashboardModel`, `Pids.INTAKE_AIR`, `Pids.RAIL`).

- [ ] **Step 3: Implement the PIDs and `DashboardModel.build`**

Scales and thresholds from Global Constraints. Text formats (`Locale.US`): boost `%.1f`, rpm `%.0f`, coolant `%.0f`, intake `%.0f`, battery `%.1f`, rail `%.0f`. Boost is stale when the MAP reading is older than `STALE_MS`; the barometric reading only has to exist.

- [ ] **Step 4: Run tests to verify they pass**

Same command. Expected: PASS.

- [ ] **Step 5: Checkpoint** — run the full test suite; all tests pass.

---

### Task 2: Poll plans, connection origin and the remembered dongle

**Files:**
- Create: `app/src/main/java/dev/lc120/diag/session/PollPlan.kt`, `app/src/main/java/dev/lc120/diag/session/LastDevice.kt`
- Modify: `app/src/main/java/dev/lc120/diag/session/Session.kt`, `app/src/main/java/dev/lc120/diag/DiagApp.kt`, `app/src/main/java/dev/lc120/diag/ui/DiagScreen.kt`
- Test: `app/src/test/java/dev/lc120/diag/PollPlanTest.kt`, `app/src/test/java/dev/lc120/diag/SessionConnectTest.kt`

**Interfaces:**
- Consumes: `Pids` from Task 1.
- Produces:
  - `enum class PollMode { OFF, LIVE, RAW, DASH, DETAILS }`
  - `class PollPlan(val fast: List<Pid>, val slow: List<Pid>, val rare: List<Pid>, val rareEvery: Int) { fun cycle(n: Int): List<Pid> }` — returns `fast + slow[n % slow.size] (if slow not empty) + rare (if n % rareEvery == 0)`
  - `object PollPlans { val DASH: PollPlan; val DETAILS: PollPlan; fun forMode(mode: PollMode): PollPlan? }`
    - DASH: fast `[RPM, MAP]`, slow `[COOLANT, INTAKE_AIR, VOLTAGE, RAIL]`, rare `[BARO]`, rareEvery 20
    - DETAILS: fast `[RPM, MAP]`, slow = `Pids.LIVE` without RPM, MAP, BARO; rare `[BARO]`, rareEvery 20
    - LIVE: fast `Pids.LIVE`, no slow/rare; RAW: fast `Pids.RAW`; OFF: `null`
  - `enum class Origin { PHONE, CAR }`
  - `interface LastDeviceStore { var address: String? }`; `class PrefsLastDeviceStore(context: Context) : LastDeviceStore` (SharedPreferences `"link"`, key `"last_address"`)
  - `Session(scope, logDir, lastDevice: LastDeviceStore)`; `fun connect(adapter: BluetoothAdapter, device: BluetoothDevice, origin: Origin = Origin.PHONE)`; `fun connectLast(adapter: BluetoothAdapter?): Boolean`; `val origin: StateFlow<Origin?>`; `fun onCarSessionEnded()`; `startPolling(mode)` loops `plan.cycle(n++)`
- Behaviour: on Ready, store `device.address` in `lastDevice`; if origin is CAR, call `startPolling(PollMode.DASH)`. `connectLast` returns false and sets `LinkState.Failed("Connect once from the phone first")` when no address is stored, the address is not among `adapter.bondedDevices`, or `BLUETOOTH_CONNECT` is missing (`SecurityException`). `disconnect()` also cancels an in-progress connect job. `onCarSessionEnded()` disconnects only when origin is CAR.

- [ ] **Step 1: Write the failing tests**

`PollPlanTest`:
- `dashFastEveryCycle`: for n in 0..39, `PollPlans.DASH.cycle(n)` contains RPM and MAP
- `dashSlowRotates`: the slow PID of cycles 0..3 is COOLANT, INTAKE_AIR, VOLTAGE, RAIL in that order
- `baroOnFirstCycleThenRare`: BARO in cycle 0 and 20, not in 1..19
- `liveAndRawAreFlat`: `forMode(LIVE)!!.cycle(5) == Pids.LIVE`; `forMode(OFF) == null`
- `detailsCoversAllLive`: union of cycles 0..19 of DETAILS contains every `Pids.LIVE` id

`SessionConnectTest` (fake `LastDeviceStore` with `address = null`, `Session(CoroutineScope(Dispatchers.Unconfined), tmpDir, fake)`):
- `connectLastWithoutStoredDevice`: `connectLast(null)` returns false and `link.value == LinkState.Failed("Connect once from the phone first")`
- `connectLastWithoutAdapter`: store has an address, `connectLast(null)` returns false with the same Failed state

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests 'dev.lc120.diag.PollPlanTest' --tests 'dev.lc120.diag.SessionConnectTest'`
Expected: FAIL (unresolved `PollPlans`, `LastDeviceStore`).

- [ ] **Step 3: Implement `PollPlan`, `LastDevice`, and the `Session` changes**

`DiagApp` passes `PrefsLastDeviceStore(this)`. The phone's Live tab shows the dashboard PIDs while mode is DASH or DETAILS (use `Pids.LIVE` list for display) and shows which mode is active, e.g. "Polling for car screen".

- [ ] **Step 4: Run tests to verify they pass** — same command; PASS. Then the full suite; PASS.

- [ ] **Step 5: Checkpoint** — `./gradlew assembleDebug` succeeds.

---

### Task 3: Foreground service for the link

**Files:**
- Create: `app/src/main/java/dev/lc120/diag/session/LinkService.kt`
- Modify: `app/src/main/AndroidManifest.xml`, `app/src/main/java/dev/lc120/diag/DiagApp.kt`, `app/src/main/java/dev/lc120/diag/MainActivity.kt`

**Interfaces:**
- Consumes: `Session.link: StateFlow<LinkState>`, `Session.disconnect()`.
- Produces: `class LinkService : Service` (type `connectedDevice`), started with `startForegroundService` when link becomes Busy or Ready, stops itself when it becomes Disconnected or Failed. Notification channel `"link"`, text = status line, one action "Disconnect" (intent action `dev.lc120.diag.DISCONNECT`).
- Manifest: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE`, `POST_NOTIFICATIONS`; `<service android:name=".session.LinkService" android:foregroundServiceType="connectedDevice" android:exported="false"/>`. `MainActivity` also requests `POST_NOTIFICATIONS`.

- [ ] **Step 1: Implement `LinkService` and the observer in `DiagApp`** (collect `session.link` in the app scope; start/stop the service on transitions).

- [ ] **Step 2: Verify on the phone**

Run: `./gradlew assembleDebug && adb install -r app/build/outputs/apk/debug/app-debug.apk`, connect to any paired device from the Connect tab (it may fail; Busy is enough), then `adb shell dumpsys activity services dev.lc120.diag | grep -E 'LinkService|isForeground'`.
Expected: `LinkService` listed with `isForeground=true` while connecting; gone after Disconnect/Failed.

- [ ] **Step 3: Checkpoint** — full test suite passes.

---

### Task 4: Gauge drawing (layout, smoothing, renderer)

**Files:**
- Create: `app/src/main/java/dev/lc120/diag/dashboard/DashboardLayout.kt`, `app/src/main/java/dev/lc120/diag/dashboard/Smoother.kt`, `app/src/main/java/dev/lc120/diag/dashboard/DashboardRenderer.kt`
- Test: `app/src/test/java/dev/lc120/diag/DashboardLayoutTest.kt`, `app/src/test/java/dev/lc120/diag/SmootherTest.kt`

**Interfaces:**
- Consumes: `Dashboard`, `Gauge`, `Severity` (Task 1).
- Produces:
  - `data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float)` (no Android types, so it is unit-testable)
  - `data class Dial(val cx: Float, val cy: Float, val radius: Float)`
  - `data class Layout(val status: Box, val boost: Dial, val rpm: Dial, val bars: List<Box>)` — `bars` in order coolant, battery, intake, rail (left column coolant/intake, right column battery/rail, as in mockup A)
  - `object DashboardLayout { fun compute(area: Box): Layout }`
  - `class Smoother(private val tauMs: Double = 150.0) { fun step(current: Double, target: Double, dtMs: Double): Double }` — exponential: `target + (current - target) * exp(-dtMs / tauMs)`
  - `class DashboardRenderer { fun draw(canvas: Canvas, area: Box, dash: Dashboard, shown: Map<String, Double>, status: String, statusColor: Int) }` — `shown` holds the smoothed values per gauge label; dials draw a 270° arc (start 135°), value arc and centre text; bars draw track, fill and label/value text. Colours: background `#0D1117`, track `#30363D`, boost/rail `#58A6FF`, RPM `#C9D1D9`, NORMAL `#3FB950`, WARN `#D29922`, ALARM `#F85149`, stale `#6E7681`, text `#FFFFFF` / `#8B949E`.

- [ ] **Step 1: Write the failing tests**

`DashboardLayoutTest`:
- `layoutFitsCommonSizes`: for areas `Box(0,0,800,480)`, `Box(0,0,1280,720)`, `Box(0,0,1920,720)` and an offset area `Box(96,0,1280,720)` (side bar), every dial's bounding square and every bar box lies inside the area; `status` lies inside the area.
- `dialsDoNotOverlap`: `distance(boost, rpm) >= boost.radius + rpm.radius`.
- `dialsAreLarge`: `boost.radius >= 0.25f * areaHeight` for 800×480.

`SmootherTest`:
- `oneTimeConstant`: `step(0.0, 100.0, 150.0)` ≈ 63.2 (±0.1)
- `zeroDtKeepsCurrent`: `step(40.0, 100.0, 0.0) == 40.0`
- `longDtReachesTarget`: `step(0.0, 100.0, 5_000.0)` ≈ 100.0 (±0.01)

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests 'dev.lc120.diag.DashboardLayoutTest' --tests 'dev.lc120.diag.SmootherTest'`
Expected: FAIL (unresolved references).

- [ ] **Step 3: Implement `DashboardLayout`, `Smoother`, `DashboardRenderer`**

Layout proportions from mockup A: status strip = top 10 % of the area; dials in the upper 62 %, centred at 30 % and 70 % of the width; bars in the lower 28 %, two columns with 5 % side margins. Clamp radius to fit both height and half-width.

- [ ] **Step 4: Run tests to verify they pass** — same command; PASS.

- [ ] **Step 5: Checkpoint** — full suite passes, `assembleDebug` succeeds.

---

### Task 5: Car app service and the dashboard screen

**Files:**
- Modify: `app/build.gradle.kts` (add `implementation("androidx.car.app:app:1.7.0")`), `app/src/main/AndroidManifest.xml`
- Create: `app/src/main/res/xml/automotive_app_desc.xml`, `app/src/main/java/dev/lc120/diag/car/DiagCarAppService.kt`, `app/src/main/java/dev/lc120/diag/car/DiagCarSession.kt`, `app/src/main/java/dev/lc120/diag/car/DashboardScreen.kt`

**Interfaces:**
- Consumes: `Session` (`link`, `readings`, `connectLast`, `disconnect`, `mark`, `startPolling`, `onCarSessionEnded`), `DashboardModel.build`, `DashboardLayout`, `DashboardRenderer`, `Smoother`.
- Produces: `DiagCarAppService : CarAppService` (`createHostValidator()` = `HostValidator.ALLOW_ALL_HOSTS_VALIDATOR`, sideloaded personal app); `DiagCarSession : Session` (car library class; alias the import) whose `onCreateScreen` returns `DashboardScreen` and whose lifecycle `ON_DESTROY` calls `session.onCarSessionEnded()`; `DashboardScreen(carContext, session) : Screen`.
- Manifest: permissions `androidx.car.app.NAVIGATION_TEMPLATES`, `androidx.car.app.ACCESS_SURFACE`; service `.car.DiagCarAppService` exported, intent-filter action `androidx.car.app.CarAppService` + category `androidx.car.app.category.NAVIGATION`; application meta-data `com.google.android.gms.car.application` → `@xml/automotive_app_desc` (`<automotiveApp><uses name="template"/></automotiveApp>`) and `androidx.car.app.minCarApiLevel` = `1`.
- `DashboardScreen` behaviour:
  - `onGetTemplate()` returns a `NavigationTemplate` with an `ActionStrip`: "Connect" (calls `connectLast`) or "Disconnect" depending on `link`, "Mark" (`session.mark("mark")`), "Details" (pushes `DetailsScreen`, Task 6). It calls `invalidate()` only when the link state changes.
  - Registers a `SurfaceCallback` via `carContext.getCarService(AppManager::class.java).setSurfaceCallback(...)`; uses `onVisibleAreaChanged` for the drawing `Box`.
  - While the surface exists and the screen is STARTED, a coroutine on `lifecycleScope` draws every 33 ms: build `Dashboard` from `session.readings.value`, advance one `Smoother` per gauge, `lockHardwareCanvas` → `renderer.draw` → `unlockCanvasAndPost`.
  - `ON_START`: if link is Ready, `session.startPolling(PollMode.DASH)`.
  - Status text: Connected / Connecting… / Not connected / `Failed.reason`.
  - Never calls `NavigationManager.navigationStarted()`.

- [ ] **Step 1: Implement manifest, service, session and `DashboardScreen`**

- [ ] **Step 2: Build** — `./gradlew assembleDebug`; succeeds, full test suite passes.

- [ ] **Step 3: Install the Desktop Head Unit**

Run: `~/Android/Sdk/cmdline-tools/latest/bin/sdkmanager "extras;google;auto"`
Expected: `~/Android/Sdk/extras/google/auto/desktop-head-unit` exists.

- [ ] **Step 4: Verify in the DHU** (needs the user once on the phone: Android Auto settings → tap version 10× → developer settings → "Unknown sources" on → menu "Start head unit server")

Run: `adb install -r app/build/outputs/apk/debug/app-debug.apk && adb forward tcp:5277 tcp:5277 && ~/Android/Sdk/extras/google/auto/desktop-head-unit`
Expected: "LC120 Diag" appears in the DHU launcher; opening it shows the dark dashboard with grey "—" gauges and "Not connected"; Mark and Details buttons are visible; no crash in `adb logcat --pid=$(adb shell pidof dev.lc120.diag)`.

- [ ] **Step 5: Checkpoint** — in the DHU console, `screenshot captures/dhu-dashboard.png`; the image shows layout A in dark colours.

---

### Task 6: Details screen, docs and in-truck check

**Files:**
- Create: `app/src/main/java/dev/lc120/diag/car/DetailsScreen.kt`
- Modify: `README.md`, `FINDINGS.md`

**Interfaces:**
- Consumes: `Session.readings`, `Session.startPolling`, `PollMode.DETAILS`/`DASH`, `Pids.LIVE`, `format`.
- Produces: `DetailsScreen(carContext, session) : Screen` — `ListTemplate` with header "Details" and back action; one `Row` per `Pids.LIVE` entry: title = name (+ " ❓" if unverified), text = `"<value> <unit>   raw <bytes>"` or `"—"`. Calls `invalidate()` at most once per second while STARTED. `ON_START` → `startPolling(DETAILS)`; `ON_STOP` → `startPolling(DASH)` if link is Ready.

- [ ] **Step 1: Implement `DetailsScreen`** and wire the "Details" action from Task 5.

- [ ] **Step 2: Verify in the DHU** — Details opens, lists all live values with "—", back returns to the dashboard; no crash.

- [ ] **Step 3: Update docs** — README: "Android Auto" section (unknown sources, DHU commands from Task 5, how Connect/Mark/Details behave, that the app shows up as a navigation app). FINDINGS: add `210F` and `2123` as unverified with their formulas, and the hunt list.

- [ ] **Step 4: In-truck check (with the user)** — phone connected by USB to Pioneer, dongle in. Expected: Connect on the car screen reaches "Connected" without touching the phone; dials move smoothly with revs; coolant rises as the engine warms; unplugging the dongle turns gauges grey within 3 s and shows the failure; ignition off ends the car session and (car origin) disconnects. Pull the session log (`adb shell run-as dev.lc120.diag ls files/logs`) and check `2123` / `210F` replies against plausibility (rail ≈ 25–40 MPa at idle; intake ≈ ambient).

- [ ] **Step 5: Checkpoint** — full test suite passes; `assembleDebug` succeeds.
