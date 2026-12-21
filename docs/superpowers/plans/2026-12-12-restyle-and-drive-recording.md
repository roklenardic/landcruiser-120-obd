# AdvTracker Restyle and Drive Recording Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Restyle the phone app (direction B) and the car dashboard (direction A) in the AdvTracker dark design system, and record selected values over a whole drive to a shareable CSV.

**Architecture:**
- A `Tokens` object holds the design-system colours; both Compose and the car Canvas read it.
- `Session` gains three things: `extraPids`, which are merged into every poll plan; `keepAlive`, which makes it reconnect after a lost link; and a user-disconnect callback.
- A new `Recorder` in app scope samples `session.readings` every 500 ms into a CSV. It owns the recording lifecycle and end reasons, and lists past drives.
- The phone UI is rebuilt as Drive · Record · Lab tabs.

**Tech Stack:** Kotlin, Jetpack Compose (Material 3), Car App Library 1.7.0, JUnit 4, AGP 9.5.3. No new libraries; FileProvider comes from androidx.core, which is already on the classpath.

**Spec:** `docs/superpowers/specs/2026-12-12-restyle-and-drive-recording-design.md` (approved 2026-12-12). It builds on `docs/superpowers/specs/2026-12-12-android-auto-dashboard-design.md`.

## Global Constraints

- **Read-only towards the ECU:** only mode 21 reads and AT setup commands. Never clear codes.
- **Formatting:** all numbers use `Locale.US`. A reading older than `DashboardModel.STALE_MS = 3000` ms counts as missing.
- **Car screen:** Car App Library 1.7.0, and the action strip holds at most 4 actions.
- **Colours** are exactly the spec's token table. Normal is never drawn in a status colour, and a warning is never drawn in brand orange alone (⚠ prefix plus the warning colour).
- **Fonts:** Montserrat (titles), Inter (text), JetBrains Mono (numbers). They are bundled in `res/font` as static Regular and Bold TTFs.
- **Recording files:** `files/recordings/drive-YYYYMMDD-HHMMSS.csv`. One row every 500 ms. Flushed at least every 5 s.
- **End reasons, exact copy:**
  - "Stopped by you"
  - "Disconnected by you"
  - "Car disconnected"
  - "No dongle for 10 min"
  - "Storage error"
  - "Interrupted", for a file with no end record.
- **Reconnect:** retry every 5 s while recording, and give up after 10 min without a Ready link.
- **No git:** each task records its result in the ledger in place of a commit.
- **Test command:** `ANDROID_HOME=~/Android/Sdk ./gradlew --console=plain testDebugUnitTest`.

## Review Focus

1. **App killed mid-drive** (a crash or a swipe-away): the CSV stays valid up to the last flush, and the drive is listed as "Interrupted". Pinned by `DriveStoreTest.csvWithoutMetaIsInterrupted` (Task 4).
2. **Dongle drops while the car Details screen is open:** after the reconnect, polling resumes in DETAILS mode with the recorded extras. Pinned by `SessionKeepAliveTest.reconnectRestoresPollMode` (Task 2).
3. **User presses Disconnect during the 5 s retry wait:** no further connect attempts are made, and the recording ends with "Disconnected by you". Pinned by `SessionKeepAliveTest.disconnectStopsRetries` (Task 2) and `RecorderTest.userDisconnectEndsRecording` (Task 4).
4. **Selection changed while recording:** the columns stay fixed for the running file, and the change applies to the next recording. Pinned by `RecorderTest.selectionChangeDoesNotAlterRunningFile` (Task 4).
5. **Raw block with fresh bytes but no decoded value:** it is written as quoted bytes, not as an empty cell. Pinned by `CsvFormatTest.rawPidWritesQuotedBytes` (Task 3).

---

### Task 1: Design tokens, fonts, and the car dashboard in direction A

**Files:**
- Create: `app/src/main/java/dev/lc120/diag/theme/Tokens.kt`
- Create: `app/src/main/java/dev/lc120/diag/car/CarPalette.kt`
- Create: `app/src/main/res/font/montserrat_bold.ttf`, `inter_regular.ttf`, `inter_bold.ttf`, `jetbrains_mono_regular.ttf`, `jetbrains_mono_bold.ttf`, plus `app/src/main/assets/licenses/OFL-*.txt`
- Modify: `dashboard/DashboardRenderer.kt` (colours, fonts, ⚠ labels, an optional REC chip), `car/DashboardScreen.kt` (`statusLine` takes its colours from `CarPalette`), `car/CarText.kt` (`gaugeLabel`, `elapsed`)
- Test: `app/src/test/java/dev/lc120/diag/CarPaletteTest.kt`, plus additions to `CarTextTest.kt`

**Interfaces:**
- Produces:
  - `object Tokens`: `Int` ARGB constants named after the spec table:
    - `SURFACE=0xFF0F1F2A`, `INSET=0xFF020A11`, `RAISED=0xFF1A2B36`, `HAIRLINE=0xFF213039`
    - `TEXT=0xFFF7F8FA`, `MUTED=0xFFAEB9C0`, `SUBTLE=0xFF818E97`
    - `ORANGE=0xFFFF6B00`, `ORANGE_TEXT=0xFFFF9F5F`, `REC_BG=0xFF4D1E04`
    - `ONLINE=0xFF009351`, `ONLINE_FG=0xFF98E2B1`
    - `WARN=0xFFF19856`, `WARN_BG=0xFF4D2809`, `WARN_FG=0xFFFFCCA2`
    - `CRIT=0xFFE6495A`, `CRIT_BG=0xFF4B1D1D`, `CRIT_FG=0xFFFCC0BC`
    - (all `.toInt()`)
  - `object CarPalette`:
    - `fill(severity: Severity, stale: Boolean): Int?`: null when stale; ORANGE / WARN / CRIT otherwise.
    - `valueText(severity: Severity, stale: Boolean): Int`: SUBTLE when stale; TEXT / WARN_FG / CRIT_FG otherwise.
    - `status(link: LinkState): Int`: Ready→ONLINE_FG, Busy→MUTED, Failed→CRIT_FG, Disconnected→SUBTLE.
  - `CarText.gaugeLabel(label: String, severity: Severity): String`: upper-cases the label and adds a `"⚠ "` prefix on WARN/ALARM.
  - `CarText.elapsed(ms: Long): String`: `"mm:ss"` under one hour, `"h:mm:ss"` from one hour.
  - `DashboardRenderer.draw(canvas, area, dash, shown, status, statusColor, rec: String? = null)`: when `rec` is non-null, draws the chip right of the status text.

- [ ] **Step 1: Write the failing tests**

```kotlin
class CarPaletteTest {
    @Test fun normalIsOrange() = assertEquals(Tokens.ORANGE, CarPalette.fill(Severity.NORMAL, false))
    @Test fun warnIsAmber() = assertEquals(Tokens.WARN, CarPalette.fill(Severity.WARN, false))
    @Test fun alarmIsCoral() = assertEquals(Tokens.CRIT, CarPalette.fill(Severity.ALARM, false))
    @Test fun staleHasNoFill() = assertNull(CarPalette.fill(Severity.ALARM, true))
    @Test fun warnValueTextUsesForeground() = assertEquals(Tokens.WARN_FG, CarPalette.valueText(Severity.WARN, false))
    @Test fun statusColours() {
        assertEquals(Tokens.ONLINE_FG, CarPalette.status(LinkState.Ready("x")))
        assertEquals(Tokens.CRIT_FG, CarPalette.status(LinkState.Failed("x")))
    }
}
// CarTextTest additions
@Test fun gaugeLabelWarns() {
    assertEquals("COOLANT", CarText.gaugeLabel("Coolant", Severity.NORMAL))
    assertEquals("⚠ INTAKE AIR", CarText.gaugeLabel("Intake air", Severity.WARN))
}
@Test fun elapsedFormats() {
    assertEquals("00:07", CarText.elapsed(7_400))
    assertEquals("12:04", CarText.elapsed(724_000))
    assertEquals("1:02:03", CarText.elapsed(3_723_000))
}
```

- [ ] **Step 2: Run the tests to verify they fail.** Run the test command. Expected: compile failure, "Unresolved reference 'Tokens'".
- [ ] **Step 3: Implement `Tokens`, `CarPalette` and the `CarText` additions.**
- [ ] **Step 4: Fetch the fonts.**
  - Get static Regular and Bold TTFs from the upstream GitHub projects: `JulietaUla/Montserrat`, `rsms/inter` (release zip, `extras/ttf`) and `JetBrains/JetBrainsMono` (release zip, `fonts/ttf`). Store their OFL licence texts.
  - Name the files in lower snake case as listed above.
  - If a download is impossible, use `Typeface.SANS_SERIF` / `Typeface.MONOSPACE` and add a ledger Ruling.
- [ ] **Step 5: Restyle `DashboardRenderer`.**
  - Background SURFACE, tracks HAIRLINE, fills from `CarPalette.fill`, value text from `CarPalette.valueText`.
  - Labels use `CarText.gaugeLabel` in SUBTLE, or in WARN_FG/CRIT_FG when not NORMAL, with Inter and letter-spacing 0.1.
  - Numbers use JetBrains Mono Bold. Load fonts with `ResourcesCompat.getFont(context, R.font.x)` in `DashboardScreen`, passed into the renderer constructor.
  - REC chip: a REC_BG rounded rect, an ORANGE dot, and ORANGE_TEXT mono text.
  - In `DashboardScreen.statusLine`, use `CarPalette.status`.
- [ ] **Step 6: Run the tests and build.** Run the test command plus `assembleDebug`. Expected: all tests pass and the build succeeds.
- [ ] **Step 7: Ledger.** Record `Task 1: complete …` via `task-done`.

### Task 2: Session: extra PIDs, DASH on every connect, keepAlive reconnect, user-disconnect hook

**Files:**
- Modify: `session/PollPlan.kt`, `session/Session.kt`
- Modify (test helper): `app/src/test/java/dev/lc120/diag/FakeDongle.kt`. `FakeTarget.open()` returns a **new** `FakeTransport` on each call and exposes `transports: List<FakeTransport>` plus `val transport get() = transports.last()`. It can be told to fail the next N opens (`failNext: Int`). FakeTransport answers `210D` with `7E8 03 61 0D 2A`.
- Test: `app/src/test/java/dev/lc120/diag/PollPlanTest.kt` (additions), `app/src/test/java/dev/lc120/diag/SessionKeepAliveTest.kt`

**Interfaces:**
- Consumes: the existing `Session(scope, logDir, lastDevice, pollTimeoutMs)` and `FakeTarget`/`await` from `FakeDongle.kt`.
- Produces:
  - `PollPlan.withExtra(pids: Collection<Pid>): PollPlan` adds every PID not already in fast/slow/rare to the end of slow, keeping order.
  - `PollPlan.slowPeriodSeconds(perCommandS: Double = 0.12): Double` returns `slow.size * (fast.size + 1) * perCommandS`, or `fast.size * perCommandS` when slow is empty.
  - New Session constructor parameter: `reconnectDelayMs: Long = 5_000`.
  - `var Session.extraPids: Set<Pid>`. Setting it while polling restarts the loop in the same mode.
  - `var Session.keepAlive: Boolean`.
  - `var Session.onUserDisconnect: (() -> Unit)?`, called at the start of `disconnect()`.
  - Every successful connect starts DASH, or the remembered `resumeMode` after a keepAlive reconnect (whatever mode was active when the link was lost; LIVE, RAW and DETAILS are restored too).
  - With `keepAlive` on, a lost link or a failed reconnect schedules `connect(sameTarget, sameOrigin)` after `reconnectDelayMs`. `disconnect()` and `keepAlive = false` cancel the pending retry.

- [ ] **Step 1: Write the failing tests**

```kotlin
// PollPlanTest additions
@Test fun withExtraAppendsMissingToSlow() {
    val p = PollPlans.DASH.withExtra(listOf(Pids.SPEED, Pids.RPM, Pids.COOLANT))
    assertEquals(listOf(Pids.COOLANT, Pids.INTAKE_AIR, Pids.VOLTAGE, Pids.RAIL, Pids.SPEED), p.slow)
    assertEquals(PollPlans.DASH.fast, p.fast)
}
@Test fun slowPeriodEstimate() = assertEquals(4 * 3 * 0.12, PollPlans.DASH.slowPeriodSeconds(), 1e-9)

// SessionKeepAliveTest (Session built with pollTimeoutMs = 100, reconnectDelayMs = 200)
@Test fun phoneConnectStartsDash()          // connect(FakeTarget()) → await poll == DASH
@Test fun extraPidsArePolled()              // Ready, extraPids = setOf(Pids.SPEED) → await readings[SPEED].value == 42.0
@Test fun keepAliveReconnectsAfterLoss()    // keepAlive=true, Ready, transport.close() → await Ready again, target.opens == 2
@Test fun reconnectRestoresPollMode()       // Ready, startPolling(DETAILS), keepAlive, close → after Ready again poll == DETAILS
@Test fun retriesAfterFailedReconnect()     // failNext = 2 after loss → eventually Ready, opens == 4
@Test fun disconnectStopsRetries()          // keepAlive, close, then disconnect() within the delay → sleep 600 ms, opens == 1, Disconnected
@Test fun withoutKeepAliveLossStaysFailed() // close → Failed; sleep 600 ms; opens == 1
@Test fun userDisconnectCallbackFires()     // onUserDisconnect set → disconnect() → callback count 1; link loss → still 1
```

- [ ] **Step 2: Run the tests to verify they fail.** Expected: compile failure on `withExtra` / `keepAlive`.
- [ ] **Step 3: Implement** in `PollPlan.kt` and `Session.kt`.
  - The retry job is guarded by `lock` and the generation counter.
  - The retry keeps the previous `Origin`.
  - `onCarSessionEnded()` behaves as before; it calls `disconnect()`, so the callback fires.
  - The existing `SessionLinkTest` and `SessionConnectTest` must stay green. In particular, `carConnectStartsDashPolling` is still true.
- [ ] **Step 4: Run the tests.** Run the test command. Expected: all pass. Rerun `SessionKeepAliveTest` 3 times with `--rerun-tasks`, expecting exit 0 each time.
- [ ] **Step 5: Ledger.**

### Task 3: Recording selection, CSV format, and drive metadata (pure)

**Files:**
- Create: `app/src/main/java/dev/lc120/diag/record/RecordSettings.kt`, `record/CsvFormat.kt`, `record/DriveMeta.kt`
- Test: `app/src/test/java/dev/lc120/diag/CsvFormatTest.kt`, `DriveMetaTest.kt`

**Interfaces:**
- Produces:
  - `object Recording`:
    - `LOCKED: Set<Pid>` = MAP, BARO, RPM, COOLANT, INTAKE_AIR, VOLTAGE, RAIL.
    - `OPTIONAL_VALUES: List<Pid>` = `Pids.LIVE` minus LOCKED.
    - `RAW_BLOCKS: List<Pid>` = `Pids.RAW.filter { it.decode == null }`.
    - `columns(selected: Set<Int>): List<Pid>` returns LOCKED in `Pids.LIVE` order, then the selected optional values in LIVE order, then the selected raw blocks in RAW order.
  - `interface RecordSettings { var selected: Set<Int>; var autoRecord: Boolean }`, with `PrefsRecordSettings(context)` (prefs `"record"`, keys `"selected"` as a string set and `"auto"`; autoRecord defaults to false).
  - `object CsvFormat`:
    - `header(columns: List<Pid>): String` returns `time,elapsed_s,<name> [<unit>]…,boost_bar,mark`. A unit-less PID has no brackets. Names containing `,` or `"` are CSV-quoted.
    - `row(nowMs: Long, startMs: Long, columns: List<Pid>, readings: Map<Int, Reading>, mark: String?, zone: ZoneId): String`.
      - `time` is local ISO with ms, `yyyy-MM-dd'T'HH:mm:ss.SSS`.
      - `elapsed_s` has one decimal.
      - Decoded values are fresh (≤ 3000 ms) or else an empty cell, formatted with Locale.US at `pid.decimals`.
      - A raw block (decode == null) with fresh non-blank raw is written `"36 C7"` (quoted).
      - `boost_bar` has 2 decimals from `DashboardModel.boostBar` with the last BARO of any age; it is empty if MAP is stale or BARO missing.
      - `mark` is CSV-quoted when non-null.
  - `enum class EndReason(val text: String) { USER("Stopped by you"), DISCONNECT("Disconnected by you"), CAR("Car disconnected"), NO_DONGLE("No dongle for 10 min"), STORAGE("Storage error") }`
  - `data class DriveMeta(val startMs: Long, val endMs: Long, val rows: Int, val reason: EndReason)`, with `fun write(file: File)` and `companion fun read(file: File): DriveMeta?`.
    - The format is `java.util.Properties`. Ruling: the spec says a sidecar `.json`, but org.json is unavailable in JVM unit tests, so the sidecar is `drive-….meta` (Properties).
    - `read` returns null for a missing or corrupt file.

- [ ] **Step 1: Write the failing tests**

```kotlin
class CsvFormatTest {
    private val zone = ZoneId.of("Europe/Ljubljana")
    private val start = 1_765_555_323_000L      // 2025-12-12T17:02:03.000 in Ljubljana — any fixed instant; assert via formatter
    @Test fun headerLockedColumnsFirst()          // columns(emptySet()) → header starts "time,elapsed_s," and ends ",boost_bar,mark"; contains "Engine speed [rpm]"
    @Test fun decimalPointAndStaleBlank()         // VOLTAGE fresh 14.023 (decimals 2) → "14.02"; COOLANT 3001 ms old → ""
    @Test fun boostUsesOldBaro()                  // MAP 190 fresh, BARO 98 read 60 s ago → boost "0.92"
    @Test fun boostBlankWhenMapStale()
    @Test fun rawPidWritesQuotedBytes()           // raw block Reading(value=null, raw="36 C7", fresh) → cell "\"36 C7\""
    @Test fun markIsQuoted()                      // mark "mark 1" → row ends ",\"mark 1\""
    @Test fun elapsedOneDecimal()                 // now = start + 1500 → second cell "1.5"
}
class DriveMetaTest {
    @Test fun roundTrip()
    @Test fun corruptReturnsNull()
}
```
(Each test builds its `Reading`s with `Reading(pid, value, raw, timeMs)` and asserts on `split(",")` cells by column index, using the header to find the index.)

- [ ] **Step 2: Run the tests to verify they fail.** Expected: compile failure, "Unresolved reference 'CsvFormat'".
- [ ] **Step 3: Implement** the four types.
- [ ] **Step 4: Run the tests.** Expected: all pass.
- [ ] **Step 5: Ledger**, including the `.meta` Ruling.

### Task 4: Recorder and DriveStore

**Files:**
- Create: `app/src/main/java/dev/lc120/diag/record/Recorder.kt`, `record/DriveStore.kt`
- Modify: `DiagApp.kt` (build the `Recorder`, expose `lateinit var recorder`)
- Test: `app/src/test/java/dev/lc120/diag/RecorderTest.kt`, `DriveStoreTest.kt`

**Interfaces:**
- Consumes:
  - From Task 2: `Session.extraPids`, `keepAlive`, `onUserDisconnect`, `link`, `readings`, `mark(text)`.
  - From Task 3: `Recording.columns`, `CsvFormat`, `DriveMeta`, `EndReason`, `RecordSettings`.
- Produces:
  - `class DriveStore(dir: File)`:
    - `fun newFile(startMs: Long, zone: ZoneId): File` returns `drive-YYYYMMDD-HHMMSS.csv`.
    - `fun list(): List<Drive>`, newest first.
    - `fun delete(drive: Drive)` removes the csv and the meta.
    - `data class Drive(val csv: File, val startMs: Long, val meta: DriveMeta?)`. `meta == null` means "Interrupted", unless it is the currently recording file, which the UI excludes.
  - `sealed interface RecState { object Idle; data class Recording(val startMs: Long, val file: File); data class Ended(val reason: EndReason, val file: File) }`
  - `class Recorder(scope, session: Session, store: DriveStore, settings: RecordSettings, rowEveryMs: Long = 500, giveUpMs: Long = 600_000, clock: () -> Long = System::currentTimeMillis, zone: ZoneId = ZoneId.systemDefault())`
    - `val state: StateFlow<RecState>` and `val drives: StateFlow<List<Drive>>`.
    - `fun start(): Boolean`: false unless the link is Ready and the state is not Recording.
    - `fun stop(reason: EndReason = EndReason.USER)`.
    - `fun mark()`: while recording, sets the pending mark `"mark N"` (N counts per recording) and calls `session.mark` with it. Otherwise it only calls `session.mark("mark")`.
    - `fun onCarSessionStarted()` and `fun onCarSessionEnded()`. Ended stops with CAR if the recording saw a car session, and resets the auto-record guard.
  - Behaviour:
    - **Start:** fixes the columns from `settings.selected`, writes the header, sets `session.extraPids = columns.toSet()` and `session.keepAlive = true`, and subscribes `session.onUserDisconnect` to `stop(DISCONNECT)`.
    - **Each `rowEveryMs`:** writes a row and flushes when 5 s have passed since the last flush. If the link has not been Ready for `giveUpMs`, it calls `stop(NO_DONGLE)`. An IOException calls `stop(STORAGE)`.
    - **Stop:** closes the file, writes the meta, clears extraPids and keepAlive, and refreshes drives.
    - **Auto-record:** when `settings.autoRecord`, a car session is active, the guard is unused, and the link becomes Ready, it calls `start()` and uses the guard. Any manual start or stop during a car session also uses the guard.

- [ ] **Step 1: Write the failing tests** (`Session` with `FakeTarget`, `pollTimeoutMs = 100`, `reconnectDelayMs = 200`; Recorder with `rowEveryMs = 50`, `giveUpMs = 800`; an in-memory `RecordSettings`; a temp dir)

```kotlin
@Test fun startNeedsReadyLink()                     // Disconnected → start() false, state Idle
@Test fun recordsRowsWithHeader()                   // Ready, start, wait 400 ms, stop → csv line 0 == CsvFormat.header(columns), ≥ 4 data rows, meta.reason USER
@Test fun selectedExtraIsPolledAndWritten()         // settings.selected = {SPEED.id} → Speed column has "42"
@Test fun selectionChangeDoesNotAlterRunningFile()  // change settings.selected mid-recording → header unchanged, column count constant
@Test fun markNumbersPerRecording()                 // mark() twice → cells "mark 1", "mark 2"
@Test fun dropoutKeepsRecordingAndReconnects()      // transport.close() → still Recording, later Ready again, rows during the gap have empty RPM
@Test fun userDisconnectEndsRecording()             // session.disconnect() → Ended(DISCONNECT), keepAlive false
@Test fun noDongleGivesUp()                         // target.failNext = 1000, close → within 2 s Ended(NO_DONGLE)
@Test fun carSessionEndStopsWithCar()               // onCarSessionStarted, start, onCarSessionEnded → Ended(CAR)
@Test fun autoRecordOncePerCarSession()             // autoRecord true, onCarSessionStarted, connect → Recording; stop(); disconnect+connect → stays Ended
@Test fun stopClearsExtrasAndKeepAlive()
// DriveStoreTest
@Test fun listsNewestFirstWithMeta()
@Test fun csvWithoutMetaIsInterrupted()
@Test fun deleteRemovesBoth()
```

- [ ] **Step 2: Run the tests to verify they fail.** Expected: compile failure, "Unresolved reference 'Recorder'".
- [ ] **Step 3: Implement** `DriveStore` and `Recorder`. Use a `BufferedWriter`. All state changes go under one lock, and the row loop runs on the given scope.
- [ ] **Step 4: Run the tests.** Expected: all pass. Run `RecorderTest` 3× with `--rerun-tasks`, expecting exit 0 each time.
- [ ] **Step 5: Wire `DiagApp`.**
  - `recorder = Recorder(scope, session, DriveStore(File(filesDir, "recordings")), PrefsRecordSettings(this))`.
  - Run `assembleDebug`. Expected: success.
- [ ] **Step 6: Ledger.**

### Task 5: Car and service integration, and sharing

**Files:**
- Modify: `car/DashboardScreen.kt`, `car/DiagCarAppService.kt`, `session/LinkService.kt`, `DiagApp.kt`, `AndroidManifest.xml`
- Create: `app/src/main/res/xml/file_paths.xml`, `app/src/main/java/dev/lc120/diag/record/Share.kt`
- Test: `app/src/test/java/dev/lc120/diag/ServiceRuleTest.kt`

**Interfaces:**
- Consumes: from Task 4, `Recorder.state`, `start`, `stop`, `mark`, `onCarSessionStarted`/`Ended`, and `DriveStore.Drive`. From Task 1, `CarText.elapsed` and the renderer's `rec`.
- Produces:
  - `LinkService.shouldRun(link: LinkState, rec: RecState): Boolean`: true when the link is Busy/Ready or `rec is RecState.Recording`.
  - `fun shareIntent(context: Context, drive: Drive): Intent`: ACTION_SEND, `text/csv`, a FileProvider URI with authority `"${context.packageName}.files"`, and FLAG_GRANT_READ_URI_PERMISSION.

- [ ] **Step 1: Write the failing test** `ServiceRuleTest.shouldRun` covering 4 cases: Ready+Idle → true; Failed+Recording → true; Failed+Idle → false; Disconnected+Ended → false.
- [ ] **Step 2: Run the test to verify it fails.** Expected: unresolved `shouldRun`.
- [ ] **Step 3: Implement.**
  - **LinkService** collects `combine(session.link, recorder.state)`. It stops itself only when `!shouldRun`. While recording, the notification shows `"Recording"` with `setUsesChronometer(true)` and `setWhen(startMs)`. Ruling: the platform chronometer shows the elapsed time without a notification update every second.
  - **DiagApp** also calls `startIfNeeded` when the recorder enters Recording.
  - **DashboardScreen** has 4 actions:
    - Connect/Disconnect.
    - Rec / Stop rec. Rec is enabled only when Ready; Stop rec calls `recorder.stop(USER)`.
    - Mark, which calls `recorder.mark()`.
    - Details.
    The screen invalidates on recorder state changes and passes `rec = CarText.elapsed(now - startMs)` to the renderer while recording.
  - **DiagCarSession** calls `recorder.onCarSessionStarted()` in `onCreateScreen`. In `onDestroy` it calls `recorder.onCarSessionEnded()` **before** `session.onCarSessionEnded()`.
  - **Manifest:** a FileProvider `androidx.core.content.FileProvider` with authority `${applicationId}.files`, not exported, with grantUriPermissions, and `file_paths.xml` `<files-path name="recordings" path="recordings/"/>`.
- [ ] **Step 4: Run the tests and build.** Expected: all pass, and assembleDebug succeeds.
- [ ] **Step 5: Ledger.**

### Task 6: Phone UI in direction B (Drive · Record · Lab)

**Files:**
- Create: `app/src/main/java/dev/lc120/diag/ui/Theme.kt`, `ui/DriveTab.kt`, `ui/RecordTab.kt`, `ui/LabTab.kt`, `ui/Trend.kt`, `dashboard/TrendHistory.kt`
- Modify: `ui/DiagScreen.kt`, which becomes the shell (top bar, bottom navigation) with the old tabs' content moved into `LabTab.kt`; `DiagApp.kt`, which feeds TrendHistory
- Test: `app/src/test/java/dev/lc120/diag/TrendHistoryTest.kt`

**Interfaces:**
- Consumes: Tokens (Task 1), Recorder/DriveStore/RecordSettings/Recording (Tasks 3–4), `PollPlan.withExtra`/`slowPeriodSeconds` (Task 2), `shareIntent` (Task 5), `DashboardModel.build`.
- Produces:
  - `class TrendHistory(windowMs: Long = 60_000)`:
    - `fun add(label: String, value: Double?, tMs: Long)`. A null value is stored as a gap.
    - `fun points(label: String, nowMs: Long): List<Pair<Long, Double?>>`. It drops points older than the window.
  - `DiagApp.trends: TrendHistory`, fed every 500 ms from `DashboardModel.build(session.readings.value, now)` for the six gauges. A stale gauge adds null.

- [ ] **Step 1: Write the failing tests:** `dropsOldPoints`, `keepsGapsAsNull`, `separatePerLabel`.
- [ ] **Step 2: Run them to verify they fail.** Expected: unresolved `TrendHistory`.
- [ ] **Step 3: Implement `TrendHistory`**, then run the tests. Expected: pass.
- [ ] **Step 4: Build the UI.**
  - **Theme:** `darkColorScheme` from Tokens (primary ORANGE, onPrimary SURFACE, surface SURFACE, surfaceContainer RAISED, outlineVariant HAIRLINE, error CRIT_FG) and a Typography using Montserrat for titles, Inter for body and labels, JetBrains Mono for numbers.
  - **Top bar:** "LC120" plus an orange dot, the link status (ONLINE_FG when Ready), and a REC chip with elapsed time while recording.
  - **Bottom navigation:** Drive · Record · Lab. The selected tab uses ORANGE_TEXT.
  - **Drive:**
    - Not connected: paired devices with Connect, plus the status and errors.
    - Connected: six tiles (label caps SUBTLE, mono number, unit, Canvas trend line in MUTED). WARN/ALARM tint the tile with WARN_BG/CRIT_BG, a border in WARN/CRIT, label and number in WARN_FG/CRIT_FG with ⚠, and the trend line in WARN/CRIT. A stale tile shows "—".
    - Buttons: Mark (`recorder.mark()`) and Disconnect.
  - **Record:**
    - A Values section: locked rows ticked and disabled; optional rows toggle `settings.selected`.
    - A collapsed "Raw blocks (for the hunt)" section.
    - The line "Each value updates about every %.1f s", computed from `PollPlans.DASH.withExtra(Recording.columns(selected)).slowPeriodSeconds()`, Locale.US.
    - A large ORANGE Start/Stop button. Start is disabled unless Ready, with the hint "Connect first".
    - The switch "Record every drive automatically".
    - "Last drives": date, time, duration, rows and reason text ("Interrupted" when meta is null), with Share and Delete. Delete needs an AlertDialog confirmation.
    - The file currently being recorded is excluded from the list.
  - **Lab:** the old Live list and Terminal as two sub-tabs, plus the log path. Stop polling is disabled while recording.
- [ ] **Step 5: Run the tests and build.** Expected: all pass, and assembleDebug succeeds.
- [ ] **Step 6: Check on the phone.**
  - `adb install -r …app-debug.apk`, open the app, then `adb exec-out screencap -p > captures/phone-drive.png` and the same for Record and Lab.
  - View the screenshots. Expected: dark midnight theme, orange selected tab, Record tab list and button visible.
- [ ] **Step 7: Ledger.**

### Task 7: DHU check and docs

**Files:**
- Modify: `README.md` (a Recording section: where the files are, how to share, the CSV columns and end reasons)

- [ ] **Step 1: Run the DHU** (head unit server started on the phone; DHU fed from a command file as before).
  - Screenshot the dashboard.
  - Expected: orange-themed dials showing "—", 4 actions including "Rec", with Rec doing nothing while disconnected.
  - Save the screenshot as `captures/dhu-dashboard-a.png`.
- [ ] **Step 2: Update the README.**
- [ ] **Step 3: Ledger.** Record `Task 7: complete`, then the final whole-branch review per executing-plans.
