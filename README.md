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

The debug build installs as `si.indigo.automotive.lc120.debug` ("LC120 Diag (debug)"). Android Auto in a real
car only lists this app when it comes from Google Play: see [PUBLISHING.md](PUBLISHING.md) for the release
build and the internal-testing track. Privacy policy: [PRIVACY.md](PRIVACY.md).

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
adb shell run-as si.indigo.automotive.lc120.debug ls files/recordings
adb shell run-as si.indigo.automotive.lc120.debug cat files/recordings/drive-….csv > captures/drive.csv
```

## Android Auto (car screen)

The app appears in Android Auto as a navigation app (that is what allows it to draw its own gauges).
Main screen: boost, RPM and fuel consumption dials (l/100 km while moving, l/h when standing, from the ECU's
injection volume), an estimated gear in the top strip (from speed / rpm, see FINDINGS.md), coolant / intake air /
battery / rail bars, in brand orange; a warning turns amber or coral with ⚠. Tap the screen to show the ⋮ button
(top right); it opens a menu with:

- **Connect / Disconnect**: connects to the dongle last used on the phone (connect once from the phone first).
  A link started from the car ends when Android Auto ends (ignition off, cable out).
- **Start / Stop recording**: start or stop recording the drive (an orange REC timer shows next to the status).
- **Mark**: a numbered mark in the recording and the session log.
- **A/C**: the last 5 minutes as moving graphs: the compressor (A/C signal, `21E6`) with an ON/off readout, other
  status bits that changed (brake, EGR valve, foot off the accelerator, unknown bits by number), and rpm, load and
  battery voltage. The history (10 min) builds up whenever the car dashboard is open.
- **Trouble codes**: reads the engine ECU's codes (Toyota `13B0`, `1380`, OBD `03` stored and `07` pending) and
  lists them with descriptions, plus the distance, warm-ups and engine time since the codes were last cleared
  (how long ago someone cleared them); *Read again* repeats it. Read-only: codes are never cleared.
- **Details**: list of all live values with raw bytes.

It never starts navigation, so Google Maps guidance keeps running when you switch apps.

**Trouble codes on the phone:** the **Codes** tab does the same read. Descriptions come from
`reference/assets/dtc-descriptions.tsv` when that local, git-ignored file exists at build time; without it the app
shows each code with its family (engine/chassis/body, generic or Toyota-specific).

**Recordings** also get decoded columns after `boost_bar`: `ac_compressor`, `brake`, `egr_valve`, `fuel_l_h`, `fuel_l_100km` and
`accel_released` (1 = on). Injection volume is always recorded.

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

## Recognized values

What the engine ECU (request header `7E0`, replies from `7E8`) is known to report on this truck (2004 Prado
120, 1KD-FTV, manual). Request `21 xx`, reply `61 xx` followed by data bytes; **byte 1** is the first data
byte (A), byte 2 is B, and so on. Details and evidence in [FINDINGS.md](FINDINGS.md).

Checked: ✅ against another scanner's reading (ELMScan, Car Scanner) · ☑ against our own drive recordings (consistent, plausible
range) · ◻ formula agrees with ELMScan's, not yet checked on a live value.

### Values

| Request | Value | Bytes | Formula | Unit | Checked |
|---|---|---|---|---|---|
| `2104` | Calculated load | 1 | A / 2.55 | % | ✅ |
| `2105` | Coolant temperature | 1 | A − 40 | °C | ✅ |
| `210B` | Manifold pressure (MAP) | 1 | A / 100 | bar | ✅ |
| `210C` | Engine speed | 1–2 | (256A + B) / 4 | rpm | ✅ |
| `210D` | Vehicle speed | 1 | A | km/h | ✅ |
| `210F` | Intake air temperature | 1 | A − 40 | °C | ✅ |
| `2110` | Air flow (MAF) | 1–2 | (256A + B) / 100 | g/s | ✅ |
| `211F` | Engine run time | 1–2 | 256A + B | s | ✅ |
| `2123` | Fuel rail pressure | 1–2 | (256A + B) / 10 | bar | ✅ |
| `212C` | Target EGR | 1 | A / 2.55 | % | ✅ |
| `2133` | Atmospheric pressure | 1 | A / 100 | bar | ✅ |
| `2142` | Battery voltage | 1–2 | (256A + B) / 1000 | V | ✅ |
| `212D` | EGR error | 1 | A / 1.28 − 100 | % | ✅ |
| `2121` | Distance with check-engine light on | 1–2 | 256A + B | km | ✅ |
| `2130` | Warm-ups since codes cleared | 1 | A | | ✅ |
| `2131` | Distance since codes cleared | 1–2 | 256A + B | km | ✅ |
| `2149` | Accelerator pedal sensor 1 | 1 | A / 2.55 | % of 5 V | ✅ |
| `214A` | Accelerator pedal sensor 2 | 1 | A / 2.55 | % of 5 V | ✅ |
| `21DD` | Accelerator position | 1 | A / 2.55 | % | ✅ |
| `21AD` | Injection volume | 22–23 | (256 × byte22 + byte23) / 51.2 | mm³/stroke | ☑ idle 5–6, load ≤ 50 |
| `21AD` | Injection feedback, cylinders 1–4 | 18, 19, 20, 21 | byte / 6.4 − 10 | mm³/stroke | ☑ all within ±0.5 |
| `21AD` | Main injection period | 5–6 | 256A + B | µs | ☑ 460–935 |
| `21AD` | Main injection timing | 13–14 | (256A + B) / 10 − 90 | °CA | ☑ 1–4 |
| `21EA` | EGR close learn value | 2–3 | (256A + B) / 13107.2 | V | ◻ |

Fuel consumption: l/h = injection volume × 4 cylinders × rpm / 2 × 60 / 10⁶; l/100 km = l/h / speed × 100
(above 5 km/h). Checked against the air flow: air/fuel ratio ≈ 80 at idle, 29 cruising, 24 at full load.
All pressures are shown in bar (the ECU sends kPa: 1 bar = 100 kPa). Boost on the dashboard is MAP − atmospheric
pressure. The gear is not reported: it is estimated from speed and
rpm (see FINDINGS.md).

### Switches and status bits

| Request | Byte, bit (mask) | Meaning | Checked |
|---|---|---|---|
| `21E6` | 1, bit 5 (`20`) | A/C signal: compressor on | ☑ cycles 3–4 s every ~25 s with the A/C on |
| `21E6` | 1, bit 2 (`04`) | Brake pedal (stop-light switch) | ☑ |
| `21D3` | 1 (whole byte) | Road speed, km/h | ☑ within 1–2 km/h of `210D` |
| `21D3` | 5, bits 0–1 (`01`, `02`) | Brake pedal (stop-light switches 1 and 2) | ☑ agrees with `21E6` |
| `21EE` | 1, bit 3 (`08`) | EGR vacuum switching valve | ◻ set on lift-off at speed |
| `21EE` | 2, bit 2 (`04`) | Foot off the accelerator | ☑ our finding |

Named in ELMScan's list for `21E6` but not yet seen changing here: starter signal (byte 1 bit 7), electrical
load (bit 3), fuel cut (byte 2 bit 6). There is **no clutch signal** on this ECU.

### Trouble codes

Read-only, never cleared: Toyota `13B0` and `1380`, OBD `03` (stored) and `07` (pending). Each code is two
bytes in the standard SAE form (e.g. `04 01` = P0401). "No codes" answers `53 00` / `47 00`.

### Known not to fit

`21DF` bytes 3–4 / 10 bar ("target common rail pressure") stay at a constant 511 bar while driving, so it is
not a live target on this ECU; `21D3` byte 4 bit 7 follows hard acceleration, not cruise control. Blocks `21B6`–`21BA`, `21DE`, `21DF`
and `21E2`–`21F1` still hold unidentified bytes (raw columns in recordings).

## Logs

One file per connection, `session-YYYYMMDD-HHMMSS.log`, in the app's private storage:

```
adb shell run-as si.indigo.automotive.lc120.debug ls files/logs
adb shell run-as si.indigo.automotive.lc120.debug cat files/logs/session-….log > captures/session.log
```

## Layout

- `transport/`: Bluetooth link (classic SPP; BLE can be added later)
- `elm/`: ELM327 commands and reply parsing (ISO-TP multi-frame)
- `toyota/`: PID table and formulas
- `session/`: connect, init, polling, terminal
- `ui/`: Compose screens
- `tools/btsnoop_elm.py`: extracts ELM traffic from an Android Bluetooth snoop log
