<!-- title: [Test] Android phone and DJI Goggles 3 on a plain USB-C to USB-C cable: which side becomes the USB host (read-only, no app) | labels: help wanted, testing, research, level: 20$-chat | repo: mobile -->

**Level:** `level: 20$-chat` · **Part of:** [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1)
and [#5](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/5), stage M3.0 of
[the route](../plan.md#route-to-the-first-android-picture-in-goggles) · **Needs:** your own DJI Goggles 3, an Android
phone, one ordinary USB-C to USB-C **data** cable (no OTG adapter), and if you can, a computer for wireless debugging.
**No programming, no app.** A chat AI can walk you through every step. The maintainer's lab does the first run.

## Goal

Our Android app can drive DJI Goggles 3 the way the PC program does only if **the phone is the USB host** and the
goggles are the USB device. We want this with an ordinary USB-C to USB-C cable, **without an OTG adapter**. This task
finds out which settings and which order of steps give that, without sending anything to the goggles.

## What we already know

- **A phone has been the host of a Goggles 3 once, in public.** In
  [goggles-bridge's Goggles 3 notes](https://github.com/Ammaar-Alam/goggles-bridge/blob/main/docs/research/GOGGLES3.md)
  (section "Android phone and OTG wired connection", test of 2026-11-08) a phone on Android 16 was host and power
  source, and the goggles showed up as `2ca3:0020` with the same interfaces as on a PC. The goggles' menu setting
  **"OTG Wired Connection"** was on. The cable used is not stated. One test, one phone, one firmware.
- **The goggles seem to decide the role, not the phone.** In the same test the phone could not swap the data role
  (`dumpsys usb set-port-roles` failed both ways). So Android's "USB controlled by: This device" may not help.
- **DJI's own words:** for a phone, a "USB-C to USB-C data cable"; the N3's FAQ tells you to turn on "OTG Wired
  Connection to Mobile Device" when a phone is not recognised, and to turn it off when not connected "to avoid
  affecting flight performance". Where the setting sits in the Goggles 3 menu is not checked by us (a DJI forum post
  puts it under Settings > About).
- **The order may matter.** The goggles' own logs in the main project
  ([docs/STATUS.md, "Why 1.2.0 exists"](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/docs/STATUS.md#why-120-exists))
  show: switched on with nothing in their USB-C port, the port went into **host** role about 13 seconds later and
  stayed host when a cable came in afterwards; switched on with the cable already in (to a PC), it was in **device**
  role. That was with the setting as it was on that pair, not recorded.

So the two things to test are the goggles' setting and the order of steps.

## Before you start

- Use the goggles' USB-C port you use for a computer (DJI Assistant 2 or Shramko Goggles Link), not the battery cable.
- The cable must carry data: check that it shows your phone's files on a computer.
- Best: turn on **Wireless debugging** on the phone (Settings > Developer options, Android 11 or later) and connect
  your computer to it with `adb pair` and `adb connect`. The phone's only USB-C port stays free for the goggles and
  the computer reads the phone's USB state. Without a computer, do the same steps and note what the phone shows.
- Write down the goggles' firmware (goggles' settings, About) and where "OTG Wired Connection" is and what it offers.

## Steps

Four runs. In each: get the goggles' setting right, then the order, then wait until the goggles' screen is lit plus
30 seconds, then record, then unplug and switch the goggles off.

| Run | "OTG Wired Connection" | Order | File name |
|---|---|---|---|
| 1 | on (to a mobile device, if it asks) | goggles on first, then the cable | `g3-1-otg-on-goggles-first.txt` |
| 2 | on | cable first, then the goggles on | `g3-2-otg-on-cable-first.txt` |
| 3 | off | goggles on first, then the cable | `g3-3-otg-off-goggles-first.txt` |
| 4 | off | cable first, then the goggles on | `g3-4-otg-off-cable-first.txt` |

**Record:**

1. On the computer: `adb shell dumpsys usb > <file name>`
2. On the phone: open the USB notification or Settings > Connected devices > USB. Note what it offers ("USB controlled
   by: Connected device / This device", "File transfer", "No data transfer", or no USB screen at all) and any pop-up
   that names an app or an accessory. Take a screenshot.
3. Optional, only in a run where the phone is **not** the host and offers "USB controlled by": pick **This device**,
   wait 10 seconds, note whether it stayed, and save `dumpsys usb` again with `-swap` added to the file name.

**At the end** set "OTG Wired Connection" back to what it was before you started.

**What to look for in the files** (ask your chat AI; the wording differs between Android versions): the port's
`currentDataRole` (`host` or `device`) and `currentPowerRole` (`source` or `sink`), and in the host part of the file a
USB device with vendor id `11427` (hex `2ca3`) and its product name (Goggles 3 call themselves `Goggles3-...`). A
listed device with that vendor id means **the phone is the host**: the result we hope for.

## Report

As a comment in [#5](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/5), or with the
["I tested it" form](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/new?template=tested.yml):
phone model and Android version, goggles firmware, where the setting is and its options, the cable (brand, length),
and for each run: host or device, the phone's USB screen, any pop-up. Attach the text files. **Before you attach them,
replace serial numbers** (values after `serial`, and everything after `Goggles3-`) with `XXXX`. A run where the goggles
stay the host is a useful result too.

## Safety

- Nothing in this task sends anything to the goggles beyond what any phone does when a cable is plugged in. Only the
  goggles' own DJI menu is used. No app, no ADB to the goggles, no firmware change, and none of the rooting, unlock or mod tools. Do
  not run g3-console or any other app that talks to the goggles for this task.
- Do not fly with "OTG Wired Connection" left on: DJI says it can affect flight performance.
- If the goggles behave oddly, unplug the cable and switch them off and on.
- Read the main project's [warnings](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/docs/warnings.md)
  and [safety rules](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/CONTRIBUTING.md#safety-rules-do-not-break-these).

## Give this to your AI chat

```
I own DJI Goggles 3 and an Android phone <model, Android version>. Help me with this read-only test:
https://github.com/AndriiShramko/shramko-goggles-link-mobile/blob/main/docs/tasks/g3-plain-cable-check.md
First help me turn on Wireless debugging and connect my computer to the phone with adb pair and adb connect.
Then go through the four runs one at a time with one ordinary USB-C to USB-C cable, no OTG adapter: the goggles'
"OTG Wired Connection" setting on or off, and goggles first or cable first. After each "adb shell dumpsys usb" file,
find the port's currentDataRole and currentPowerRole, and whether a device with vendor id 11427 (2ca3) is listed.
Never suggest installing anything on the goggles or sending them commands. At the end, remind me to set the goggles'
setting back, help me replace serial numbers with XXXX, and write the report for issue #5.
```

**Take it:** just do it and report; no need to ask. Results from different phones are welcome. You will be credited
in CONTRIBUTORS.md. Later the app's USB screen
([#10](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/10)) will show the same answer without a
computer.
