# LC120 Diag: AdvTracker restyle and drive recording

Date: 2026-12-12 · Status: draft for approval

## Intent

The owner wants the app to look like an Indigo Labs product, using the **AdvTracker design system**, and to
**record chosen engine values over a whole drive** (or until stopped) to look at afterwards: boost under
load, coolant on long climbs, rail pressure, and the unconfirmed values still being worked out (`FINDINGS.md`).

Picked in the mockups (`.superpowers/brainstorm/.../ux-advtracker.html`):
- **Phone: direction B, "Quiet instruments".** Tiles with a big number and a small trend line, all in grey.
  Orange is used only for controls and the REC chip. Amber and coral appear only for a real warning.
- **Car screen: direction A, "Orange gauges".** The existing dial layout, with arcs and bars in brand orange.
  A warning turns the bar and label amber with a ⚠, and an alarm turns them coral.

## Goals

1. Phone and car screens use the AdvTracker dark theme tokens and fonts.
2. Phone navigation is **Drive · Record · Lab**.
3. Drives are recorded to one CSV per drive, which can be shared from the phone.
4. Recording can be started and stopped from both the phone and the car screen, and survives short dongle dropouts.

## Non-goals

- A "Codes" tab for reading or clearing fault codes. It appeared in the mockup but is a separate feature. Clearing codes stays forbidden.
- A light theme. The app is always dark, as it's used in a cab and at night.
- Charts of past drives inside the app. The CSV is opened elsewhere (spreadsheet, or ask Claude).
- Showing GPS position or a map in the recording.

## Anti-goals

- A warning must never look like normal brand colour: on the phone, normal is grey; on the car, normal is orange and a warning is amber with ⚠ in its label.
- A recording must never silently stop. If it ends, the user can see why ("Stopped: car disconnected").
- Recording must not slow the six dashboard values noticeably while only the default values are selected.

## Constraints

- Everything from the Android Auto dashboard spec still holds: read-only towards the ECU, Locale.US
  formatting, a reading is stale after 3 s, Car App Library 1.7.0, and the action strip holds at most 4 actions.
- No git. The app is sideloaded and tested on the DHU and in the truck.

## Design tokens (from `advtracker-monorepo/mobile/lib/ui/theme`, dark scheme)

| Role | Value |
|---|---|
| Background / surface | midnight900 `#0F1F2A`; inset midnight950 `#020A11` |
| Raised surface (tiles, chips, nav) | midnight800 `#1A2B36` |
| Hairline / gauge track | `#213039` |
| Text / muted / subtle | neutral50 `#F7F8FA` / midnight300 `#AEB9C0` / midnight400 `#818E97` |
| Action (buttons, selected tab, REC dot) | orange500 `#FF6B00` with midnight900 text; orange text uses orange300 `#FF9F5F`; REC chip background `#4D1E04` |
| Online (connected) | fill `#009351`, foreground `#98E2B1` |
| Warning | fill `#F19856`, background `#4D2809`, foreground `#FFCCA2` |
| Critical / alarm | fill `#E6495A`, background `#4B1D1D`, foreground `#FCC0BC` |
| Offline / stale | fill midnight400 `#818E97` |

Fonts: Montserrat (titles), Inter (body text and labels; caps labels letter-spaced), JetBrains Mono (all numbers).
They are bundled as font resources (OFL licence) and used by both Compose and the car Canvas.

## Phone app

The top bar shows "LC120" with an orange dot, the link status (connected text in online foreground), and, while
recording, the REC chip with elapsed time (`● 12:04`). The bottom navigation has three tabs, with the selected one in orange.

- **Drive.**
  - **Not connected:** a card listing the paired devices, each with Connect, plus the status and errors.
  - **Connected:** one tile each for boost, RPM, coolant, intake air, battery and rail.
    - Each tile has a label, a big mono number with its unit, and a 60-second trend line in midnight300.
    - Values come from the same `DashboardModel` as the car, so thresholds are identical.
    - A warning tints the tile with the warning background, a warning-colour border, ⚠ in the label and
      a warning-colour trend line. An alarm does the same in the critical colours.
    - A stale value shows "—" and a grey trend line.
  - A Disconnect button sits at the bottom.
- **Record.**
  - A checklist of all LIVE values. The six dashboard values are ticked and locked, the others are optional,
    and the choice is remembered.
  - Below the list: "Each value updates about every N s", computed from the selection.
  - The big orange **Start recording** button becomes **Stop recording**.
  - A switch: "Record every drive automatically" (off by default).
  - **Last drives** shows date, time, duration and row count, with Share (Android share sheet, CSV) and
    delete (after a confirmation). The newest is first.
  - A finished drive shows why it ended.
- **Lab.** The existing Live list (with polling-mode buttons) and the Terminal move here as two sections or sub-tabs.
  The log location is shown.

## Car screen

The layout is the same as before. Only the colours, fonts and recording controls change.

- **Colours:**
  - Arcs and bars are orange when normal, amber when WARN and coral when ALARM.
  - The label and value text use the warning or critical foreground, and the label gets a "⚠ " prefix.
  - Stale gauges have no fill and show "—" in midnight400.
  - Background is midnight900, the track is `#213039`, values are neutral50 and labels are midnight400 caps.
  - Status line: Ready in online foreground, Busy in midnight300, Failed in critical foreground, Disconnected in midnight400.
- **REC chip:** while recording, it sits right of the status text in the status strip: an orange dot and elapsed `mm:ss`
  (or `h:mm:ss`) on `#4D1E04`.
- **Action strip, 4 actions:**
  - Connect / Disconnect.
  - **Rec / Stop rec.** Rec is enabled only while connected.
  - Mark.
  - Details.

## Recording behaviour

- **One recording at a time.** It's owned by a `Recorder` in app scope, next to `Session`.
- **Starting:**
  - By Start on the phone or Rec on the car, while the link is Ready.
  - By the auto switch, when a link the car started (`Origin.CAR`) becomes Ready.
  - Starting while already recording does nothing.
- **What gets polled:**
  - While recording, the selected values that aren't already in the active poll plan are added to its slow
    list, so they're polled whatever screen is showing.
  - If polling is OFF when recording starts, DASH polling starts.
- **Rows:**
  - Twice a second (every 500 ms) the recorder writes one row.
  - Columns: `time` (local ISO-8601 with ms), `elapsed_s`, one column per selected value, named
    `<Pid name> [<unit>]` with Locale.US numbers at the PID's decimals, plus a `boost_bar` column and a `mark` column.
  - A value older than 3 s, or one that is missing, is written as an empty cell.
  - `mark` holds the text of any Mark pressed since the last row.
  - The header row is written when recording starts.
- **Dropouts:**
  - If the dongle link is lost during a recording, rows keep being written with empty cells.
  - The app retries `connectLast` every 5 s.
  - The recording continues once the link is back.
- **Recording ends when:**
  - the user presses Stop (phone or car);
  - the user presses Disconnect anywhere (phone, car or notification);
  - the Android Auto session ends, if the recording was started from or during a car session;
  - the link has been down for 10 minutes;
  - writing fails (e.g. storage is full).
  
  The reason is stored with the drive: "Stopped by you", "Disconnected by you", "Car disconnected", "No dongle for 10 min" or "Storage error".
- **Storage:**
  - Files go in `files/recordings/drive-YYYYMMDD-HHMMSS.csv`, with a small sidecar `.json` holding the end
    reason, duration and row count.
  - Rows are flushed at least every 5 s, so a crash loses little.
  - Files are shared through a `FileProvider`.
- **Background:** the foreground service stays up while the link is Busy/Ready **or** a recording is running.
  The notification text shows "Recording 12:04" while recording.

## Decisions from the builder check (my calls, for the owner to check)

1. **Checklist contents.** It has two sections.
   - **Values:** all of `Pids.LIVE`, decoded, with the dashboard PIDs MAP, BARO, RPM, COOLANT,
     INTAKE_AIR, VOLTAGE and RAIL ticked and locked.
   - **Raw blocks (for the hunt):** the unknown blocks and the HUNT list from `Pids.RAW`, all off by default.
     Their cells hold the raw reply bytes as text (`"36 C7"`). For staleness, a raw cell counts as fresh when its
     reading is under 3 s old and has raw bytes.
2. **Reconnect lives in Session.**
   - `Session.keepAlive` is set by the Recorder while recording.
   - When a link is lost with keepAlive on, Session retries the **same target with the same origin** every 5 s.
   - On Ready it restores the poll mode it had, or DASH.
   - A user Disconnect clears keepAlive and ends the recording, with the reason "Disconnected by you".
   - A recording can only start on a Ready link, so a failed first connect is never a "dropout".
   - LinkService stays up while the link is Busy/Ready **or** the Recorder is recording.
3. **Adding values to polling.**
   - `Session.extraPids` is set by the Recorder and applied by every `startPolling` path through a pure
     `PollPlan.withExtra(pids)`. It adds each PID not already in the plan to the slow list.
   - Changing extraPids while polling restarts the loop.
   - While recording, the Lab **Stop** polling button is disabled. Raw mode is allowed, with the extras added.
4. **Phone polling.** Any connect, phone or car, starts DASH polling on Ready, so the Drive tiles and trend lines work.
5. **"Each value updates about every N s".** This is an estimate from the plan: about 0.12 s per command,
   and a slow value comes round every `slow.size × (fast.size + 1)` commands. It's labelled "about", and the
   truck log will calibrate the 0.12 s.
6. **Boost column.** MAP and BARO each get their own column. `boost_bar` uses `DashboardModel.boostBar` with the last
   known BARO whatever its age, as the dashboard does, and is blank when MAP is stale.
7. **Car session ending.**
   - The Recorder has a "car session active" flag, set in `DiagCarSession` on create and cleared on destroy.
   - A recording that saw an active car session at any point ends with "Car disconnected" when that session ends.
   - A recording that never saw a car session runs until Stop, Disconnect or 10 minutes without a dongle.
8. **Auto-record.**
   - It fires once per car session, on the first Ready.
   - It doesn't fire on retry reconnects.
   - A manual Stop suppresses it until the next car session.
9. **Mark.**
   - The phone Drive tab also gets a **Mark** button.
   - Marks are numbered ("mark 1", "mark 2" …), counted per recording.
   - A mark always reaches the CSV, even during a dropout, and still goes to the session log when connected.

## Approaches considered

1. **Recorder samples the readings map on a timer (chosen).** It's simple, gives one row per 500 ms with columns that
   line up in a spreadsheet, and is independent of poll order. Slow values repeat between updates, but the
   `time` column and the 3 s stale rule keep them honest.
2. **One row per reading (time, pid, value).** Exact timing, but awkward to open in a spreadsheet. Rejected for ease of use.
3. **A separate recording poll loop.** It would compete with the dashboard for the single-command dongle. Rejected.

## Left to the builder

- How the Compose theme and car Paints read the tokens. One Kotlin `Tokens` object is suggested.
- Whether Lab uses sub-tabs or sections.
- Exact trend-line drawing and history buffer size (at least 60 s).
- The font files: the static Regular and Bold weights are enough.
