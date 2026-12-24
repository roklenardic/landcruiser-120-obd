# Play Store listing (en-US)

Images in this folder: `icon-512.png` (app icon), `feature-1024x500.png` (feature graphic), `phone/` (phone
screenshots, 1080×2080), `car/` (Android Auto screens from the desktop head unit, 800×480), `fgs-demo.mp4`
(foreground-service declaration video: upload to YouTube as Unlisted). Screenshots and video use the debug
build's simulated adapter (`app/src/debug/`), not a real drive.

## App name

LC120 Diag

## Short description (max 80)

Live 1KD-FTV engine data for the Land Cruiser Prado 120 on Android Auto

## Full description (max 4000)

LC120 Diag shows live engine data from a 2004 Toyota Land Cruiser Prado 120 with the 1KD-FTV diesel engine, on
your phone and on your car screen through Android Auto.

On the car screen
• Boost, engine speed and instant fuel consumption dials
• Estimated gear
• Coolant, intake air, battery voltage and common-rail pressure
• A/C screen with the compressor's on/off history
• Engine trouble codes with descriptions, and the distance driven since they were last cleared

On the phone
• All live values with trends
• Record drives to CSV files and share them
• Choose a background photo for the car screen

The app connects automatically to your OBD-II adapter when it opens in Android Auto.

Requirements
• An ELM327-compatible Bluetooth OBD-II adapter (tested with Vgate)
• A 2004-era Land Cruiser Prado 120 with the 1KD-FTV engine; other Toyota diesels may work partly

Read-only: the app never clears codes or changes anything in the car. All data stays on your phone.

Not affiliated with or endorsed by Toyota. Toyota and Land Cruiser are trademarks of Toyota Motor Corporation.

## Release notes

### 4 (0.4)

```
<en-US>
- Engine load bar on the left of the car dashboard
- Gear indicator for the 6-speed manual (2nd gear was skipped), steadier between readings
- Speed corrected for 265/70 R17 tyres
- Details: values no longer blank between readings; tap a value for an explanation and normal ranges
</en-US>
```

### 3 (0.3)

```
<en-US>
- Connects to the last used OBD adapter automatically when opened in Android Auto (switch in the phone's Car tab)
- A/C screen no longer shows meaningless lanes from the road-speed byte
</en-US>
```

### 2 (0.2)

```
<en-US>
- Connects to the last used OBD adapter automatically when opened in Android Auto (switch in the phone's Car tab)
</en-US>
```

### 1 (0.1)

```
<en-US>
First internal test build.
- Car dashboard: boost, rpm and fuel consumption dials, estimated gear, coolant, intake air, battery and rail pressure
- A/C screen with compressor on/off history
- Trouble codes: read-only, with descriptions and distance since codes were cleared
- Drive recording to CSV, shareable from the phone
- Custom background photo for the car screen
</en-US>
```

## Foreground service declaration

Task: **Continuous data transfer to an external device** (not "Automotive key").

> The app keeps a Bluetooth connection to an OBD-II adapter in the car and continuously reads live engine data
> (rpm, temperatures, pressures, fuel use) while the user drives. The data is shown on the Android Auto car
> screen and can be recorded, so the link must stay open while the phone is locked or the app is in the
> background. The user starts it by connecting to the adapter; it shows a notification with a Disconnect
> action and stops when the user disconnects.

Video: `fgs-demo.mp4`. To remake it: install the debug build, start the desktop head unit, then
`adb shell am broadcast -p si.indigo.automotive.lc120.debug -a dev.lc120.diag.DEMO_CONNECT`.
