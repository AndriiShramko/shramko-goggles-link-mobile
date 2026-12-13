<!-- title: [Phone] ADB from one Android phone to another over USB with Kadb (spike, read-only, no goggles) | labels: enhancement, help wanted, code-agent, level: agent-200 | repo: mobile -->

**Level:** `level: agent-200` · **Part of:** [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1),
stage M3.2 of [the route](../plan.md#route-to-the-first-android-picture-in-goggles), needed by
[#11](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/11) · **Needs:** a coding agent on a top
plan, or Kotlin yourself; **two Android phones** and a USB OTG adapter (or a cable that makes phone A the USB host).
Phone B needs Developer options with USB debugging on. **No goggles.**

## Goal

For DJI Goggles 3 the PC program talks to the goggles through ADB (after service mode): a model check, a few shell
commands, a TCP forward to our receiver. On a phone there is no `adb` program; the app needs an ADB client that uses
Android's USB host API. The research of 2026-12-13 chose [Kadb](https://github.com/flyfishxu/Kadb) (Apache-2.0,
Kotlin, maintained, USB host support and a TCP forward). Before anyone points it at goggles, we prove it on the
simplest stand-in: **another Android phone**, whose adbd speaks the same ADB protocol as the goggles' adbd.

## Done means

- [ ] A developer screen in the app (behind the existing UI; the Start button stays off) on phone A: lists USB
      devices with their **bus name** (`UsbDevice.deviceName`, such as `/dev/bus/usb/001/002`), VID:PID and
      interface classes; the user picks one by bus name; the app asks Android for permission, opens an ADB session
      with Kadb, and shows the result of exactly two commands: `getprop ro.product.model` and `echo ok`.
- [ ] The device is never picked by VID:PID alone: Goggles 3 and Integra share `2ca3:0020`, so later code must pick by
      bus name. If more than one ADB-capable device is attached, the app asks; it never guesses.
- [ ] The app's ADB key is created on first use and kept in the app's private storage; the PR says what phone B
      showed ("Allow USB debugging?" with a fingerprint, or nothing). That answer matters for Goggles 3.
- [ ] Optional: a TCP forward with Kadb from phone A to a port on phone B where something listens (for example
      Termux `nc -l -p 42420`), one line sent and read back.
- [ ] Kadb is a pinned Gradle dependency (one version, written in the PR), listed in `NOTICE` with its license. No
      jars or other binaries committed.
- [ ] The PR lists phone A and phone B (model, Android version), the cable or adapter, and screenshots of the
      developer screen (hide serial numbers).
- [ ] `python tools/check_ui.py` ends with `0 faults`; the Android build passes in CI.

## Files to touch

`android/` (the developer screen and a small `adb/` package around Kadb), `NOTICE`. Nothing in `ui/` may talk to
devices.

## Safety

- Only the two commands above. No `install`, `push`, `reboot`, `setprop`, `root`, `remount` or anything that writes
  on phone B. Do not connect the app to goggles in this task, not even to "just look": that is stage M3.4, after the
  design note and the goggles-safety review of [#11](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/11).
- Rules for later stages: [AGENTS.md](../../AGENTS.md) ("Goggles safety"), the main project's
  [safety rules](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/CONTRIBUTING.md#safety-rules-do-not-break-these)
  and [warnings](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/docs/warnings.md).

## Give this to your AI agent

```
Repository: https://github.com/AndriiShramko/shramko-goggles-link-mobile (fork it first, ask me before any push).
Read AGENTS.md, docs/plan.md (route, stage M3.2) and docs/tasks/adb-usb-host.md. Read the README of
https://github.com/flyfishxu/Kadb (Apache-2.0) and how it opens a connection over Android's USB host API.
In android/: add Kadb as a pinned Gradle dependency (no jars committed), and a developer screen that lists USB
devices with bus name, VID:PID and interface classes, lets me pick one by bus name, asks for USB permission, opens
an ADB session and shows the output of exactly `getprop ro.product.model` and `echo ok`. Never pick a device by
VID:PID alone. No other ADB commands, no writes, nothing for goggles. Keep the ADB key in app-private storage.
Add Kadb to NOTICE. Then walk me through testing it: phone A with an OTG adapter, phone B with USB debugging on.
Run `python tools/check_ui.py` (0 faults). Commit with `git commit -s`.
```

**Take it:** comment "I'm taking it: adb-usb-host" in [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1).
If [#7](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/7) (the Android shell) is not merged yet,
build on its pull request or agree in #1 who goes first. You will be credited in CONTRIBUTORS.md.
