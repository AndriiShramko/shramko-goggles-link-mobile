# Android phone to DJI goggles: open source on the gaps (2026-12-13)

What this is: a second research pass for the phone apps, made on 2026-12-13 from public sources and read-only GitHub
API calls. It fills the gaps of the first pass of 2026-12-11 (summarised in [docs/plan.md](../plan.md)). **Nothing
here was run on goggles or phones by us.** Every claim about a third-party project is its author's claim. The same
facts as data, each with its source, the date read and a confidence: [android-to-goggles-2026-12-13.json](android-to-goggles-2026-12-13.json).
The route we chose from it is in [docs/plan.md](../plan.md#route-to-the-first-android-picture-in-goggles).

## 0. Update the same evening: Goggles 3 first, on an ordinary cable

The maintainer moved DJI Goggles 3 to the front of the route and asked for a solution with an ordinary USB-C to USB-C
cable, no OTG adapter. A short second pass (facts `D-F1` to `D-F8` in the JSON) found:

- **A phone has been the host of a Goggles 3 once, in public.** In
  [goggles-bridge's Goggles 3 notes](https://github.com/Ammaar-Alam/goggles-bridge/blob/main/docs/research/GOGGLES3.md)
  (test of 2026-11-08, firmware 01.00.08.00) an Android 16 phone was host and power source with the goggles' menu
  setting "OTG Wired Connection" on; the goggles showed the same USB interfaces as on a PC, and no accessory mode. The
  cable is not stated. Role swaps asked by the phone (`dumpsys usb set-port-roles`) failed both ways.
- **DJI names that setting** for N3 ("OTG Wired Connection to Mobile Device", to be turned off when not connected) and
  a "USB-C to USB-C data cable" for phones with Goggles 3; which of the Goggles 3's USB-C ports is meant is not stated.
- **The order of steps matters on the goggles' side.** The main project's reading of the goggles' own logs
  ([docs/STATUS.md](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/docs/STATUS.md#why-120-exists)):
  switched on with nothing plugged in, the port becomes host after about 13 s and stays host; switched on with the
  cable already in to a PC, it is a device. On a Mac, Goggles 2 took the host role on a C-to-C cable.
- **g3-console says nothing about the cable** beyond "double-ended Type-C"; its code only looks for the goggles in
  Android's device list. No field report anywhere.
- **An app can tell host from device without special permission:** a device with vendor `0x2ca3` in
  `UsbManager.getDeviceList()` means the phone is host; the sticky `USB_STATE` broadcast carries `host_connected`.

So the first step is a read-only check on real goggles: "OTG Wired Connection" on and off, goggles first and cable
first ([g3-plain-cable-check](../tasks/g3-plain-cable-check.md)). Then two code tasks without goggles:
[g3-duml-kotlin](../tasks/g3-duml-kotlin.md) and [g3-usb-handshake](../tasks/g3-usb-handshake.md).

## 1. What the first research and the first 14 tasks missed

**Kept, still true:** for Integra and Goggles 2, the goggles in DJI Virtual Flight are the USB host and the phone is an
Android Open Accessory (AOA); Goggles 3 has no Virtual Flight and needs the main project's chain (service mode, ADB,
our receiver); Android WebView has no WebUSB, so device code is native; the screen-capture rules; the iPhone verdict;
the license table.

**Missing or out of date:**

1. **Open Android code for Integra and Goggles 2 appeared.** Hours after the first research, the author of the
   voc-poc#15 proof of concept answered our umbrella task: [YMirror](https://github.com/YLabs-FPV/YMirror) is public
   (GPL-3.0, Kotlin, Android 10 and later), "pretty stable" on Integra in his testing, and he offered to lead the
   Goggles 2 / Integra track. A second app, [devilcg/goggles2-android-bridge](https://github.com/devilcg/goggles2-android-bridge)
   (GPL-3.0, started 2026-12-05), sends a test pattern, the phone camera or an analog receiver into Goggles 2 over the
   same mode. The plan and task #12 still treated this route as new work.
2. **An Android app for Goggles 3 exists.** [lingxin14520/g3-console](https://github.com/lingxin14520/g3-console)
   (AGPL-3.0, started 2026-12-07) has an `android-app/` that, per its code, enables ADB over USB, runs its own ADB
   client, starts natartos and casts the screen. It breaks two of our rules (part 3).
3. **DJI Goggles N3 was not researched.** Part 4.
4. **Goggles 3 from a phone as USB host: no practical data** in the first pass (one public test found the same
   evening, part 0), and one assumption in our open PR #16 is the wrong way round (part 3).
5. **No way to test the Goggles 3 chain without goggles.** The main project's loopback test already has a stand-in
   receiver, and any Android phone with USB debugging can stand in for the goggles' adbd.
6. **Tasks too big or vague for an agent:** #11 (the whole Goggles 3 chain in one task), #12 (ignores YMirror), #9
   (mixes phone code with a PC checker), #10 (only the USB-host case). No task for trying the existing apps, the AOA
   guard in Kotlin, the Eyepiece sender, ADB over Android USB host, or N3.
7. **New tasks wait on a cap.** The maintainer's accounts open at most 5 issues a day and 15 a week; this week is used
   up, so new tasks are files in [docs/tasks/](../tasks/README.md) for now.

## 2. What exists per goggles model

| Goggles | Route | Open phone code | State (per authors; not tested by us) |
|---|---|---|---|
| Integra | Virtual Flight: goggles host, phone accessory (AOA) | YMirror (GPL-3.0) | author: stable on his Integra |
| Goggles 2 | the same | YMirror; devilcg/goggles2-android-bridge (GPL-3.0) | devilcg: one phone (Android 16) on Goggles 2 |
| Goggles 3 | phone as USB host, service mode, ADB, receiver | lingxin14520/g3-console (AGPL-3.0) | claims only; JPEG to a frame-buffer receiver, not our Eyepiece receiver |
| N3 | like Goggles 3 plus an unsolved host question | none for phone-to-goggles; 1Basco/openfpvcast (MIT) receives video *from* N3 | PC-to-N3 picture shown on old firmware only |

## 3. Details

**Integra and Goggles 2 (YMirror).** Read from its source: the app answers DJI's accessory request
(`com.dji.logiclink`, also `WM160` and `com.dji.link`), captures the screen with MediaProjection at 1920x1080,
encodes with MediaCodec (High profile, no B-frames, a keyframe every second, default 16 Mbps) and sends DUML video
packets; the user opens More > DJI Virtual Flight on the goggles. Against the main project's guard
(`orchestrator/bridge_goggles2.py`) it has **no packet allowlist, no model check before video and no frame-size
cap**, checks no NAL types, and sends two queries outside our four packet templates. Two open conflicts:
- *Frame size.* YMirror's protocol notes say the Android route has no size limit; goggles-bridge's tests on the PC
  route saw large keyframes turn the goggles' screen black until a power cycle, which is why the main project caps
  frames at 56,000 bytes. Until a lab run under a cap says otherwise, our app keeps the cap.
- *Cable.* YMirror says a USB-C to USB-C cable works; devilcg says it fails on Goggles 2 and an adapter on the goggles
  is needed. DJI's own advice is an OTG adapter on the goggles' side.

License: YMirror and devilcg are GPL-3.0 without "or later" wording, like goggles-bridge (GPL-3.0-only). GPLv3
section 13 lets us combine them with our AGPL-3.0-or-later code; copied files keep GPL-3.0-only headers and the
author's copyright line and go into `NOTICE`, and an APK that contains them is under AGPL-3.0 version 3. The
alternative is our own Kotlin written from the protocol description, with credit.

**Goggles 3 from a phone.** The PC program's chain has 13 steps (in the JSON and in task #11): pick the goggles by
bus name, identity request (only `zv902` continues), tinkerglass guard, handshake, the single service-mode packet,
wait for ADB, model check, prepare `/vendor/natartos` (skippable when the PC program prepared the goggles once and
the files' SHA-256 match), start the receiver, forward TCP 42420, stream in the Eyepiece protocol, stop.
- *Cable.* DJI's wired setup for Goggles 3 and DJI Fly puts the OTG adapter **on the goggles**, so in DJI's own link
  the goggles are the host. Our route needs the opposite. What a C-to-C cable or an adapter on the phone's end gives
  is not published. Open PR #16 assumes the adapter on the phone makes the phone the host: that is exactly the case
  still to test, and its probe cannot tell "goggles are host" from a charge-only cable or a refused permission.
- *g3-console.* Useful as a cross-check (DUML on the bulk interface with OUT endpoint 4 and IN endpoint 5; an ADB
  client in Kotlin), but it carries a list of candidate command ids 0x60-0x6F where our rules allow exactly one
  (0x64), and it sends JPEG frames to its own receiver. Read it; do not copy it blindly.
- *ADB library.* [Kadb](https://github.com/flyfishxu/Kadb) (Apache-2.0, Kotlin, maintained) talks to adbd through the
  Android USB host API and has a TCP forward. dadb needs an adb server; libadb-android is TCP only; AdbLib has no USB
  channel; Easycontrol is stale. Kadb is the choice, with our own DUML code ported from the main project's `duml.py`.
- *Encoder.* Android exposes B-frames off, keyframe interval, header prepend and low latency mode, but no slice-count
  key, and AUD is not guaranteed: the app inserts the AUD itself and counts slices per picture.
- *Wi-Fi.* Goggles 3 shares its live view to DJI Fly over Wi-Fi; no public source shows a network a phone could use
  to reach our receiver.

**N3.** Same USB id `2ca3:0020` as Goggles 3 and Integra (device id `zv300`). No Virtual Flight: in DJI Fly's cable
link the N3 is the host and sends its own camera view *to* the phone (that is what openfpvcast receives). Root, and
with it a PC-to-N3 picture, was shown through a stock service (LAP87/OpenDJI, MIT; E420Z's N3 app,
AGPL-3.0-or-later; the main project's experimental N3 tools) on firmware up to 01.00.09.00, plus one owner report on
01.00.04.00; firmware 01.00.11.00 and 01.00.13.00 refuse that step. Nobody has shown a phone as USB host to an N3.
**Verdict: N3 comes last** and follows the main project's N3 work.

## 4. Projects and licenses (new this pass)

| Project | License | Use for us |
|---|---|---|
| [YLabs-FPV/YMirror](https://github.com/YLabs-FPV/YMirror) | GPL-3.0 | base of the Integra / Goggles 2 route; code with GPL-3.0-only headers |
| [devilcg/goggles2-android-bridge](https://github.com/devilcg/goggles2-android-bridge) | GPL-3.0 | second reference for Goggles 2; tester target |
| [lingxin14520/g3-console](https://github.com/lingxin14520/g3-console) | AGPL-3.0 | Goggles 3 cross-check by reading; no scan code |
| [flyfishxu/Kadb](https://github.com/flyfishxu/Kadb) | Apache-2.0 | ADB over Android USB host (dependency, credited) |
| [LAP87/OpenDJI](https://github.com/LAP87/OpenDJI) | MIT | N3 and Goggles 3 facts |
| [E420Z/DJI-GOGGLE-N3-ADB-ROOT-SHELL-APP](https://github.com/E420Z/DJI-GOGGLE-N3-ADB-ROOT-SHELL-APP) | AGPL-3.0-or-later | N3 facts |
| [ArmasF31/dji-goggles-n3-pc-stream](https://github.com/ArmasF31/dji-goggles-n3-pc-stream) | MIT | N3 facts (PC to N3, built on OpenDJI and the main project) |
| [1Basco/openfpvcast](https://github.com/1Basco/openfpvcast) | MIT | N3 to phone (the reverse direction); AOA code reference |

The full list with dates and stars is in the JSON.

## 5. Unknowns and the smallest safe test for each

| Unknown | Smallest safe test | Task |
|---|---|---|
| Which phones work with YMirror / devilcg on Integra and Goggles 2 | owners run the apps as they are and report | [test-integra-phone-apps](../tasks/test-integra-phone-apps.md) |
| C-to-C or an OTG adapter on the goggles for Virtual Flight | same phone, both cables | the same |
| Does the AOA route have a frame-size limit | not by testers: the cap stays until the maintainer's lab answers it under our guard, after a goggles-safety review | [#12](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/12) |
| Who is USB host: phone with Goggles 3 or N3, per cable | read-only listing on the phone | [#5](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/5), [n3-phone-usb-look](../tasks/n3-phone-usb-look.md) |
| Does Goggles 3's adbd ask a phone for its key | goggles put in service mode by the PC program; the phone only connects and reads | [#11](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/11) |
| Does starting the receiver on prepared goggles need the PC program's SELinux and `/vendor` steps again | answer from the main project's code in the design note | [#11](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/11) |
| One slice and one reference frame from phone encoders | record to a file and run `tools/check_h264.py` | [#9](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/9), [check-h264](../tasks/check-h264.md) |

Found a mistake or a newer source? Task [research-check](../tasks/research-check.md) is for exactly that.
