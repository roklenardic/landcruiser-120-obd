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

## Gear estimate (21 December 2026 drive)

There is no known gear signal, so the app estimates the gear from `1000 × speed / rpm`
(`dashboard/Gear.kt`). The drive `captures/drive-20261221-065046.csv` shows five clusters of
**7.3, 12.2, 16.5, 24.0, 30.0** (speed units per 1000 rpm), read as gears 1–5. Their steps follow the
R150F ratios (4.313, 2.330, 1.436, 1.000, 0.838), and on that drive the gear sequence looks like real
driving (long 4th, 3-2-stop-1-2-3-4).

**Speed is km/h** (confirmed by the driver: top speed on that drive was 54 km/h). The clusters are
about 0.63× what the factory R150F ratios with a 3.909 final drive and 265/65 R17 tyres would give
(8.7, 16.1, 26.1, 37.4, 44.7), so this truck's overall gearing differs from those figures (final drive,
tyres or gearbox not as assumed). The estimate is calibrated on the truck's own data, so it does not
depend on them. The numbering 1–5 is still unconfirmed: check that the indicator matches the lever.

**Clutch switch: candidates.** In the 12 December capture `21D3` byte 4 toggles `00`/`80` and `21EE`
byte 1 toggles `00`/`08`. Every recording now holds both blocks as raw bytes (columns
"D3 status bits …" and "EE status bits …", polled in their own slot about every 1.2 s), plus road speed.
To find the clutch: look for a bit that is set while speed/rpm matches no gear cluster (clutch in or
shifting) and clear while it matches one, and that follows marked clutch presses at a standstill.

## Status bits decoded (21 December 2026 afternoon: drive 16:36–16:43, Lab raw 16:44–16:54)

Sources: `drive-20261221-163630.csv` (DASH plan with D3/EE watched) and `session-20261221-164424.log`
(Lab raw tab polling 21 blocks round-robin, about 450 replies each, coolant 52 → 76 °C, speed up to 96 km/h).

Identified (consistent over the whole drive):

- **`21D3` byte 1 = road speed, km/h.** Climbs 0x00 → 0x3B (59) and 0x60 (96) in step with `210D`, within
  1–2 km/h; it arrives with the status block, so it is a free extra speed reading.
- **`21D3` byte 5 = clutch pedal.** `03` = pressed fully, `02` = part-way (seen for one sample on the way
  down/up), `00` = released. It is `03` whenever the car rolls at 7–18 km/h with the engine at idle (~830 rpm,
  so disconnected from the wheels), at the end of every stop and while waiting at idle in gear; it clears as
  the car moves off. Two bits, most likely the two clutch switches (upper/cruise and start switch).
- **`21EE` byte 2 bit 2 (`04`) = accelerator released** (idle contact): set whenever the pedal reads 0 %, clear
  as soon as it is pressed.
- **`21DF` byte 9 and `21EA` byte 3: `50` → `92` = engine warm.** Both flip once, at 16:50:37, as coolant
  passed ~71 °C (coolant then rose quickly to 76 °C: thermostat opening).

Candidates (need a second look):

- `21D3` byte 4 bit 7 (`80`): set under moderate/high pedal (accelerating, ≳ 10–20 %), clear on lift-off and at
  idle. Possibly EGR cut-off or a load/boost-control state; compare with Target EGR on the next drive.
- `21EE` byte 1 bit 3 (`08`): short pulses (1–3 s) that line up with clutch presses and gear changes, and one
  21 s stretch right after start-up (16:36:49–16:37:10, clutch held). Not a compressor pattern (no regular
  cycling independent of the driver), so the A/C compressor bit is **still not found**.
- `21AD` bytes 18–21: four slow values around 0x3D–0x43 (centred on 0x40), one per cylinder: likely
  injection-quantity correction (cylinder balance) for cylinders 1–4.
- `21BA` / `21DE` bytes 1 and 2: two pedal channels (0x28–0x82 and 0x51–0xAA, moving together): accelerator
  sensors VPA / VPA2.
- `21B6` byte 5 = coolant (same as `2105`); `21B6` bytes 7–8, `21B7` bytes 6–7, `21DF` bytes 1–2 = rpm × 4
  (same as `210C`).
- `21BA` byte 6 counts up by one every 61 s (a minute counter); `21B7` byte 2 (02 → 04) and `21B8` byte 5
  (8A → 8C) creep up over the session: slow temperatures or counters, not oil temperature (too slow next to
  coolant).

## What ELMScan knows (from its app, 21 December 2026)

Looked at ELMScan Toyota 1.11.1 (native `libOBDII.so`) for facts only. Its per-sensor formulas (request,
byte, scaling) are encrypted and were **not** decrypted. Plain facts:

- Sensor names the Toyota engine profiles offer include *Injection Feedback Val #1–#4* (supports the
  `21AD` bytes 18–21 cylinder-balance guess), *Injection Volume* (mm³/stroke: the input for real diesel
  fuel consumption), *Accelerator Idle Position* (matches `21EE` byte 2 bit 2), *Stop Light Switch 1/2*,
  main/pilot injection timing and period, and a fuel-cut state ("FC On / FC Off"). `21EE` byte 1 bit 3
  (set on lift-off at speed) may be that fuel-cut flag. No engine-side "A/C signal" name was seen.
- Its "Toyota EFI 2006 ECU" profile: support bitmaps `2100 2120 2140 2180 2190 21A0 21B0 21C0 21E0 21E1
  2101 0900 3000 3020`; vehicle info `0902 0904 21C1`; trouble codes via `21E1 2101 13B0 1380 07`, freeze
  frames `020200 020201`.
- Trouble-code descriptions: 2,124 codes (P0/P1/P2/P3, C, B) as plain (code, text) pairs. Kept locally in
  `reference/dtc-elmscan.tsv` (git-ignored: third-party text, not for the public repo). For a published
  feature, use the codes plus our own or openly licensed descriptions.

## Other services

- `0900` -> `49 00 30 00 00 00`; `0904` -> calibration ID `36051000`; `0902` (VIN) -> NO DATA.
- `13B0`, `1380` -> `53 00`; `07` -> `47 00`: no trouble codes (matches the screen).
- `0202xx` freeze frame -> `7F 02 11` (service not supported).
- `3000`, `3020` -> `70 …`: support bitmaps for Toyota mode 30 (active tests), not used yet.

## Fuel consumption caveat

ELMScan's "Consumption, l/h" is `MAF × 3600 / 14.7 / 740`, the petrol (stoichiometric) formula:
34.93 g/s -> 11.5 l/h and 62.01 g/s -> 20.5 l/h, exactly as shown. That is wrong for a diesel,
which runs lean. A real figure needs injection quantity from the ECU (not found yet).

## Tools

`tools/btsnoop_elm.py LOG` prints the ELM327 conversation from a snoop log (classic SPP or BLE).
It keeps only connections that carried `AT` commands, so other Bluetooth traffic is ignored.
`--pairs OUT.tsv` writes request/reply pairs; `--att` dumps raw BLE ATT packets.
