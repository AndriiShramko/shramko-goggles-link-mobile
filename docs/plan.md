# Plan: Shramko Goggles Link for Android and for iPhone

State: **M0, prototype UI. Nothing streams yet and nothing is tested on goggles.** This page is the map for people and
their AI agents: the goal, the two ways, the architecture, the milestones with their tasks, what we reuse and whom we
credit. Tasks are issues of this repository; the list is in [the umbrella task](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1).

## Goal

Start a game or any app on your phone and see it in your DJI goggles: DJI Goggles 3 and DJI Goggles Integra first,
Goggles 2 experimental. DJI Goggles N3 is not supported yet: it is not supported on a PC either, and phone support
for it waits for the N3 work of the main project. Two apps, "Shramko Goggles Link for Android" and "Shramko Goggles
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
  Open: with a USB-C to USB-C cable, which side becomes the host (on a Mac, C-to-C made the goggles the host in
  Virtual Flight; a USB-A adapter on the phone side may be needed); whether the goggles' ADB asks a new host for a key.
- *Integra and Goggles 2*: the other way round. In DJI Virtual Flight the goggles are the USB host and the phone is
  a USB accessory (Android Open Accessory, accessory "DJI / com.dji.logiclink"); the phone sends DUML video packets.
  This is how DJI's own Android Virtual Flight app streams into these goggles (DJI lists an OTG cable plus a data
  cable). DJI ended maintenance of that app on 2024-03-21, so later firmware may drop the mode.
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
a phone hardware encoder has to be checked against that list. A first phone version should not redo the receiver
deploy: it can require that the PC program prepared the goggles once, and do only service mode, ADB and the stream.

**Transport, Integra and Goggles 2.** Spec: goggles-bridge `docs/PROTOCOL.md` and `docs/research/MOBILE_PROTOCOL.md`
(Android AOA send chain, V2 packet layout). Our guard in the main project, `orchestrator/bridge_goggles2.py`, sends
only whole packets from an allowlist and stops on the first oversized frame: in goggles-bridge's tests, large
keyframes froze the goggles or turned the picture black until a power cycle, so the phone encoder needs a hard cap on
frame size. A phone version re-implements that allowlist; it is not a free-form sender.

## Milestones

Each milestone lists its tasks (issues) and what "done" means. No dates.

| Milestone | Done means | Tasks |
|---|---|---|
| **M0 Prototype UI** (this repository's start) | Six screens, four languages, `ecosystem.json`, banner "Prototype: does not stream yet", CI check green | done; polish: [AndriiShramko/shramko-goggles-link-mobile#6](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/6), [AndriiShramko/shramko-goggles-link-mobile#4](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/4) |
| **M1 Way B guide and community tests** | Step-by-step guides for Android and iPhone through a computer, and at least one report per goggles model from people who tried | [AndriiShramko/shramko-goggles-link-mobile#2](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/2), [AndriiShramko/shramko-goggles-link-mobile#3](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/3) |
| **M2 Android to Goggles 3 over a cable** | An APK that wraps `ui/`, captures the screen, finds Goggles 3 by name read-only, then (after the goggles-safety review) streams to our receiver; checked live by testers | [AndriiShramko/shramko-goggles-link-mobile#7](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/7), [AndriiShramko/shramko-goggles-link-mobile#9](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/9), [AndriiShramko/shramko-goggles-link-mobile#5](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/5), [AndriiShramko/shramko-goggles-link-mobile#10](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/10), [AndriiShramko/shramko-goggles-link-mobile#11](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/11) |
| **M3 Android to Integra** | The same APK as a USB accessory in DJI Virtual Flight, sending only allowlisted packets with a frame-size cap; checked live on Integra | [AndriiShramko/shramko-goggles-link-mobile#12](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/12) |
| **M4 iPhone through a computer** | iPhone app that wraps `ui/` (unsigned CI build), a broadcast extension, and the computer side that receives the phone's stream; the cable question answered by research | [AndriiShramko/shramko-goggles-link-mobile#8](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/8), [AndriiShramko/shramko-goggles-link-mobile#14](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/14), [AndriiShramko/shramko-goggles-link#287](https://github.com/AndriiShramko/shramko-goggles-link/issues/287) (main project), [AndriiShramko/shramko-goggles-link-mobile#13](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/13) |
| **M5 Packaging and stores** | Signed builds, store listings (Google Play, App Store, F-Droid if possible), privacy texts, update path | later tasks |

Cross-project: [AndriiShramko/shramko-goggles-link#288](https://github.com/AndriiShramko/shramko-goggles-link/issues/288) (main project) publishes `ecosystem.json` next to `community.json` on the main
project's `update-feed` branch and shows it in the Windows program.

## Place in the roadmap

The phone apps start after the main project's 1.6.9 and do not block it. They share codec and transport knowledge
with the main project's research on the goggles' picture to a PC or phone
([#229](https://github.com/AndriiShramko/shramko-goggles-link/issues/229)) and its local-network sharing task
([#280](https://github.com/AndriiShramko/shramko-goggles-link/issues/280)): an Android encoder and a USB transport
written here are meant to serve both directions. N3 stays out until the main project supports it.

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
were read on 2026-12-11.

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

## People we invite

Authors of the projects above, asked to review, advise or lead a track, with credit: Yaros (YarosMallorca; reported an
Android implementation streaming into the goggles over the Virtual Flight route in voc-poc#15, not published), Ammaar Alam (goggles-bridge), Simon Chan (yume-chan, ya-webadb),
MyMindWorld (natartos, toolya), Joonas Trussmann (j005u, fpv-wtf), danielpaulus (quicktime_video_hack). The
invitations are posted by the maintainer.

## Open questions

1. Phone plus Goggles 3 with a C-to-C cable: who becomes the USB host? ([AndriiShramko/shramko-goggles-link-mobile#5](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/5))
2. Does the Goggles 3 ADB ask a new host such as a phone for key approval?
3. Can a phone hardware encoder meet the receiver's encoder requirements? ([AndriiShramko/shramko-goggles-link-mobile#9](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/9))
4. Does Integra accept a third-party AOA app as it accepts DJI's? ([AndriiShramko/shramko-goggles-link-mobile#12](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/12))
5. iPhone with Integra over External Accessory in a development build: possible at all? iPad with an M-series chip
   and DriverKit to Goggles 3? ([AndriiShramko/shramko-goggles-link-mobile#13](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/13))
6. Could a phone reach the Goggles 3 receiver over Wi-Fi instead of USB?
7. Will future Integra and Goggles 2 firmware keep DJI Virtual Flight?
