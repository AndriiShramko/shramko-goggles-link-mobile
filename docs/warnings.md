# How it works and what to know: goggles safety for the phone apps

The first rule of this project and of the main project, Shramko Goggles Link: **people's goggles always stay
working.** This page says what the phone apps do and will do to goggles, and which rules every pull request keeps.
The full rules and the recovery order are in the main project:
[docs/warnings.md](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/docs/warnings.md),
[SECURITY.md](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/SECURITY.md) and
[the safety rules in CONTRIBUTING.md](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/CONTRIBUTING.md#safety-rules-do-not-break-these).

## Today: the prototype

The prototype in `ui/` is a web page. It does not touch USB, goggles or the phone's screen, it sends nothing over the
network and it stores only your language and theme in the browser. The Start button is off.

## Today: the first Android test app

The app in [android/](../android/README.md) is built from source; there is no download, and we have not tried it on a
phone yet. It shows the prototype on the phone and does two more things:

- It reads Android's list of USB devices and shows whether it finds DJI goggles, by the name they give themselves. It
  opens no USB device and sends nothing to the goggles, so it changes nothing on them. When you plug goggles in,
  Android itself may offer to open the app.
- It records the phone's screen for ten seconds, only after you press the button and agree in Android's dialog.
  Everything on the screen is in the recording, messages too. The file stays on the phone; the app shows where it is
  and can delete it. On Android 8 and 9 other apps with the storage permission can read the recording, and on
  Android 10 some older apps can too.

It does not stream, and the Start button is off there too.

## Way B: through a computer

The phone shows its screen on a computer (scrcpy for Android, an AirPlay receiver for iPhone) and Shramko Goggles
Link streams that screen. What happens on the goggles is exactly what the PC program does; read its warnings. The
phone itself does not talk to the goggles. Not tested by us yet.

## Way A: a cable from the phone (planned, research)

- **Goggles 3**: the phone would do what the PC program does: switch the goggles into their service mode (a temporary
  root that lasts until the goggles are turned off), put our receiver into `/vendor/natartos/`, and stream to it.
  The files stay until they are removed by the uninstall step, as with the PC program.
- **Integra and Goggles 2**: the goggles run DJI's own Virtual Flight screen and the phone sends video to it as a USB
  accessory. Nothing is installed on the goggles. Only the packet types the main project allows are sent.
- **DJI Goggles N3**: not supported yet.

None of this is built or tested on goggles. Until it is, the apps say "prototype" and "not tested on goggles".

## Rules every pull request keeps

1. Never write to `/system`. Device writes only to `/vendor/natartos/` and `/data/local/tmp/`, written as a temporary
   file and then moved, with SHA-256 checked before and after.
2. Identify the goggles model before any command that changes something; anything not recognised gets read-only
   questions at most.
3. Pick the goggles only by their name on the USB bus: Goggles 3 and Integra share the USB ID 2ca3:0020.
4. No reboot, `setprop`, `setenforce` or `rm` outside our folders. Outside a live run only read-only commands.
5. Stop by the app's normal exit and its stop step, never by killing the receiver.
   One client per goggles: if the PC program or another app already holds the goggles, the phone app stops and
   says so; it never takes over a running session.
6. No binaries from other projects in the repository.
7. Code that sends to goggles is merged only after a separate goggles-safety review, and nothing is called "works"
   before a check on real goggles.

## Before you test on your goggles

- Use goggles firmware the main project lists as checked, and keep the DJI app at hand to restore firmware if needed.
- Do not use a phone stream in the goggles while you fly a real aircraft: it replaces the drone's picture.
- Protected video (streaming services) usually shows black when mirrored.
- Tell us your goggles model and firmware, phone model and system version, and what you saw. Never post serial
  numbers.

## Terms of use

Free open-source software (AGPL-3.0-or-later), provided as is, without warranty, used at your own risk. Independent
project, not made, endorsed or supported by DJI; using unofficial software on your goggles may affect your warranty.
