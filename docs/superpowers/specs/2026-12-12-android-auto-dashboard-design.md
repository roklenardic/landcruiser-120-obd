# Android Auto dashboard for LC120 Diag: design

Date: 2026-12-12. Status: agreed in conversation, reviewed by a builder check, awaiting final approval.

## Intent

Show the most useful engine values of the 2004 Land Cruiser Prado 120 (1KD-FTV diesel, manual
gearbox) on the Pioneer head unit through Android Auto, glanceable while driving, and prove that the
Android Auto part of the app works (first in Google's Desktop Head Unit emulator, then in the truck).
It builds on the existing phase 1 phone app (`README.md`, `FINDINGS.md`).

## Goals

- One main car screen, layout "A · Cluster" (mockup in `.superpowers/brainstorm/…/content/layout.html`):
  two large round dials on top (boost, RPM), four horizontal bars below
  (coolant, intake air, battery, rail pressure).
- Smooth, live updates (the reason for drawing our own screen instead of Android Auto's templates).
- Usable without touching the phone: connect, see values, mark a moment for the log.
- A second "Details" car screen for testing: every value with its raw bytes.

## Non-goals

- Publishing on Google Play (impossible for this category; the app is sideloaded).
- Oil temperature on the screen now: the ECU does not list the standard oil-temperature PID. If it is
  found later in a Toyota block, it replaces intake air.
- Typing on the car screen, settings screens, trip computer, fuel consumption.
- Clearing codes or any write to the ECU (the app stays read-only).

## Anti-goals

- Showing a stale value as if it were current.
- Anything that needs the driver to look at the phone while driving.
- Breaking the phone app's existing Live / Raw / Terminal behaviour or its logs.

## Constraints

- Android Auto only allows free drawing for navigation apps, so the app declares the
  navigation category and draws on the surface the host gives it. Sideloaded; on the phone,
  Android Auto's developer setting "Unknown sources" must be on.
- One Bluetooth link to the dongle; the car screen and the phone UI share the existing `Session`.
- Bus throughput is about 10 requests per second (measured in the capture), shared by all values.
- Phone: Samsung, Android 17. Head unit: Pioneer (resolution unknown; layout must scale).

## Approaches considered

1. **Android Auto templates** (grid/pane). Quickest and robust, but standard Android Auto look and
   refresh throttled by the host. Rejected: the user wants real gauges and smooth refresh.
2. **Navigation app with own drawing surface.** Full control of the look and frame rate; app is
   listed as navigation in Android Auto. **Chosen by the user** ("in terms of refresh rates, let's try
   with navigation style").
3. Screen mirroring tools: not considered further (unsupported, fragile).

## Decided design (with the user)

Values on the main screen, units and scales:

| Value | Source | Unit | Scale | Warning colours |
|---|---|---|---|---|
| Boost | `210B` MAP − `2133` barometric, ÷100 | bar overpressure, negative shown as 0.0 | 0–1.5 | none |
| RPM | `210C` (256A+B)/4 | rpm | 0–4500 | none |
| Coolant | `2105` A−40 | °C | 40–120 | amber ≥105, red ≥110 |
| Intake air | `210F` A−40 (not yet verified on the truck) | °C | 0–80 | amber ≥60 |
| Battery | `2142` (256A+B)/1000 | V | 11–15.5 | amber <12.5 or >15.0 |
| Rail pressure | `2123` (256A+B)×10 kPa → MPa (not yet verified) | MPa | 0–160 | none |

Behaviour:

- **Not connected:** gauges grey with "—"; the action strip shows **Connect**, which connects to the
  dongle last used on the phone (no phone interaction needed).
- **Stale:** a value not updated for more than 3 s turns grey.
- **Action strip:** Connect/Disconnect, **Mark** (writes `mark` with a timestamp to the session log),
  **Details** (opens the details screen).
- **Always dark** theme, regardless of day/night.
- Status line top-left: Connected / Connecting… / Not connected / error text.

## Answers after the builder check

- **Maps at the same time (user):** not needed. The user accepts that while the gauges are on screen,
  Maps is not visible; switching between apps is enough. The app never starts navigation itself, so
  Maps' own guidance keeps running in the background when the user switches.
- **Who controls polling (Claude's call):** the last request wins. Opening the car screen or pressing
  Connect there starts dashboard polling automatically; pressing Live or Raw on the phone switches the
  poll set back. The car shows greyed (stale) gauges if the phone has taken over. The Details screen
  polls the dashboard set plus the other verified values. The oil-temperature hunt stays in the
  phone's Raw mode only.
- **Lifecycle (Claude's call):** while a link is up, the app runs a foreground service
  (connected-device type, with a notification) so Android does not kill it. When the Android Auto
  session ends: if the link was started from the car, disconnect and close the log; if it was started
  from the phone, keep it. First pairing and the Bluetooth permission still happen once on the phone.

## Left to the builder (Claude's calls, stated to the user)

- Car App Library (`androidx.car.app`) with a `CarAppService`, `NavigationTemplate` +
  `SurfaceCallback`, drawing with Android `Canvas`; needle/arc values eased between samples so the
  dials move smoothly at the screen's frame rate.
- Polling for the dashboard: boost (MAP) and RPM every cycle, the slower values (coolant, intake,
  battery, rail, barometric) round-robin, so the dials update several times per second.
  Barometric is read rarely (it barely changes).
- Rail pressure and intake air are added to the PID table as unverified until checked against the truck;
  the phone's Live tab shows them too.
- Remember the last dongle (address) in preferences when connecting from the phone.
- The Details screen uses an Android Auto list template (no drawing needed there).
- Raw (decode) mode on the phone also polls the never-read Toyota values listed by the ECU
  (`21AD`, `21B6`–`21BA`, `21C2`, `21DE`, `21E2`–`21E4`, `21F1`) to hunt for oil temperature.
- Test on the Desktop Head Unit emulator first (installed via the SDK), then in the truck.
- Unit tests for the new decoders (boost from MAP/baro, rail, intake) and for gauge scaling/colour rules.
