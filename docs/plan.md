# Plan: Shramko Goggles Link for Android and for iPhone

State: **M0, prototype UI. Nothing streams from our apps yet and nothing is tested on goggles by us.** This page is
the map for people and their AI agents: the goal, the two ways, the route to the first Android picture in goggles,
the architecture, the milestones with their tasks, what we reuse and whom we credit. Tasks are issues of this
repository and, while the cap on new issues lasts, files in [docs/tasks/](tasks/README.md); all of them by level are in
[docs/tasks/README.md](tasks/README.md) and in [the umbrella task](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1).

## Goal

Start a game or any app on your phone and see it in your DJI goggles. Order, set by the maintainer on 2026-12-13:
**DJI Goggles 3 first, from an Android phone on an ordinary USB-C to USB-C cable** (no OTG adapter); DJI Goggles
Integra (Goggles 2, experimental, on the same route) alongside, led by the author of the open Android app for it; DJI
Goggles N3 last. N3 is not supported on a PC either, and phone support for it follows the N3 work of the main project.
Why this order: [the route](#route-to-the-first-android-picture-in-goggles). Two apps, "Shramko Goggles Link for Android" and "Shramko Goggles
Link for iPhone", share one UI and one list of our projects, so a person who installs one of them sees the whole
family of tools for DJI goggles and how to join each.

The people goal: at least 100 contributors with code who keep developing these apps. Every task is written for two
audiences: people who do not program but have an AI agent (a ready prompt, a check list, how to ask for help) and
programmers (entry points, done criteria, the hard parts).

## The two ways

**A. Cable from the phone to the goggles.** The phone talks to the goggles itself.

- *Goggles 3*: the phone is the USB host, as a PC is today. It has to do the main project's whole Goggles 3 chain:
  identify the goggles, switch on their service mode (temporary root), reach ADB, have our receiver on the goggles,
  forward its TCP port and stream to it. Each piece exists on a PC; nobody has shown the whole chain on a phone.
  Cable: we want an ordinary USB-C to USB-C cable. One public test (goggles-bridge, 2026-11-08) had an Android phone
  as the host of a Goggles 3 with the goggles' menu setting "OTG Wired Connection" on; the cable is not stated. The
  goggles' own logs in the main project show that the order matters too: switched on with nothing plugged in, their
  port becomes host after about 13 s. Stage M3.0 below tests both on our goggles. Also open: whether the goggles' ADB
  asks a new host for a key. A first Android app for this chain exists (lingxin14520/g3-console, AGPL-3.0), but it breaks
  two of our rules (it scans command ids, and sends JPEG to its own receiver): read it, do not copy it.
- *Integra and Goggles 2*: the other way round. In DJI Virtual Flight the goggles are the USB host and the phone is
  a USB accessory (Android Open Accessory, accessory "DJI / com.dji.logiclink"); the phone sends DUML video packets.
  This is how DJI's own Android Virtual Flight app streams into these goggles (DJI lists an OTG cable plus a data
  cable). DJI ended maintenance of that app on 2024-03-21, so later firmware may drop the mode. Open Android code
  for this route exists: [YMirror](https://github.com/YLabs-FPV/YMirror) (GPL-3.0; its author reports it stable on
  Integra) and [goggles2-android-bridge](https://github.com/devilcg/goggles2-android-bridge) (GPL-3.0; Goggles 2).
  Neither has our guard (packet allowlist, model check, frame-size cap). Not tested by us.
- *iPhone*: iPhone apps cannot talk to arbitrary USB devices. External Accessory works only with MFi accessories,
  and the accessory maker decides which apps may talk to it; DriverKit exists on iPads with M-series chips, not on
  iPhone. So the iPhone app starts with way B; the cable is a research task.

Naming note: the main project's `docs/ARCHITECTURE.md` calls the Integra route "path A" and the Goggles 3 route
"path B". Here A and B mean cable and computer.

**B. Through a computer.** The phone's screen is shown on a PC or Mac, and Shramko Goggles Link streams that screen
to the goggles. Android: [scrcpy](https://github.com/Genymobile/scrcpy) over USB or Wi-Fi (USB debugging on).
iPhone: AirPlay to the Mac's own AirPlay Receiver (macOS Monterey or later on supported Macs) or to an AirPlay
receiver on Windows or Linux such as [UxPlay](https://github.com/FDH2/UxPlay); wired on a Mac, the iPhone screen can
also be shown by QuickTime Player. No new code may be needed, only guides and tests by people with goggles. Not
tested by us.

## Route to the first Android picture in goggles

Decided on 2026-12-13 from [the research of that day](research/android-to-goggles-2026-12-13.md) (data with sources:
[JSON](research/android-to-goggles-2026-12-13.json)). Nothing below has been run on goggles by us yet.

**Goggles 3 first** (the maintainer's order since 2026-12-13, evening). Three reasons:

1. The maintainer has an Android phone and Goggles 3 on the desk, so every merged step can be checked on hardware in
   the maintainer's lab at once (the lab steps are listed under the table).
2. The whole chain already runs on Goggles 3 from a PC in the main project, live-tested release after release: every
   step and its safety rule exists in code (`orchestrator/duml.py`, `goggles_usb.py`, `service_mode.py`,
   `deploy_goggles3.py`). The phone repeats those steps; it does not invent new ones.
3. An ordinary cable looks possible: a phone has been the host of a Goggles 3 in one public test, with the goggles'
   "OTG Wired Connection" setting on, and DJI itself names a USB-C to USB-C data cable for phones.

Risks: the phone does what the PC program does to the goggles (service mode, which is a temporary root, and the
receiver start, which today also sets SELinux permissive and remounts `/vendor`), so there are more ways to leave the
goggles in a bad state than on the Integra route; every such step is level `pro` and needs a goggles-safety review.
Whether the main project's watchdog on the goggles restores them when the phone, not a PC, goes away is not checked.
Which settings and order make the phone the host is checked in M3.0 before any code meets goggles.

**Integra and Goggles 2 alongside.** Nothing is installed or changed on these goggles (DJI's own Virtual Flight mode
takes the video), open Android code exists ([YMirror](https://github.com/YLabs-FPV/YMirror), whose author reports it
stable on Integra and offered to lead this track), and the main project's PC route already has the guard
(`orchestrator/bridge_goggles2.py`) to port. Risks: later firmware may drop Virtual Flight; whether the phone route
needs the frame-size cap is unknown, so the cap stays until a lab run answers it.
**N3 last:** no Virtual Flight, root only on old firmware, and no phone-as-host code anywhere.

| Stage | Goggles | Done means | Tasks | Who | Level |
|---|---|---|---|---|---|
| M3.0 | Goggles 3 | Which side is the USB host on an ordinary USB-C to USB-C cable, with the goggles' "OTG Wired Connection" on and off, goggles first or cable first; read-only, nothing sent | [g3-plain-cable-check](tasks/g3-plain-cable-check.md), [AndriiShramko/shramko-goggles-link-mobile#5](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/5) | maintainer's lab first, then testers | 20$-chat; core |
| M3.1 | Goggles 3 | Goggles found by bus name, read-only; the app's USB screen also says whether the phone is host or device | [AndriiShramko/shramko-goggles-link-mobile#10](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/10) | contributors | agent-200 |
| M3.2 | none | Test bed and Kotlin ports: the Goggles 3 DUML packets and their send gate, a fake receiver on a PC, the Eyepiece sender in Kotlin that passes it, ADB from phone to phone with Kadb | [g3-duml-kotlin](tasks/g3-duml-kotlin.md), [fake-receiver](tasks/fake-receiver.md), [eyepiece-sender](tasks/eyepiece-sender.md), [adb-usb-host](tasks/adb-usb-host.md) | contributors | agent-200, agent-100 |
| M3.3 | Goggles 3 | The phone reads the goggles' identity (one packet, after review); design note for the rest of the chain, reviewed; g3-console compared with our rules | [g3-usb-handshake](tasks/g3-usb-handshake.md), [AndriiShramko/shramko-goggles-link-mobile#11](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/11) (part 1), [g3-console-review](tasks/g3-console-review.md) | contributors; pro | agent-200, pro, agent-100 |
| M3.4 | Goggles 3 | Service mode, ADB, receiver start and stream from the phone, after approval; first on goggles the PC program prepared once | [AndriiShramko/shramko-goggles-link-mobile#11](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/11) (part 2) | pro, maintainer's review | pro |
| M3.5 | Goggles 3 | Live checks by the maintainer's lab, then testers; an experimental APK, still a prototype | [AndriiShramko/shramko-goggles-link-mobile#11](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/11) | maintainer's lane, testers | core |
| M2.2 | none (both routes) | Android app shell, APK built in CI | [AndriiShramko/shramko-goggles-link-mobile#7](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/7) | contributors | agent-200 |
| M2.3 | none (both routes) | Screen capture and encoder to a file that passes `tools/check_h264.py` for both routes | [AndriiShramko/shramko-goggles-link-mobile#9](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/9), [check-h264](tasks/check-h264.md) | contributors | agent-200, agent-100 |
| M2.1 | Integra, Goggles 2 | Owners ran YMirror and goggles2-android-bridge as they are and reported phones, firmware, cables; one lab run of YMirror built from source at a pinned commit | [test-integra-phone-apps](tasks/test-integra-phone-apps.md); lab run | testers; maintainer's lane | 20$-chat; core |
| M2.4 | none (JVM tests) | Kotlin port of the Virtual Flight guard: allowlist, model gate, frame cap | [aoa-guard](tasks/aoa-guard.md) | contributors | agent-200 |
| M2.5 | Integra, Goggles 2 | Design note reviewed; our app answers the accessory and sends only through the guard; YMirror's transport reused with its GPL-3.0 headers or rewritten from the protocol | [AndriiShramko/shramko-goggles-link-mobile#12](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/12) | YMirror's author if he leads the track, else the maintainer's lane | pro, core |
| M2.6 | Integra, Goggles 2 | Goggles-safety review approved; live checks on Integra, then Goggles 2; an experimental APK, still a prototype | [AndriiShramko/shramko-goggles-link-mobile#12](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/12) | maintainer's lane, testers | core |
| M5.1 | N3 | Read-only look: who is the USB host with an N3 | [n3-phone-usb-look](tasks/n3-phone-usb-look.md) | testers | 20$-chat |
| M5.2 | N3 | Follows the main project's N3 work | later | | |

M2.2, M2.3, M2.4, M3.1, M3.2 and the design note of M3.3 can all start today and in parallel; M3.0 needs only
goggles, a phone and a cable. **Core lane:** the maintainer's own agents take the stages marked "core" (lab runs and
live checks need the maintainer's goggles and are never run by contributors' agents). If a stage on the core path has
no taker, the maintainer's lane does it and says so in the task first, so nobody works on the same thing twice.
Everything that sends to goggles is level `pro` and needs a separate goggles-safety review.

**How work reaches the goggles.** Contributors and their agents write and test code without goggles; the maintainers
review it, merge it, build the APK from that commit in CI and check it on the lab's Android phone and Goggles 3. Each
lab step starts only when the code it needs is merged and reviewed, and its result is written into the task:

1. M3.0: the cable check, read-only, by hand ([g3-plain-cable-check](tasks/g3-plain-cable-check.md)). Possible today.
2. After [#7](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/7) and [#10](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/10): the debug APK lists the goggles by bus name and says whether the phone is the host.
3. After [g3-duml-kotlin](tasks/g3-duml-kotlin.md) and [g3-usb-handshake](tasks/g3-usb-handshake.md) and their
   goggles-safety review: "Read identity" on the lab's goggles (one packet).
4. After the design note of [#11](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/11) is approved: service mode and ADB from the phone, then the receiver and the stream,
   each first on the lab's goggles, one step per run, with the main project's way back to the stock state ready.

## Architecture

```
 phone                                                   goggles
 +---------------------------------------------+
 | ui/ (HTML + CSS + JS, same on both phones)   |
 |   |  small message bridge (JSON)             |
 | native shell (Kotlin / Swift)                |
 |   capture: MediaProjection / ReplayKit       |
 |   encode:  MediaCodec / VideoToolbox (H.264) |
 |   transport per goggles model:               |
 |     Goggles 3: USB host -> ADB -> TCP 42420 -+--> our receiver (Eyepiece protocol)
 |     Integra, Goggles 2: USB accessory (AOA) -+--> DJI Virtual Flight (DUML video)
 +---------------------------------------------+
 way B: phone -> scrcpy / AirPlay -> PC or Mac running Shramko Goggles Link -> goggles
```

**Shared UI.** `ui/` is plain HTML, CSS and JavaScript with no framework, no build step and no npm; it runs in any
browser as a clickable prototype and becomes the UI of both apps. Strings in `ui/i18n/<lang>.json`, our projects in
`ui/ecosystem.json` (format in `ui/README.md`).

**Native shells.** Android: a WebView that serves `ui/` from the app's assets through `WebViewAssetLoader`, or
Capacitor. iPhone: a `WKWebView` with read access to the folder, or Capacitor. The page never touches devices:
Android WebView has no WebUSB, and iPhone has no USB access for apps at all. Everything device-side is native code
behind a small bridge. Proposed shape, to be settled in the shell tasks: the page posts
`{"cmd": "<name>", "args": {...}}` and receives `{"event": "<name>", "data": {...}}`; first commands `status`,
`detect`, `start`, `stop`; the page shows only what the native side reports.

**Capture and encoding.** Android: `MediaProjection` (the user agrees before each session; Android 14+ needs a
foreground service of type `mediaProjection` and a fresh consent token each time; Android 15 shows a status bar chip
and stops on lock) into `MediaCodec` H.264. iPhone: a ReplayKit broadcast upload extension (screen of any app) into
VideoToolbox H.264. The stream is H.264 Annex-B, one access unit per frame, split at AUD.

**Transport, Goggles 3.** What a phone must do is in the main project (all read-only references; nothing to copy
blindly): `orchestrator/goggles_usb.py` `detect()` (identity request `00/ff`, Goggles 3 answers `zv902`; anything
else is refused) and `enable()`; `orchestrator/duml.py` `enable_plan()`; `orchestrator/service_mode.py` `reach()`;
`orchestrator/tinkerglass_guard.py` (stop on goggles that run tinkerglass); `orchestrator/deploy_goggles3.py`
`deploy()` (the receiver files, SHA-256 checks, `adb forward tcp:42420`); the stream format in
`eyepiece-pc/ep_protocol.py` (8-byte header, `EP_STREAM` before video, `EP_VIDEO` with one Annex-B access unit,
`EP_NEEDKEY` asks for a keyframe), `eyepiece-pc/annexb.py`, and `eyepiece-pc/selftest.py --source test` (a test
source a phone can imitate without goggles). The encoder must follow "Encoder requirements" in the main project's
`docs/ARCHITECTURE.md` (exactly 1920x1080, no B-frames, one reference frame, one slice per frame, regular keyframes);
a phone hardware encoder has to be checked against that list (Android offers no key for one slice per frame, and
does not promise an AUD: the app inserts the AUD and counts slices). A first phone version should not redo the
receiver deploy: it can require that the PC program prepared the goggles once (the files' SHA-256 match), and do only
service mode, ADB and the stream. Open: whether starting the receiver needs the PC program's SELinux and `/vendor`
steps again. ADB on the phone: [Kadb](https://github.com/flyfishxu/Kadb) (Apache-2.0, Android USB host, TCP forward);
the DUML part is ported from the main project's `duml.py`: exactly one service-mode packet, never a scan of command
ids. Without goggles: `adb reverse tcp:42420 tcp:42420` to a fake receiver on a PC, and a second Android phone in place
of the goggles' adbd.

**Transport, Integra and Goggles 2.** Spec: goggles-bridge `docs/PROTOCOL.md` and `docs/research/MOBILE_PROTOCOL.md`
(Android AOA send chain, V2 packet layout). Our guard in the main project, `orchestrator/bridge_goggles2.py`, sends
only whole packets from an allowlist and stops on the first oversized frame: in goggles-bridge's tests, large
keyframes froze the goggles or turned the picture black until a power cycle, so the phone encoder needs a hard cap on
frame size. A phone version re-implements that allowlist; it is not a free-form sender. Open Android code for this
route: YMirror (MediaProjection at 1920x1080, MediaCodec, DUML video over the accessory). Our app takes its
transport, or rewrites it from the protocol, behind a Kotlin port of the guard (allowlist of four packet templates,
identity gate for Integra and Goggles 2, 56,000-byte frame cap with drop, keyframe resync and stop rules).

## Milestones

Each milestone lists its tasks (issues) and what "done" means. No dates.

| Milestone | Done means | Tasks |
|---|---|---|
| **M0 Prototype UI** (this repository's start) | Six screens, four languages, `ecosystem.json`, banner "Prototype: does not stream yet", CI check green | done; polish: [AndriiShramko/shramko-goggles-link-mobile#6](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/6), [AndriiShramko/shramko-goggles-link-mobile#4](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/4) |
| **M1 Way B guide and community tests** | Step-by-step guides for Android and iPhone through a computer, and at least one report per goggles model from people who tried | [AndriiShramko/shramko-goggles-link-mobile#2](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/2), [AndriiShramko/shramko-goggles-link-mobile#3](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/3) |
| **M3 Android to Goggles 3 over an ordinary USB-C cable** (stages M3.0-M3.5; first in order since 2026-12-13) | The cable check answered; an APK finds Goggles 3 by bus name read-only, then (after the goggles-safety review) reaches service mode and ADB and streams to our receiver; checked live by testers | [g3-plain-cable-check](tasks/g3-plain-cable-check.md), [AndriiShramko/shramko-goggles-link-mobile#5](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/5), [AndriiShramko/shramko-goggles-link-mobile#10](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/10), [g3-duml-kotlin](tasks/g3-duml-kotlin.md), [g3-usb-handshake](tasks/g3-usb-handshake.md), [fake-receiver](tasks/fake-receiver.md), [eyepiece-sender](tasks/eyepiece-sender.md), [adb-usb-host](tasks/adb-usb-host.md), [g3-console-review](tasks/g3-console-review.md), [AndriiShramko/shramko-goggles-link-mobile#11](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/11) |
| **M2 Android to Integra and Goggles 2** (stages M2.1-M2.6) | An APK that wraps `ui/`, captures the screen and, as a USB accessory in DJI Virtual Flight, sends only allowlisted packets with a frame-size cap; goggles-safety review; checked live on Integra | [test-integra-phone-apps](tasks/test-integra-phone-apps.md), [AndriiShramko/shramko-goggles-link-mobile#7](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/7), [AndriiShramko/shramko-goggles-link-mobile#9](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/9), [check-h264](tasks/check-h264.md), [aoa-guard](tasks/aoa-guard.md), [AndriiShramko/shramko-goggles-link-mobile#12](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/12) |
| **M4 iPhone through a computer** | iPhone app that wraps `ui/` (unsigned CI build), a broadcast extension, and the computer side that receives the phone's stream; the cable question answered by research | [AndriiShramko/shramko-goggles-link-mobile#8](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/8), [AndriiShramko/shramko-goggles-link-mobile#14](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/14), [AndriiShramko/shramko-goggles-link#287](https://github.com/AndriiShramko/shramko-goggles-link/issues/287) (main project), [AndriiShramko/shramko-goggles-link-mobile#13](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/13) |
| **M5 N3** | Read-only look first; then the phone follows the main project's N3 work | [n3-phone-usb-look](tasks/n3-phone-usb-look.md) |
| **M6 Packaging and stores** | Signed builds, store listings (Google Play, App Store, F-Droid if possible), privacy texts, update path | later tasks |

Cross-project: [AndriiShramko/shramko-goggles-link#288](https://github.com/AndriiShramko/shramko-goggles-link/issues/288) (main project) publishes `ecosystem.json` next to `community.json` on the main
project's `update-feed` branch and shows it in the Windows program.

## Place in the roadmap

The phone apps start after the main project's 1.6.9 and do not block it. They share codec and transport knowledge
with the main project's research on the goggles' picture to a PC or phone
([#229](https://github.com/AndriiShramko/shramko-goggles-link/issues/229)) and its local-network sharing task
([#280](https://github.com/AndriiShramko/shramko-goggles-link/issues/280)): an Android encoder and a USB transport
written here are meant to serve both directions. N3 comes last and follows the main project's N3 work.

## Safety

The rules are in [warnings.md](warnings.md) and the main project's
[safety rules](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/CONTRIBUTING.md#safety-rules-do-not-break-these):
never `/system`; device writes only to `/vendor/natartos/` and `/data/local/tmp/`, atomic, SHA-256 before and after;
identify the model before any changing command; select goggles only by name on the USB bus (Goggles 3 and Integra
share VID:PID 2ca3:0020); one client per goggles (if the PC program or another app holds them, stop and say so); no
reboot, `setprop`, `setenforce`; stop through the app's own exit. Every task that sends
anything to goggles is level `pro` and needs a goggles-safety review before merge.

## Reuse and credit

Open code is reused with credit; its license header stays and it goes into `NOTICE` and `CONTRIBUTORS.md`. Licenses
were read on 2026-12-11; the rows from YMirror down on 2026-12-13. GPL-3.0-only code (goggles-bridge, YMirror,
goggles2-android-bridge) may be combined with ours under GPLv3 section 13: copied files keep their GPL-3.0-only header
and copyright line, and an APK that contains them is under AGPL-3.0 version 3.

| Project | License | What for | Can we reuse code |
|---|---|---|---|
| [natartos](https://github.com/grom-labs/natartos), [toolya](https://github.com/grom-labs/toolya) (grom-labs) | AGPL-3.0 | Goggles 3 receiver; enabling ADB on Goggles 3 | yes; toolya's enable method scans command ids until the goggles drop off USB: check it against our safety rules first |
| [goggles-bridge](https://github.com/Ammaar-Alam/goggles-bridge) (Ammaar-Alam) | GPL-3.0-only | Integra / Goggles 2 protocol, DJI Android AOA research | yes with care: copied files stay GPL-3.0-only with their headers |
| [DigiView-Android](https://github.com/fpvout/DigiView-Android) (fpvout / D3VL) | MIT | Android USB host access to DJI goggles | yes |
| [ya-webadb (Tango)](https://github.com/yume-chan/ya-webadb) (Simon Chan) | MIT | ADB over WebUSB in Chrome for Android; ADB reference | yes (not inside Android WebView) |
| [AdbLib](https://github.com/cgutman/AdbLib) | BSD-3-Clause | Java ADB protocol (a USB channel must be written) | yes |
| [dadb](https://github.com/mobile-dev-inc/dadb) | Apache-2.0 | Kotlin ADB client, reference | yes |
| [Easycontrol](https://github.com/mingzhixian/Easycontrol) | GPL-3.0 | ADB from an Android phone over a cable, reference | yes |
| [scrcpy](https://github.com/Genymobile/scrcpy) | Apache-2.0 | way B on Android (linked, not bundled); MediaCodec settings | yes |
| [UxPlay](https://github.com/FDH2/UxPlay) | GPL-3.0 | way B on iPhone with Windows or Linux (linked, not bundled) | linked only |
| [quicktime_video_hack](https://github.com/danielpaulus/quicktime_video_hack) | MIT | wired iPhone screen on macOS / Linux | yes |
| dji_protocol, ADB-OTG, dji-goggles3-display-unit | no license | facts and ideas only | **no code** |
| DJI Virtual Flight app | proprietary | interoperability facts only | **no code** |
| [YMirror](https://github.com/YLabs-FPV/YMirror) (YLabs-FPV) | GPL-3.0 | Android to Integra and Goggles 2 over Virtual Flight: base of M2 | yes with care, as goggles-bridge |
| [goggles2-android-bridge](https://github.com/devilcg/goggles2-android-bridge) (devilcg) | GPL-3.0 | second Android reference for Goggles 2; tester target | yes with care |
| [g3-console](https://github.com/lingxin14520/g3-console) (lingxin14520) | AGPL-3.0 | Android to Goggles 3: cross-check by reading | facts only until reviewed; never its command-id scan |
| [Kadb](https://github.com/flyfishxu/Kadb) (flyfishxu) | Apache-2.0 | ADB over Android USB host, TCP forward | yes, as a dependency |
| [OpenDJI](https://github.com/LAP87/OpenDJI) (LAP87) | MIT | N3 and Goggles 3 facts | yes |
| [DJI-GOGGLE-N3-ADB-ROOT-SHELL-APP](https://github.com/E420Z/DJI-GOGGLE-N3-ADB-ROOT-SHELL-APP) (E420Z) | AGPL-3.0-or-later | N3 facts | facts only |
| [dji-goggles-n3-pc-stream](https://github.com/ArmasF31/dji-goggles-n3-pc-stream) (ArmasF31) | MIT | N3 facts (PC to N3) | facts only |
| [openfpvcast](https://github.com/1Basco/openfpvcast) (1Basco) | MIT | N3 to a phone (the reverse direction); accessory code reference | yes |

## People we invite

Authors of the projects above, asked to review, advise or lead a track, with credit: Yaros (YarosMallorca; published
YMirror on 2026-12-11 and offered in the umbrella task to lead the Integra and Goggles 2 track), Ammaar Alam
(goggles-bridge), Simon Chan (yume-chan, ya-webadb), MyMindWorld (natartos, toolya), Joonas Trussmann (j005u, fpv-wtf),
danielpaulus (quicktime_video_hack), and the authors of goggles2-android-bridge, g3-console, Kadb, OpenDJI and
openfpvcast. The invitations are posted by the maintainer. A track lead designs and reviews; merges stay with the
maintainer.

## Open questions

1. Phone plus Goggles 3 on an ordinary USB-C to USB-C cable: which goggles setting ("OTG Wired Connection") and
   which order of steps make the phone the USB host? One public test says the setting does it; not checked by us.
   ([g3-plain-cable-check](tasks/g3-plain-cable-check.md), [AndriiShramko/shramko-goggles-link-mobile#5](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/5))
2. Does the Goggles 3 ADB ask a new host such as a phone for key approval? ([AndriiShramko/shramko-goggles-link-mobile#11](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/11); [adb-usb-host](tasks/adb-usb-host.md) shows the Android side)
3. Can a phone hardware encoder meet the receiver's encoder requirements, one slice and one reference frame
   included? ([AndriiShramko/shramko-goggles-link-mobile#9](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/9), [check-h264](tasks/check-h264.md))
4. Which phones, firmware and cables work with the existing Integra and Goggles 2 apps? Their authors say they work;
   not tested by us. ([test-integra-phone-apps](tasks/test-integra-phone-apps.md))
5. Does the Virtual Flight route from a phone need the PC route's frame-size cap? The cap stays until a lab run under
   the guard answers it. ([AndriiShramko/shramko-goggles-link-mobile#12](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/12))
6. Does starting the receiver on goggles the PC program prepared once need the SELinux and `/vendor` steps again?
   ([AndriiShramko/shramko-goggles-link-mobile#11](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/11))
7. iPhone with Integra over External Accessory in a development build: possible at all? iPad with an M-series chip
   and DriverKit to Goggles 3? ([AndriiShramko/shramko-goggles-link-mobile#13](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/13))
8. Could a phone reach the Goggles 3 receiver over Wi-Fi instead of USB? No public source shows a way.
9. Will future Integra and Goggles 2 firmware keep DJI Virtual Flight?
