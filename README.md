# LC120 Diag

Android test and debug tool for a 2004 Land Cruiser Prado 120 (1KD-FTV) with a Vgate iCar Pro
ELM327 dongle. Phase 1: connect, read live engine values, raw terminal, log everything.
Protocol details and the PID table are in `FINDINGS.md`.

## Build and install

```
export ANDROID_HOME=~/Android/Sdk
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Needs JDK 17 and the Android SDK (platform 37.2) in `~/Android/Sdk`.

## Use in the car

The app is styled in the AdvTracker design system (dark). Three tabs:

1. **Drive**: pair the Vgate in Android's Bluetooth settings once, then tap it here. The app runs the verified
   CAN init, checks the engine ECU answers and starts reading. Six tiles (boost, RPM, coolant, intake air,
   battery, rail) with a one-minute trend line; a tile turns amber/coral with ⚠ on a warning.
   **Mark** puts a numbered mark into the recording and the log.
2. **Record**: see *Recording a drive* below.
3. **Lab**: **Live** shows every verified value, **Raw (decode)** polls the unknown Toyota blocks, with a free-text
   note for the log. **Terminal** sends any read command; services that change the ECU (clear codes, active
   tests, resets, writes) are blocked.

## Recording a drive

- Tick the values on the **Record** tab (the six dashboard values plus MAP and barometric pressure are always
  recorded; unknown Toyota blocks can be ticked as raw bytes for the oil-temperature hunt). The tab shows
  about how often each value updates.
- Start with **Start recording** (phone) or **Rec** (car screen), or switch on *Record every drive automatically*
  (starts once per Android Auto session).
- It ends on **Stop**, on **Disconnect**, when Android Auto ends (if the recording saw a car session), after
  10 minutes without the dongle, or on a storage error. A short dongle dropout does not end it: the app
  reconnects every 5 s and the gap shows as empty cells.
- One CSV per drive, two rows per second: `time`, `elapsed_s`, one column per value (`Name [unit]`, empty when
  older than 3 s), `boost_bar`, `mark`. Share from **Last drives** (Android share sheet), or:

```
adb shell run-as dev.lc120.diag ls files/recordings
adb shell run-as dev.lc120.diag cat files/recordings/drive-….csv > captures/drive.csv
```

## Android Auto (car screen)

The app appears in Android Auto as a navigation app (that is what allows it to draw its own gauges).
Main screen: boost and RPM dials, an estimated gear (from speed / rpm, see FINDINGS.md; an orange **C** while the
clutch is down), coolant / intake air / battery / rail bars (coolant adds **· WARM** once the ECU reports the engine
warm), in brand orange; a warning turns amber or coral with ⚠. Tap the screen to show the ⋮ button
(top right); it opens a menu with:

- **Connect / Disconnect**: connects to the dongle last used on the phone (connect once from the phone first).
  A link started from the car ends when Android Auto ends (ignition off, cable out).
- **Start / Stop recording**: start or stop recording the drive (an orange REC timer shows next to the status).
- **Mark**: a numbered mark in the recording and the session log.
- **A/C**: the last 5 minutes as moving graphs: an on/off lane for every status bit (`21D3`, `21EE`) that changed,
  and rpm, load and battery voltage. The compressor bit is not identified yet; switch the A/C on and off and see
  which lane follows. The history (10 min) builds up whenever the car dashboard is open.
- **Trouble codes**: reads the engine ECU's codes (Toyota `13B0`, `1380`, OBD `03` stored and `07` pending) and
  lists them with descriptions; *Read again* repeats it. Read-only: codes are never cleared.
- **Details**: list of all live values with raw bytes.

It never starts navigation, so Google Maps guidance keeps running when you switch apps.

**Trouble codes on the phone:** the **Codes** tab does the same read. Descriptions come from
`reference/assets/dtc-descriptions.tsv` when that local, git-ignored file exists at build time; without it the app
shows each code with its family (engine/chassis/body, generic or Toyota-specific).

**Recordings** also get decoded columns after `boost_bar`: `clutch` (0 released, 2 part-way, 3 down),
`accel_released` (0/1) and `engine_warm` (0/1).

**Background photo:** the phone's **Car** tab picks a photo (Android photo picker, no storage permission) that
is drawn centre-cropped and dimmed behind both car screens. The app keeps its own shrunk copy. After the first
Android Auto session the tab shows the car screen's size and shape (e.g. `800 × 480 px (5:3)`) as the
recommended photo size, and warns when a photo is too small or would lose a lot to cropping. A dimming slider
(40–85 %) and a preview in the car screen's shape sit below.

One-time phone setup: Android Auto settings → tap *Version* 10× → ⋮ → *Developer settings* →
*Unknown sources* on (needed for a sideloaded app).

### Test at the desk with the Desktop Head Unit (DHU)

1. On the phone: Android Auto developer settings → ⋮ → *Start head unit server*.
2. On the computer (phone on USB):

```
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb forward tcp:5277 tcp:5277
~/Android/Sdk/extras/google/auto/desktop-head-unit
```

## Logs

One file per connection, `session-YYYYMMDD-HHMMSS.log`, in the app's private storage:

```
adb shell run-as dev.lc120.diag ls files/logs
adb shell run-as dev.lc120.diag cat files/logs/session-….log > captures/session.log
```

## Layout

- `transport/`: Bluetooth link (classic SPP; BLE can be added later)
- `elm/`: ELM327 commands and reply parsing (ISO-TP multi-frame)
- `toyota/`: PID table and formulas
- `session/`: connect, init, polling, terminal
- `ui/`: Compose screens
- `tools/btsnoop_elm.py`: extracts ELM traffic from an Android Bluetooth snoop log
