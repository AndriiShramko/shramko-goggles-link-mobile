<!-- title: [Test] Try the existing Android apps for DJI Goggles Integra and Goggles 2 (YMirror, goggles2-android-bridge) and report | labels: help wanted, testing, level: 20$-chat | repo: mobile -->

**Level:** `level: 20$-chat` · **Part of:** [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1),
stage M2.1 of [the route](../plan.md#route-to-the-first-android-picture-in-goggles) · **Needs:** your own DJI Goggles
Integra or Goggles 2, an Android phone (Android 10 or later), a USB-C cable and, if you have one, a USB OTG adapter.
**No programming.** A chat AI can walk you through every step.

## Goal

Two open Android apps already send a phone's picture into Integra and Goggles 2 through DJI Virtual Flight (the
goggles are the USB host, the phone is a USB accessory). Neither is ours and **we have not tested them**. Before we
build our own app on top of one of them, we need to know on which phones, goggles, firmware and cables they work.

- [YLabs-FPV/YMirror](https://github.com/YLabs-FPV/YMirror) (GPL-3.0): mirrors the phone screen. Its author reports
  it "pretty stable" on his Integra. No ready APK: it is built from source with Android Studio (part B below).
- [devilcg/goggles2-android-bridge](https://github.com/devilcg/goggles2-android-bridge) (GPL-3.0): a test pattern,
  the phone camera or an analog receiver into Goggles 2. Its author publishes APKs on the project's Releases page.

Goggles 3 and N3 have no Virtual Flight: these apps are not for them. Do not try them there.

## Before you start: the one known risk

These apps have **no limit on the size of a video frame**. On the computer route, frames that were too large turned
the goggles' screen black until the goggles were switched off and on again; that is why the main project never sends
a frame over 56,000 bytes. If the app has a bitrate or quality setting, start with the lowest. If the goggles' screen
goes black and stays black, unplug the cable and switch the goggles off and on. Write it in your report: it is the
most useful result of all.

The main project treats Goggles 2 as experimental on this route (its program asks for explicit consent before it
sends a picture to Goggles 2; Integra needs no such step). Reports from both help.

## Steps

**A. devilcg/goggles2-android-bridge (easiest)**

1. Download the APK from [its Releases page](https://github.com/devilcg/goggles2-android-bridge/releases) (from the
   author's own page only; we do not host copies). Install it (Android asks you to allow installs from that source).
2. Switch the goggles on, open **More > DJI Virtual Flight** on the goggles, connect the phone with the cable.
3. Allow the app when Android asks to open the USB accessory. Start its test pattern first, then the camera.
4. Note what you see: picture or not, how long it ran, any freeze, any black screen.

**B. YMirror (needs a computer with Android Studio)**

1. Ask your chat AI: "Help me build the Android app https://github.com/YLabs-FPV/YMirror from source with Android
   Studio and install it on my phone over USB." Write down the commit you built (the short code on the repository's
   main page), so others can repeat it.
2. Same as A2 and A3; YMirror asks for screen capture permission. Start with the lowest bitrate it offers.

**C. Cables (if you have more than one)**

Try the same phone with a USB-C to USB-C cable, then with a USB OTG adapter on the **goggles'** end. The authors
disagree: YMirror says C-to-C works, devilcg says it fails on Goggles 2 and an adapter on the goggles is needed.

## Report

One report per phone, with the ["I tested it" form](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/new?template=tested.yml):
goggles model and firmware version (goggles' settings, About), phone model and Android version, the app and its
version or commit, the cable, the bitrate you used, what you saw, and whether the goggles needed to be switched off
and on. Photos of the goggles' screen help. Hide serial numbers in screenshots.

## Safety

- Use only DJI's own menu (DJI Virtual Flight) on the goggles. Do **not** install root, ADB or "unlock" tools on the
  goggles for this task, and do not update or downgrade their firmware for it.
- Install apps only from their authors' own pages. They are other people's software; read what they ask for.
- Read the main project's [warnings](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/docs/warnings.md)
  and [safety rules](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/CONTRIBUTING.md#safety-rules-do-not-break-these).

## Give this to your AI chat

```
I own DJI Goggles <Integra or Goggles 2> and an Android phone <model>. Help me test two open source apps that send a
phone's picture into these goggles through DJI Virtual Flight, following
https://github.com/AndriiShramko/shramko-goggles-link-mobile/blob/main/docs/tasks/test-integra-phone-apps.md
Go step by step: first the APK of https://github.com/devilcg/goggles2-android-bridge from its Releases page, then,
if I have a computer, building https://github.com/YLabs-FPV/YMirror with Android Studio. Remind me to use the lowest
bitrate and what to do if the goggles' screen goes black (unplug, switch the goggles off and on). Never suggest root,
ADB or firmware tools for the goggles. At the end, help me fill in the "I tested it" form with what I saw.
```

**Take it:** just do it and send the report; no need to ask. Several reports from different phones are welcome.
You will be credited in CONTRIBUTORS.md.
