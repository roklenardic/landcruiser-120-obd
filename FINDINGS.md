# Findings: 2004 Land Cruiser Prado 120 (KDJ12#, 1KD-FTV diesel, manual) + Vgate iCar Pro

Source: Bluetooth HCI snoop capture of ELMScan Toyota on 12 December 2026, 16:10–16:21
(`captures/2026-12-12/`), matched against the ELMScan screenshots from the same session.
Engine cold at start (coolant 3 °C), idling at about 1200 rpm, a few short revs, vehicle stationary.

Note: this replaces the K-line / M-OBD assumption in `transcript.md`. The truck talks CAN.

## Transport

- **ELMScan uses classic Bluetooth (RFCOMM / SPP)**, not BLE. The dongle is dual mode.
- The dongle also advertises over BLE as `IOS-Vlink` (service `0x18F0`), but nRF Connect could not
  connect to it on 12 December. Expected BLE characteristics: `2AF0` notify, `2AF1` write (not confirmed).
- Firmware reports `ELM327 v2.3`.
- Recommendation for the app: start with classic SPP (UUID `00001101-0000-1000-8000-00805F9B34FB`),
  since that is what is proven to work.

## Init sequence (verified)

ELMScan first tries four K-line setups (ATSP3, ATSP4 with addresses 13 and 49, ATSP5).
All fail with `BUS INIT: ...ERROR`. Then:

```
ATZ             -> ELM327 v2.3
ATE0            -> OK
ATAL            -> OK
ATSP6           -> OK      ISO 15765-4 CAN, 11-bit, 500 kbaud
ATD0            -> OK
ATSH7E0         -> OK      engine ECU request ID
ATCRA000007E8   -> OK      only accept replies from 7E8
ATH1            -> OK      show headers
3E              -> 7E8 01 7E   (tester present)
```

Only the engine ECU (`7E8`) answered. The truck has a **manual gearbox**, so there is no
transmission ECU and no ATF temperature (ELMScan's dashboard ATF gauge showed 0). Drop it from the app.

## Toyota mode 21 = mode 01 PIDs

Request `21 xx`, reply `7E8 <len> 61 xx <data>`. The PID numbers and formulas are the standard
OBD-II mode 01 ones. Support bitmaps: `2100`, `2120`, `2140`, `2180`, `21A0`, `21C0`, `21E0`.

| Request | Meaning | Formula (A, B = data bytes) | Verified against screen |
|---|---|---|---|
| `2104` | Calculated load % | A / 2.55 | ✅ 23.1 % |
| `2105` | Coolant temperature °C | A − 40 | ✅ 32 °C |
| `210B` | MAP kPa | A | ✅ 96 kPa |
| `210C` | Engine speed rpm | (256A + B) / 4 | ✅ 1196, 1876, 1195 |
| `210D` | Vehicle speed km/h | A | ✅ 0 (stationary only) |
| `2110` | MAF g/s | (256A + B) / 100 | ✅ via ELMScan's l/h (see below) |
| `211F` | Engine run time s | 256A + B | ✅ 190 s |
| `212C` | Commanded / target EGR % | A / 2.55 | ✅ 63.14 % |
| `2133` | Barometric pressure kPa | A | ✅ 98 kPa |
| `2142` | Module (battery) voltage V | (256A + B) / 1000 | ✅ 14.0 V |
| `21DD` | Toyota multi-byte, 1st byte = accelerator % | A / 2.55 | ✅ 4.3 % (other bytes unknown) |
| `21C1` | ID text | ASCII `KDJ12##1KDFTV`, then `04` = model year 2004, `01` = diesel | ✅ |
| `21D3` | Status bits (probably A/C, electrical load …) | bits | ❓ |
| `21DF` | Toyota multi-byte (likely rail pressure) | ? | ❓ |
| `21E6` | Toyota multi-byte, constant `00 0C 00` | ? | ❓ |
| `21EA` | Toyota multi-byte (likely EGR close learn value, 0.87 V) | ? | ❓ |
| `21EE` | Status bits, `08 00` while revving (EGR VSV / fuel pump control?) | bits | ❓ |

Also listed as supported by the ECU (support bitmaps) and used by the app, **not yet verified on the truck**:

| Request | Meaning | Formula |
|---|---|---|
| `210F` | Intake air temperature °C | A − 40 |
| `2123` | Fuel rail pressure (standard PID 23) | (256A + B) × 10 kPa, shown as MPa |

Listed by the ECU but never read by ELMScan (oil-temperature candidates, polled in the app's Raw mode):
`21AD`, `21B6`–`21BA`, `21C2`, `21DE`, `21E2`–`21E4`, `21F1`. Standard oil temperature (`5C`) is not listed.

The screen lags the bus by 1–2 seconds; compare screenshots with replies from about 2 s earlier.

Still unknown on screen: target common-rail pressure (5110 kPa), EGR close learn value (0.87 V),
A/C and electrical-load signals, fuel pump speed control, EGR VSV. These are in `21D3`, `21DD`,
`21DF`, `21EA`, `21EE`; decoding them needs a capture where those values change
(e.g. A/C on/off, headlights on/off, longer revs).

## Gear estimate (6-speed manual, 265/70 R17)

There is no known gear signal, so the app estimates the gear from `1000 × speed / rpm` (`dashboard/Gear.kt`).
The drives on 21 and 24 December 2026 show clusters at about 7.3, 16.2, 23.8 and 30.0 km/h per 1000 rpm.
They match Toyota's 6-speed manual (4.171, 2.190, 1.488, 1.193, 1.000, 0.799) with a 4.100 final drive on the
**stock** 265/65 R17 tyre (776 mm): 8.6, 16.3, 24.0, 29.9, 35.7, 44.7. 2nd to 4th fit within 1 %; 1st reads
low because the speed comes in whole km/h and lags when pulling away. The engine computer counts the gearbox
output shaft and assumes the stock tyre, so the fitted 265/70 R17 (803 mm) do not move the clusters: they
make the true speed about 3.5 % higher than the reading (and the speedometer). Since 24 December the app multiplies speed and the
distance PIDs (`2121`, `2131`) by 803/776 (`toyota/Tyres.kt`), so it shows true speed; the raw byte is unchanged. 5th and 6th were not used on
these drives (top speed 74 km/h). The first estimate took the four clusters as gears 1, 2, 3, 4 of a fit
with an extra cluster, so it showed 3 in second gear and 2 never appeared.

## A/C compressor in the cold (24 December 2026)

`21E6` byte 1 bit 5 (the A/C signal, `20`) stayed off for the whole 8-minute drive on 24 December while the
stop-light bit in the same byte worked (252 samples). Intake air was 3–5 °C. On 21 December, at 8–11 °C,
the same bit cycled 3–4 s on every ~25 s. Most likely the A/C system kept the compressor off in the cold
(ambient/evaporator protection), not a decoding fault; confirm on a warmer day.

**Clutch switch: candidates.** In the 12 December capture `21D3` byte 4 toggles `00`/`80` and `21EE`
byte 1 toggles `00`/`08`. Every recording now holds both blocks as raw bytes (columns
"D3 status bits …" and "EE status bits …", polled in their own slot about every 1.2 s), plus road speed.
To find the clutch: look for a bit that is set while speed/rpm matches no gear cluster (clutch in or
shifting) and clear while it matches one, and that follows marked clutch presses at a standstill.

## Status bits decoded (21 December 2026 afternoon: drive 16:36–16:43, Lab raw 16:44–16:54)

Sources: `drive-20261221-163630.csv` (DASH plan with D3/EE watched) and `session-20261221-164424.log`
(Lab raw tab polling 21 blocks round-robin, about 450 replies each, coolant 52 → 76 °C, speed up to 96 km/h).

**Corrected later the same day** with ELMScan's own sensor table (next section). Confirmed meanings:

- **`21D3` byte 1 = road speed, km/h** (ELMScan: cruise-control vehicle speed). Within 1–2 km/h of `210D`.
- **`21D3` byte 5 bits 0–1 = stop-light switches 1 and 2: the brake pedal, not the clutch.** Braking to a stop
  explains the "rolling at idle rpm" pattern I first read as the clutch. `21E6` byte 1 bit 2 (stop-light switch)
  agrees with it in 439 of 451 samples of the Lab session; the rest are timing.
- **`21E6` byte 1 bit 5 = A/C signal (compressor).** In the Lab session it was on for 3–4 s every ~25 s for
  ten minutes, regardless of driving: the compressor clutch cycling in the cold (A/C was on).
- **`21EE` byte 1 bit 3 (`08`) = EGR VSV** (EGR vacuum switching valve), not fuel cut.
- **`21EE` byte 2 bit 2 (`04`) = accelerator released** (our own finding; ELMScan has no name for this bit).
- **`21EA` byte 3 50 → 92** at 16:50:37 is the low byte of the *EGR close learn value* (`21EA` bytes 2–3,
  /13107.2 V) updating once warm, not an "engine warm" flag. `21DF` byte 9 changed with it (no name).
- **`21AD` = injection data**: bytes 22–23 (0-based offset 21) / 51.2 = injection volume mm³/stroke (idle 5–6,
  up to ~43 under load in the Lab session); bytes 18–21 = injection feedback per cylinder, /6.4 − 10 mm³/st
  (all within ±0.5); main injection period and timing in bytes 5–6 and 13–14.

Not a live value here: ELMScan's `21DF` "target common rail pressure" decodes to the 5110 kPa its screen
showed on 12 December, but stays constant while driving (a fixed setting, not a live target); `21D3`
byte 4 bit 7 is "cruise operation status" in its list but follows hard acceleration on this truck.
The clutch has no signal on this ECU (no switch bit changed with clutch presses alone).

## What ELMScan knows (from its app, 21 December 2026)

Looked at ELMScan Toyota 1.11.1 (native `libOBDII.so`) for facts. Its per-sensor formulas are stored
encrypted (a ZIP-style stream cipher with a built-in key); on the owner's request they were decrypted for
the "Toyota EFI 2006 ECU" profile. The full table stays local (`reference/elmscan-efi2006-table.txt`,
git-ignored); only facts checked against our own data are written here. Request = `21` + (id / 1000).

- Sensor names the Toyota engine profiles offer include *Injection Feedback Val #1–#4* (supports the
  `21AD` bytes 18–21 cylinder-balance guess), *Injection Volume* (mm³/stroke: the input for real diesel
  fuel consumption), *Accelerator Idle Position* (matches `21EE` byte 2 bit 2), *Stop Light Switch 1/2*,
  main/pilot injection timing and period. The decrypted table places *A/C Signal*, *Stop Light Switch*,
  *Electrical Load Signal*, *Starter Signal* and *Fuel Cut Condition* in `21E6` (see above).
- Its "Toyota EFI 2006 ECU" profile: support bitmaps `2100 2120 2140 2180 2190 21A0 21B0 21C0 21E0 21E1
  2101 0900 3000 3020`; vehicle info `0902 0904 21C1`; trouble codes via `21E1 2101 13B0 1380 07`, freeze
  frames `020200 020201`.
- Trouble-code descriptions: 2,124 codes (P0/P1/P2/P3, C, B) as plain (code, text) pairs. Kept locally in
  `reference/dtc-elmscan.tsv` (git-ignored: third-party text, not for the public repo). For a published
  feature, use the codes plus our own or openly licensed descriptions.

## Car Scanner check (21 December 2026, drive 16:54–17:02)

Car Scanner ("Toyota JOBD JDM CAN" profile, same Vgate dongle) read standard OBD-II PIDs during a 1.2 km drive
(speed up to 53 km/h); its recording (`.brc`, in `captures/2026-12-21-carscanner/`, git-ignored) and five
screenshots were decoded. It confirms the standard formulas the app uses and shows more of them working:

| PID | Value | Formula | Seen |
|---|---|---|---|
| `21` | Distance with MIL on | 256A + B km | 0 |
| `23` | Fuel rail pressure | (256A + B) × 10 kPa | 349–462 bar cruising at 36 km/h, 1470 rpm |
| `2C` | Commanded EGR | A / 2.55 % | 98–100 % at light cruise (63 % at idle on 12 Dec) |
| `2D` | EGR error | A / 1.28 − 100 % | 0–37.5 %, moves within seconds |
| `30` | Warm-ups since codes cleared | A | 53 |
| `31` | Distance since codes cleared | 256A + B km | 6030 → 6031 during the drive |
| `49`, `4A` | Accelerator pedal sensors D, E | A / 2.55 % (of 5 V) | 23 % and 39 % at a steady throttle |
| `1C` | OBD standard | A | 5 = "not OBD compliant" (JDM) |

- Coolant 76–82 °C, intake air 10 °C, MAP 93–97 kPa = atmospheric 96–97 kPa (no boost at that load);
  `2142` 13.8–14.0 V while the dongle's own reading (`ATRV`) said 13.2 V: the dongle reads ~0.7 V low.
- Engine oil temperature (`5C`) and injection data show nothing: not supported, as the support bitmaps said.
- Car Scanner's hybrid/EV battery values (−40 °C cells, 2534 A, "13.87 V min cell") are junk: the truck has
  no such system; they are not answers to be decoded.
- Its fuel figures (0.07 l for 1.24 km, ~6.6 l/100 km) come from MAF with a fixed air/fuel ratio, like
  ELMScan's: not valid for a diesel (see the caveat below).
- Acceleration timer: 0–20 km/h 3.3 s, 0–30 km/h 11.4 s (with a gear change).
- It polled speed ~3.4 times a second and the slow values only while their screen was open.
- The morning recording (07:02) is 90 s of idle: 696–701 rpm, coolant 71–73 °C.

## Fuel consumption from injection volume (21 December 2026)

l/h = `21AD` injection volume (mm³/stroke) × 4 × rpm / 2 × 60 / 10⁶. Against the MAF on the 16:36 drive
(19 samples with both): air/fuel ratio 74–82 at warm idle (0.55–0.6 l/h), 29 cruising at 55 km/h
(7.0 l/h = 12.7 l/100 km), 24 at full load (11 l/h): normal diesel values (lean at idle, near the smoke
limit at full load).

Car Scanner's diesel estimate is `MAF × load × 0.0029` l/h (exact at every sample of its recording). Under
load it agrees with the injection figure (~13 l/h both); at idle it gives 0.21 l/h, ~2 kW of fuel energy,
below the friction power of a 3 l diesel at 700 rpm (~3 kW). The injection figure is the one the app uses.

## Other services

- `0900` -> `49 00 30 00 00 00`; `0904` -> calibration ID `36051000`; `0902` (VIN) -> NO DATA.
- `13B0`, `1380` -> `53 00`; `07` -> `47 00`: no trouble codes (matches the screen).
- `0202xx` freeze frame -> `7F 02 11` (service not supported).
- `3000`, `3020` -> `70 …`: support bitmaps for Toyota mode 30 (active tests), not used yet.

## Fuel consumption caveat

ELMScan's "Consumption, l/h" is `MAF × 3600 / 14.7 / 740`, the petrol (stoichiometric) formula:
34.93 g/s -> 11.5 l/h and 62.01 g/s -> 20.5 l/h, exactly as shown. That is wrong for a diesel,
which runs lean, and Car Scanner does the same. A real figure needs the injection quantity: found since in
`21AD` (see "Status bits decoded").

## Tools

`tools/btsnoop_elm.py LOG` prints the ELM327 conversation from a snoop log (classic SPP or BLE).
It keeps only connections that carried `AT` commands, so other Bluetooth traffic is ignored.
`--pairs OUT.tsv` writes request/reply pairs; `--att` dumps raw BLE ATT packets.
