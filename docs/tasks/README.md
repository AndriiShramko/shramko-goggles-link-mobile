# Tasks: every open task of the phone apps, by level

The route these tasks serve, stage by stage: [docs/plan.md](../plan.md#route-to-the-first-android-picture-in-goggles).
**First in order since 2026-12-13: DJI Goggles 3 from an Android phone on an ordinary USB-C to USB-C cable** (stages
M3.0-M3.5, marked **G3** below). Integra and Goggles 2 (M2) run alongside.
Levels are explained in [CONTRIBUTING.md](../../CONTRIBUTING.md). Each task says what "done" means, which files to
touch, and has a ready prompt for your AI chat or coding agent.

**Tasks in this folder are files, not issues yet.** The maintainer's accounts open at most 5 new issues a day and
15 a week, and this week's are used up. Take a task file the same way as an issue: comment
"I'm taking it: <name>" in the umbrella task [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1).
When the task gets its own issue, the file links to it.

Every task that touches goggles links the main project's
[safety rules](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/CONTRIBUTING.md#safety-rules-do-not-break-these)
and [warnings](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/docs/warnings.md) and says what must not
be done on goggles. Code that sends anything to goggles needs a separate goggles-safety review.

## No programming (`level: 20$-chat`)

| Task | Stage | Needs |
|---|---|---|
| **G3** [g3-plain-cable-check](g3-plain-cable-check.md): Goggles 3 and a phone on an ordinary USB-C cable, which side is the USB host, read-only | M3.0 | Goggles 3, a phone, a cable, a computer helps |
| [test-integra-phone-apps](test-integra-phone-apps.md): try YMirror and goggles2-android-bridge on Integra or Goggles 2 and report | M2.1 | Integra or Goggles 2, an Android phone |
| **G3** [#5](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/5): who is the USB host when a phone meets Goggles 3 or Integra (read-only); reports of the cable check go here | M3.0 | goggles and a phone |
| [n3-phone-usb-look](n3-phone-usb-look.md): the same look for DJI Goggles N3, read-only | M5.1 | N3 and a phone |
| [#2](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/2): Android into goggles through a computer (scrcpy): test and guide | way B | goggles, a PC, a phone |
| [#3](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/3): iPhone through a computer (AirPlay): test and guide | way B | goggles, a computer, an iPhone |
| [#4](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/4): translate the app | any | your language |
| [research-check](research-check.md): check the sources of the 2026-12-13 research, find newer ones | any | a browser |

## Coding agent on a ~$100 plan (`level: agent-100`)

| Task | Stage | Needs |
|---|---|---|
| [check-h264](check-h264.md): `tools/check_h264.py`, a recorded H.264 file against the goggles' decoder rules | M2.3 | ffmpeg |
| **G3** [fake-receiver](fake-receiver.md): `tools/fake_receiver.py`, a stand-in for the Goggles 3 receiver on a PC | M3.2 | Python |
| **G3** [g3-console-review](g3-console-review.md): read-only review of g3-console's Android app against our safety rules | M3.3 | reading only |
| [#6](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/6): prototype UI as an installable web app, accessibility | M6 | a browser |

## Coding agent on a top plan (`level: agent-200`)

| Task | Stage | Needs |
|---|---|---|
| [#7](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/7): Android app shell, APK built in CI | M2.2 | an Android phone |
| [#9](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/9): screen capture and H.264 encoder to a file | M2.3 | an Android phone |
| **G3** [g3-duml-kotlin](g3-duml-kotlin.md): Kotlin port of the Goggles 3 DUML packets and their send gate, JVM tests | M3.2 | nothing but a computer |
| **G3** [g3-usb-handshake](g3-usb-handshake.md): the phone reads Goggles 3's identity over USB, one packet; live run by the maintainer after review | M3.3 | an Android phone; no goggles |
| [aoa-guard](aoa-guard.md): Kotlin port of the Virtual Flight guard, JVM tests | M2.4 | nothing but a computer |
| **G3** [#10](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/10): find DJI goggles on USB by bus name, read-only | M3.1 | a phone; goggles for the read-only check |
| **G3** [eyepiece-sender](eyepiece-sender.md): the Eyepiece protocol sender in Kotlin, tested against the fake receiver | M3.2 | an Android phone, a PC |
| **G3** [adb-usb-host](adb-usb-host.md): ADB from one phone to another over USB with Kadb | M3.2 | two Android phones |
| [#8](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/8): iPhone app shell, unsigned build in macOS CI | M4 | a Mac helps |
| [#14](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/14): iPhone broadcast extension to the computer | M4 | a Mac, an iPhone |

## You know USB, Android, H.264 or security review (`level: pro`)

| Task | Stage | Needs |
|---|---|---|
| [#12](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/12): Android to Integra and Goggles 2 through Virtual Flight, built on YMirror behind our guard | M2.5-M2.6 | Integra or Goggles 2 for live checks |
| **G3** [#11](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/11): Android to Goggles 3 over the cable, design note first | M3.3-M3.5 | Goggles 3 for live checks |
| [#13](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/13): can an iPhone talk to DJI goggles over a cable | M4 | iOS knowledge |

Lab runs and live checks (M3.0 first run, M3.5, M2.1 lab check, M2.6) are done by the maintainers on their own
goggles, from APKs built in CI after review; stages on the core path without a taker are done by the maintainer's own
agents, and the task says so first, so nobody works on the same thing twice. Contributors' agents never run code
against real goggles.
