# Transcript: Android Auto OBD app for a 2004 Land Cruiser Prado 120

Conversation between the user and Claude, 21 November to 12 December 2026.

Notes on this transcript:

- User messages are verbatim. Claude's replies are verbatim, except that the source citations shown in the chat are not carried over.
- Claims about products, forum reports and documentation came from web searches made during the chat. Check them against the original pages before relying on them.

---

## 21 November 2026

### User

Can i develop an android app that will let me run it on my android auto pioneer stereo I have upgraded my 2004 Land Cruiser Prado 120 with and connect to a BLE dongle in the OBD port to show all sorts of diagnostic data?

### Claude

Yes, for your own use this is very doable, with two caveats: one about Android Auto and one about the car.

**Android Auto.** The head unit is only a display. Your app runs on the phone, talks to the dongle over BLE, and projects its screen through Android Auto. Google only allows certain app types there: the Car App Library covers navigation, point-of-interest, IoT and weather apps, and there is no diagnostics category. That blocks publishing on the Play Store, but not a sideloaded personal app. You declare one of the existing categories and turn on "Unknown sources" in Android Auto's developer settings, and the app shows up on the Pioneer.

The interface is template-based, so the simple route is lists and grids of live values. For custom-drawn gauges, the usual trick is declaring the app as a navigation app, which gives you a surface to draw on freely. The open-source AA Torque project, which shows Torque Pro data on Android Auto, is a good reference, and might even do what you want without writing anything.

**The car.** This is the bigger risk. A 2004 Prado 120 may not speak standard OBD-II, depending on engine and market. Some 120-series trucks use Toyota's older M-OBD system, and owners have a dedicated forum thread on fitting Bluetooth scanners to M-OBD Prados. Even where generic OBD works, the interesting data (injector values, transmission temperature and so on) usually needs Toyota-specific requests.

Before writing any code, plug the dongle in and try an existing app such as Car Scanner or Torque. If that reads live data, your own app can too, since most BLE dongles are ELM327-style serial devices you send text commands to.

Which engine and market spec is yours? That decides which protocol you'd be dealing with.

---

### User

Problem is my Land Cruiser does not do standard OBD protocol but something older

### Claude

That doesn't kill the project. What you most likely have is Toyota's M-OBD, which runs over the K-line pin of the same 16-pin socket, and an ELM327-type dongle can talk to it if you configure it by hand instead of letting it auto-detect.

Owners of M-OBD Land Cruisers report that generic readers can read a limited set of data and read and clear codes once given a custom initialisation string. The commonly used one, which Torque Pro ships as its preset for JDM Toyotas, is:

```
ATIB 96
ATIIA 13
ATSH 8113F1
ATSP A4
ATSW 00
```

The first two lines set the baud rate to 9600 and the slow-init address to 13; the rest set the message header, the protocol and the wakeup interval. In your own app you would send these lines yourself right after connecting, then poll for data as usual.

Three things to expect:

- **The dongle matters.** Many cheap clones don't implement K-line or these commands properly. One owner reports a Vgate iCar Pro BLE 4.0 working with Torque Pro and this string on a 2007 Toyota, so a BLE dongle can do it.
- **The string varies by model.** A Lexus GS owner needed a different header, and a 2003 Camry owner had no luck with three adapters. Expect some trial and error.
- **Data is slower and thinner.** At 9600 baud you get a few values per second, and anything beyond the basics needs Toyota-specific requests that you'd have to dig out of forums or reverse-engineer.

The cheapest test is still Torque Pro with that string entered in the vehicle profile. If it connects, your app can do the same. If no ELM dongle works, plan B is building your own K-line interface on something like an ESP32, which is more work but gives you full control.

Which dongle do you have?

---

### User

Can I test this with a free version of Torque?

### Claude

Probably not. Torque Lite can connect to BLE dongles (version 1.2.22 added BLE adapter connectivity), but the init string is entered in the vehicle profile, and a forum report says only the Pro version can configure profiles. Pro costs a few euros, so it's a cheap option, but there's a free test that's better for your purposes anyway.

Install a free serial terminal app such as Serial Bluetooth Terminal, which supports BLE devices. It lets you type commands straight to the dongle, which is exactly what your own app will do. With the ignition on and the dongle connected, send these one line at a time:

```
ATZ
ATIB 96
ATIIA 13
ATSH 8113F1
ATSP A4
ATSW 00
0100
```

Here is how to read the replies:

- **`ATZ`** should answer with the dongle's version, and each following AT line with `OK`.
- **A `?` reply** means the dongle doesn't know that command, which points to a clone that can't do this job.
- **`0100`** is the first real request and triggers the connection to the ECU. `BUS INIT: OK` followed by a line of hex bytes means it works.
- **`BUS INIT: ERROR`, `UNABLE TO CONNECT` or `NO DATA`** means the string or the dongle is wrong for your truck, and it's time to try the variations.

You also get to see the raw responses your app will have to parse, which Torque would hide from you.

---

### User

This is the OBD dongle I have https://www.mimovrste.com/notranje-varnostne-kamere/vgate-vgate-icar-pro-bluetooth-50-100168678549

### Claude

That's a good dongle for this. The listing describes it as a Bluetooth LE adapter that works with both Android and iOS, and it's a real Vgate rather than an anonymous clone. It's also the same family as the one I mentioned earlier: an owner got a Vgate iCar Pro BLE working with the Toyota init string on a 2007 Toyota. So the dongle is unlikely to be the weak link, and the open question is only how your truck's ECU responds.

For the terminal test, look for it under the Bluetooth LE tab in Serial Bluetooth Terminal. Vgate units have been seen advertising as "IOS-Vlink", though the name may differ on yours.

One thing matters for your own app: Vgate has changed the BLE layout between firmware versions, so don't hard-code it. Variants people have reported:

- **Custom service:** service `e7810a71-73ae-499d-8c15-faa9aef0c3f2` with a single characteristic `bef8d6c9-9c21-4c9e-b632-bd58c1009f9f` used for both writing commands and receiving replies.
- **18F0:** service `18f0` with `2af0` for notifications and `2af1` for writes.
- **FFE0 or FFF0:** older firmware used `ffe0`/`ffe1`, and units from 2023 onward use `fff0`/`fff1`.

The free nRF Connect app will show which one yours exposes. In your code, discover the services after connecting and pick whichever known layout is present.

Let me know what the `0100` test returns and we can work out the next step from there.

---

### User

I have the ELMScan Toyota old android app (not even on google play anymore) working with it when using this protocol: (will upload a screenshot from phone)

### Claude

That's the best news so far: if ELMScan Toyota reads your truck through that dongle, then the dongle and the ECU demonstrably talk to each other, and your own app only has to send the same commands.

The screenshot hasn't come through yet, so send it when you can. The protocol name and any settings shown next to it (baud rate, init type, header or address) are the useful parts. If the app has a log or terminal view showing the raw commands and replies, a screenshot of that would be even better, since it would give us the exact init sequence to copy.

---

### User

*[Screenshot of the ELMScan Toyota "Summary" screen. SELECT ECU: "Toyota / Lexus", then "98 – 06 Auto Engine, ECT, Cruise, Immo..". CONNECTION STATUS: "Not connected to ECU". VEHICLE INFO: "Trouble codes: Current: 0, History: 0". Button at the bottom: "Connect to ECU".]*

### Claude

That screen shows which ECU profile works (Toyota/Lexus, 1998–2006 engine, transmission, cruise and immobiliser) but not the actual commands the app sends. It is still useful: it confirms your truck is in the older K-line Toyota family, and that engine and transmission data come through a single connection.

To get the exact commands, the most reliable route is to record what ELMScan sends to the dongle. Android can do this itself:

1. Enable Developer options, then turn on "Enable Bluetooth HCI snoop log".
2. Switch Bluetooth off and on again so logging starts.
3. Open ELMScan, connect to the ECU, and watch live data for a minute. Take a screenshot of the values while it runs.
4. Pull the log to a computer with `adb bugreport`. The file is called `btsnoop_hci.log` inside the resulting zip, though the exact location varies by phone.
5. Open it in Wireshark and filter on `btatt`.

You will see the plain-text AT commands ELMScan uses to set up the dongle, followed by each data request and the ECU's raw reply. Matching those replies against the values in your screenshot (coolant temperature, RPM and so on) tells you how to decode each one. That is effectively the full specification for your own app, verified on your own truck.

Before doing all that, check ELMScan's three-dot menu and settings for a log, debug or terminal option. If it has one, that gives you the same information with far less effort.

If you send me the captured commands and replies, I can help decode them.

---

### User

Shouldn't some open source project or documentation exist for all this?

### Claude

Partly. The pieces exist, but nobody has assembled them for a 2004 Prado, and Toyota never published its side. It helps to split the problem into three layers:

- **The K-line transport** is an ISO standard and well covered. Open-source libraries such as muki01's OBD2 K-Line library handle the handshake, packet framing and checksums for ISO 9141 and KWP2000. Your Vgate dongle already does this layer for you, so these matter mainly as reference, or for the ESP32 plan B.

- **Toyota's dialect on top of it** is proprietary and has no official documentation. What's known lives in forum posts, and the init string I gave you earlier is the community's distilled version. The closest thing to readable code I found is an open-source scanner, parhipov/OBDScanner, which says it now reads a Japanese-market Toyota Crown that provides no standard OBD data.

- **The data definitions** (which request returns which sensor, and how to decode it) come from community lists. Toyota's extra data mostly sits under "mode 21" requests. For example, a Prado forum thread lists the mode 21 responses scanned from a 2006 120 Series, plus an injection volume formula for the 1KD-FTV, and OBDLink documents Toyota transmission temperature as mode 21, PID 82. Most of these lists come from later CAN-bus trucks, so treat them as leads to test, not facts about yours.

That's why I'd still do the capture. It tells you which of these community findings apply to your truck, and the lists then help you decode what you captured.

For the Android side, AndrOBD is an open-source ELM327 app whose code shows how to handle the dongle communication.

---

### User

Weird, my ELMScan Toyota does a quite good job on a number of parameters it can read, if I can read all of those I'm good. Is the code for this not open source anywhere? Could we reverse engineer it from the APK_

### Claude

It isn't open source as far as I can find. ELMScan Toyota is a proprietary app, and its developer still seems to be active: it appears to live on as ELMScan JDM Diagnostics, updated in August 2026 and covering Toyotas built from 1998 to 2010. That explains what seems weird: the developer worked the protocol out privately, and that knowledge is the product. If you search, don't be misled by the open-source "ScanTool.net software for ElmScan", which is unrelated generic OBD software.

Decompiling the APK is technically possible, as with most Android apps, but I'd steer away from it. I'm not a lawyer, but EU law draws a line here. A lawful user may observe, study and test how a program functions without the rightholder's permission. Decompilation is only allowed under narrow conditions: it has to serve interoperability of an independently created program with other programs, and the result can't be used to build a substantially similar program. Courts read these exceptions restrictively. Whether "talking to my own car" qualifies is unclear, and lifting the developer's tables out of their app isn't something I'd want to help with.

You don't need it anyway. Everything ELMScan knows about your truck passes through the Bluetooth link while it runs, and recording that falls on the "observe and test" side. One capture session where you open every screen you care about gives you each request and reply. Decoding is then a matter of matching raw bytes to the values on screen, which is usually simple arithmetic, and I can help with that.

It may also be worth emailing the developer. They might share details for a personal project.

---

### User

What's the developer's website?

### Claude

The website given on the old app's Google Play listing is http://elmscansoft.ru/, published under the name ELMScan Software. I couldn't open it from here, so I can't confirm it's still live.

Email is probably the more reliable route. The current app, ELMScan JDM Diagnostics, lists elmscansoft@yandex.ru as its support email, while the old listing gave elmscansoft@gmail.com. I'd use the Yandex address, since that app was last updated in August 2026.

The newer app is also worth installing before you write. It's free on Google Play and is the successor to the one you have, which was removed from Google Play at the end of 2023. It may read more parameters from your truck than the old version does.

---

### User

Should we rather move to my local claude code environment where we could already mockup the android app that will in this first step act as a testing and debugging platform to get to the end result?

### Claude

Yes, this is the right moment to move. What's left can only be settled with the dongle plugged into the truck, and Claude Code can scaffold the project, build it, install it on your phone over adb and read the logs, none of which I can do from here.

Your idea of starting with a test platform is the right first step. I'd build it as a BLE terminal with logging:

1. Scan and connect to the Vgate, and detect which BLE layout it uses.
2. Send the init sequence and any command you type, showing the raw replies.
3. Log everything with timestamps to a file you can share.
4. Later, add a polling loop and a decode table as you work out each parameter.

If you keep the Bluetooth layer, the command layer and the Toyota decoding as separate parts, this tool grows into the final app, and the Android Auto screen goes on top at the end. Google's Desktop Head Unit emulator lets you test that screen at your desk.

The Bluetooth capture of ELMScan is still worth doing, and Claude Code can help you parse the log file.

Claude Code won't see this conversation, so you'll need to carry the context over. Would you like me to write a project brief with everything we've established (dongle, BLE layouts, init string, test plan, architecture) that you can drop in as the starting file?

---

## 22 November 2026

### User

Can this new app be running along the ELMScan Toyota while I use it to display values and record all traffic?

### Claude

Not directly. Android keeps apps isolated, so your app can't see what ELMScan sends or receives, and the dongle's serial link is held by one app at a time. An app built in 2014 almost certainly connects over classic Bluetooth, where a second connection isn't possible at all.

The Bluetooth HCI snoop log I described earlier does exactly this job, though. It is Android itself recording all Bluetooth traffic in the background while ELMScan runs normally, so your new app doesn't need to be involved in the recording.

One correction to my earlier steps: if ELMScan uses classic Bluetooth, the traffic won't appear under the `btatt` filter in Wireshark. Use `btspp` (or `rfcomm`) instead. The log will show which type it is.

So the workflow becomes two alternating sessions:

1. **ELMScan session:** snoop log on, open every screen you care about, and take screenshots of the values.
2. **Extract:** pull the log and let Claude Code turn it into a plain list of requests and replies with timestamps.
3. **Your app session:** send the same requests from your test app and check that the replies decode to matching values under similar conditions, for example a warm engine at idle.

You could have Claude Code add a "replay" feature to the test app that loads the extracted request list and runs through it automatically.

A true live interception is possible in principle, with a second device posing as the dongle and forwarding everything, but it's far more work than the log and gives you nothing extra.

---

### User

Not sure what you are proposing anymore, running the ELMSCAN Toyota app alongside what?

### Claude

Sorry, I made that more confusing than it needed to be. ELMScan runs alongside nothing. You use it on its own, exactly as you do today.

The recording is done by Android itself, not by any app. There is a switch in the phone's Developer options called "Enable Bluetooth HCI snoop log". When it's on, the phone quietly saves all Bluetooth traffic to a file in the background.

So the whole thing is:

1. Turn that switch on.
2. Use ELMScan normally in the truck for a few minutes.
3. Turn the switch off and copy the log file to your computer.

That file contains every command ELMScan sent to the dongle and every reply from the truck.

Your new app comes in later, at a different time. It never runs together with ELMScan. Once you know from the log what ELMScan sends, your app sends the same commands itself and you check that it gets the same answers.

---

### User

where is this log stored then?

### Claude

It's in a protected system folder that you can't browse on the phone itself. On most Android devices that folder is `data/misc/bluetooth/logs`, and on Samsung phones it's `/data/log/bt/`. Your screenshot looks like a Samsung, so expect the second one. Trying to copy the file directly fails with a permission error, so you get it out through a bug report instead:

1. Connect the phone to your computer by USB with USB debugging turned on.
2. Run `adb bugreport mylog` on the computer. This takes a few minutes and creates `mylog.zip`.
3. Unzip it and look for the file in one of these places:
   - `FS/data/log/bt/btsnoop_hci.log` (Samsung)
   - `FS/data/misc/bluetooth/logs/btsnoop_hci.log` (most others)

The file name may include a date and time. If you only find a file called `btsnooz_hci.log` (with a z), the data was filtered out, so check that the setting is on "Enabled" and restart the phone before recording again.

Once you're in Claude Code, it can run the adb command, unpack the zip and find the file for you.

---

## 12 December 2026

### User

can i teleport this conversation into a claude code cli session?

### Claude

Probably not, and I can't confirm it either way for this chat. Teleport is documented for Claude Code cloud sessions, the kind you start at claude.ai/code, in the Code tab of the app, or with `claude --cloud`. Those are tied to a git repository, and this conversation is a regular chat with no repository behind it.

The documented requirements are:

- **Same account:** the CLI must be signed in to the same claude.ai account as the session.
- **Same repository:** you must run the command from a checkout of the repository the session used.
- **Git state:** your local changes are committed or stashed, and the session's branch has been pushed.

You can check in a few seconds: run `claude --teleport` in your terminal, which opens a picker of the sessions you can pull down. If this conversation isn't in the list, it can't be teleported.

Even where teleport works, the earlier messages of a long session arrive only as a summary, and this one is long.

The dependable route is the project brief I mentioned: a `CLAUDE.md` file in your new project folder, which Claude Code reads automatically when it starts. It would carry the dongle details, BLE layouts, init string, capture steps and the app architecture. Want me to write it now?

Source: [Use Claude Code in the cloud](https://code.claude.com/docs/en/claude-code-on-the-web)

---

### User

no it does not work, then create a transcript.md file of this conversation

### Claude

*[Created this file.]*
