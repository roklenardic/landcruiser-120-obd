# Publishing to Google Play (internal testing)

Why Play at all: Android Auto shows apps built with the Android for Cars App Library (this one: navigation
category, own-drawn dashboard) in a real car only when they come from a trusted source such as Google Play.
Android Auto's "Unknown sources" developer option does not cover these apps
([Test your app](https://developer.android.com/training/cars/testing)). The desktop head unit is not that
strict, which is why a sideloaded build worked at the desk but vanished from the car's launcher.

Internal testing (or Internal App Sharing) delivers through Play **without Google's review**; nothing is
published in the store.

## What is in the repo

| | |
|---|---|
| Package name | `si.indigo.automotive.lc120` (debug builds: `si.indigo.automotive.lc120.debug`, "LC120 Diag (debug)", installable side by side) |
| Version | `versionCode` / `versionName` in `app/build.gradle.kts`; raise `versionCode` for every upload |
| Bundle | `./gradlew bundleRelease` → `app/build/outputs/bundle/release/app-release.aab` |
| Privacy policy | `PRIVACY.md` (fill in the contact e-mail, publish as a page) |
| Store listing | `store/listing.md`: descriptions, release notes, foreground-service answer |
| Store images | `store/icon-512.png`, `store/feature-1024x500.png`, `store/phone/` screenshots, `store/car/` car screens |
| FGS video | `store/fgs-demo.mp4` (upload to YouTube as Unlisted, paste the link) |

## Upload key (local only, never in git)

- Key: `~/.android/keys/lc120-upload.jks` (PKCS12, alias `upload`, RSA 4096, valid ~27 years).
- Passwords: `keystore.properties` in the project root (git-ignored), read by `app/build.gradle.kts`.
- **Back up both** (e.g. in a password manager). With Play App Signing, Google holds the real app signing key;
  a lost upload key can be reset through Play support, but it takes days.
- Without `keystore.properties` the release build is unsigned (fine for CI, not uploadable).

## One-time setup in Play Console

1. **Developer account** at play.google.com/console (one-time USD 25). An organisation account (Indigo) needs
   a D-U-N-S number; a personal account works too. Identity verification can take a few days.
2. **Create app**: name *LC120 Diag*, default language, App, Free. Package name is set by the first upload.
3. **Android Auto**: *Test and release → Advanced settings → Form factors → Add form factor → Android Auto*,
   accept the terms. (Review only applies to production and open/closed tracks with review.)
4. **App content** (*Policy → App content*), answers for this app:
   - Privacy policy: the URL of the published `PRIVACY.md` page, e.g. `https://www.indigo.si/lc120-diag/privacy`
     (must be a page about this app; the GitHub file URL works until then).
   - Ads: no ads.
   - App access: all functionality available without login (needs the Bluetooth OBD adapter and a car).
   - Content rating: questionnaire, category *Utility*; no violence, no user content → rated for everyone.
   - Target audience: 18+ (not for children).
   - Data safety: **no data collected, no data shared** (all processing on the device, no internet
     permission). Recordings leave the phone only when the user shares them: that is user-initiated, not
     collection.
   - Foreground service: type `connectedDevice`. Use: keeps the Bluetooth link to the OBD adapter while the
     dashboard runs on the car screen and the phone is locked; the user starts it by connecting, and it
     stops on disconnect. Play may ask for a short video of it (screen recording: connect, lock the phone,
     dashboard keeps updating in Android Auto).
   - Government app, financial features, health, news: no.
5. **Store listing** (needed for testers' opt-in page; not public on an internal track):
   - Short description: *Engine data from a Land Cruiser Prado 120 (1KD-FTV) on your Android Auto screen.*
   - Full description: see below.
   - Icon `store/icon-512.png`, feature graphic `store/feature-1024x500.png`, at least 2 phone screenshots
     (from the phone) — and for Android Auto, car screenshots from the desktop head unit (`screenshot` command).
   - Category: *Auto & Vehicles*. Contact e-mail: the Indigo one.

### Full description (draft)

> LC120 Diag shows live engine data from a 2004 Toyota Land Cruiser Prado 120 with the 1KD-FTV diesel on your
> phone and on the car screen through Android Auto: boost, rpm, fuel consumption, coolant, intake air,
> battery and common-rail pressure, an estimated gear, an A/C compressor graph and the engine's trouble codes.
> It needs an ELM327-compatible Bluetooth OBD-II adapter (tested with Vgate). Drives can be recorded to CSV.
> Read-only: the app never clears codes or changes anything in the car. Not affiliated with Toyota.

## Every release

1. Raise `versionCode` (and `versionName`) in `app/build.gradle.kts`.
2. `./gradlew testDebugUnitTest bundleRelease`
3. Play Console → *Test and release → Testing → Internal testing → Create new release* → upload
   `app-release.aab` → release notes → *Save* → *Review release* → *Start rollout*.
4. First time: *Testers* tab → create an e-mail list with the Google account used on the phone → copy the
   **opt-in link**, open it on the phone, accept, install from Play. Updates then arrive through Play.

Quicker for one-off builds: *Internal App Sharing* (play.google.com/console/internal-app-sharing), upload the
bundle, open the link on the phone (Play Store → Settings → About → tap *Play Store version* 7 times → enable
*Internal app sharing* first).

## Before the first upload, decide

- **Trouble-code descriptions**: the build bundles `reference/assets/dtc-descriptions.tsv`, text taken from
  ELMScan (see FINDINGS.md). That is fine for private testing on your own phone; for any wider track
  (closed/open testing, production) build without it (move `reference/assets` away) or replace it with your
  own descriptions.
- **Logs from the Play build**: `adb shell run-as` works only for the debug build
  (`si.indigo.automotive.lc120.debug`). The Play build's drive recordings can be shared from the app; its
  connection logs cannot be pulled yet.
- **Wider release**: a navigation-category app that does no turn-by-turn navigation will not pass Android
  Auto review for production. Internal testing is not reviewed, so it is not affected.
