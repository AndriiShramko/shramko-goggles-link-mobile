<!-- title: Goggles 3 over a plain USB-C cable: the phone-as-host chain | status: design only | refs #11, stage M3.3 | repo: mobile -->

# Goggles 3 over a plain USB-C cable: the phone-as-host chain (design, #11 part 1)

**Status: design only, docs-only — no code in this PR, and nothing here has been run on goggles.** Refs #11,
stage M3.3 of [the route](../plan.md#route-to-the-first-android-picture-in-goggles). Part 2 (stages M3.4-M3.5,
the chain itself) starts only after this note is approved and passes its separate goggles-safety review.

This note designs how an Android phone, as the USB host, drives DJI Goggles 3 the way the PC program
(Shramko Goggles Link) does: pick the goggles, prove they are Goggles 3, turn on their temporary service mode,
start our receiver that the PC program already installed, and stream the phone's screen to it over a plain
USB-C to USB-C cable, no OTG adapter. The first version assumes the goggles were prepared once by the PC
program: our receiver is already in `/vendor/natartos/` and its files' SHA-256 match, so the phone does only
service mode, ADB, starting the receiver and the stream. It writes nothing to the goggles beyond what the
receiver itself writes to its own folders.

Sources this note is built from, all read-only: the main project's `orchestrator/goggles_usb.py`,
`orchestrator/duml.py` (`enable_plan`), `orchestrator/service_mode.py`, `orchestrator/tinkerglass_guard.py`,
`orchestrator/deploy_goggles3.py` and `eyepiece-pc/ep_protocol.py`; [g3-plain-cable-check](../tasks/g3-plain-cable-check.md)
(the cable test, stage M3.0); [g3-duml-kotlin](../tasks/g3-duml-kotlin.md) and
[g3-usb-handshake](../tasks/g3-usb-handshake.md) (the packet gate and the identity read, stage M3.2/M3.3);
[adb-usb-host](../tasks/adb-usb-host.md) (Kadb on a phone stand-in, stage M3.2);
[g3-console-review](../research/g3-console-review.md) (the one public phone app, PR #28); and part 3 of the
[research of 2026-12-13](../research/android-to-goggles-2026-12-13.md). Facts from those are cited; nothing
below is a promise of a number, a date or a version.

## The chain, step by step

The thirteen steps are the PC program's, in the same order. For each: what the phone sends, how a failure stops
safely, and whether the phone skips it on goggles the PC program prepared. The packet gate is the one from
[g3-duml-kotlin](../tasks/g3-duml-kotlin.md): until a device answers `zv902` it gets only the identity request;
after that, only the handshake and the single service-mode packet; anything else is refused and nothing is sent.

**1. Pick the goggles by their name on the USB bus.** The phone lists `UsbManager.getDeviceList()` for vendor
`0x2ca3`, product `0x0020` — an id Goggles 3, Integra, N3 and some drones share — and picks the one whose
name on the bus, the USB product string (`UsbDevice.productName`, `Goggles3-...`), matches, never by index and never
by VID:PID alone. `UsbDevice.deviceName` is no name in this sense: on Android it is only the bus path
(`/dev/bus/usb/001/002`), and it changes with every plug. The phone asks
Android for USB permission in the normal dialog. *Sends:* nothing to the goggles yet, only the system enumeration and
the permission request. *Stops safely:* two DJI devices and none named, or no permission, or the phone is not the host at all (no `0x2ca3` device in the list — see open question 1) — it says so and
does nothing. *Skipped on prepared goggles:* no.

**2. Identity request, only `zv902` continues.** The phone claims only the DUML bulk interface the PC program
uses — interface 4, endpoints `0x04` OUT and `0x85` IN, checked against class `ff`, subclass `0x43`, protocol
`0x01`, never the number alone — and sends the single identity request (`0x00`/`0xff`). Goggles that were just
switched on stay silent for several seconds, so it asks again every 2 s up to a limit, as
`orchestrator/service_mode.py` does. *Sends:* the identity packet only. *Stops safely:* a reply that is not
`zv902` is shown by model and nothing else is ever sent to it; no reply within the limit, or the cable pulled,
releases the interface and closes in every case. *Skipped:* no.

**3. The tinkerglass guard.** Before any further packet the phone reads `bcdDevice` from the device descriptor
(no transfer). `0x0540` is tinkerglass' USB mode: our receiver and tinkerglass must never act on the same
goggles, so it stops and says how to turn tinkerglass off (the guard text from `orchestrator/tinkerglass_guard.py`).
*Sends:* nothing. *Stops safely:* on `0x0540` it refuses before the first packet; the guard is read-only and
never raises. *Skipped:* no.

**4. The handshake.** Through the gate the phone sends the handshake sequence `enable_plan` builds (its init and
handshake packets), exactly as the PC program sends them. *Sends:* the handshake packets only. *Stops safely:*
the gate refuses any other command id, target, partial packet or bytes that do not parse, and nothing is sent.
*Skipped:* no.

**5. The single service-mode packet.** One packet switches on the goggles' temporary service mode — the root that
lasts until the goggles are turned off: `0x07`/`0x64` to WMS target `0x1B`, the packet `duml.py` verifies at load
(`550e04662a1b112740076401349d`). The gate allows exactly this one command id from the `0x60`-`0x6F` range and
refuses a scan of it. The goggles re-enumerate into service mode. *Sends:* the one enable packet. *Stops safely:*
if the goggles do not switch to service mode, the phone says so and stops; it never retries with a different id.
*Skipped:* no — this is the phone's own step even on prepared goggles, because service mode is off again after the
goggles are switched off.

**6. Wait for ADB.** After the re-enumeration the phone waits for the goggles' ADB interface (`ff`/`42`/`01`) and
opens an ADB session with Kadb over Android's USB host API. *Sends:* the ADB handshake and, at most, read-only
commands. *Stops safely:* if ADB never comes online within the limit it says so and stops; the ADB key question
is open question 2. *Skipped:* no.

**7. Model check.** Over ADB the phone reads `ro.product.model` / `ro.product.device` (read-only) and confirms the
goggles are Goggles 3 (`e3t_zv902`) before anything that changes state, as device-safety rule 2 requires. *Sends:*
read-only `getprop`. *Stops safely:* any other model is shown and the phone stops. *Skipped:* no.

**8. The receiver files, checked read-only.** The phone verifies our receiver is present in `/vendor/natartos/`
(`eyepiece_bridge`, `natartos_loader.so`, the mods, `inject.sh`) and that each file's SHA-256 matches the list the
PC program wrote, reading only — it does not push, remount or write. *Sends:* read-only `ls` / `sha256sum` over
ADB. *Stops safely:* a file missing or a hash different: the phone stops and tells the user to prepare the goggles
once with the PC program, and runs nothing. *Skipped on prepared goggles:* the install half of this step — the
`/vendor` remount read-write and the payload push — is the PC program's, done once; the phone only checks. This is
the one step the phone largely skips.

**9. Start the receiver.** The phone starts `eyepiece_bridge` over ADB, the way the PC program does. *Sends:* the
start command over ADB (a write only to the receiver's own log under `/data/local/tmp/`). *Stops safely:* if the
receiver does not start, the phone says so and stops; whether starting it needs SELinux permissive again is open
question 3. *Skipped:* no.

**10. Forward TCP 42420.** Kadb sets up the TCP forward the PC program uses: the phone's local end to the
receiver's port `42420` on the goggles (`EP_PORT`). *Sends:* the ADB forward request. *Stops safely:* if the
forward fails, the phone stops. *Skipped:* no.

**11. Stream in the Eyepiece protocol.** The phone captures the screen (MediaProjection), encodes H.264 with
MediaCodec — B-frames off, a keyframe interval, low-latency mode, the app inserting the access-unit delimiter
itself and counting slices per picture, because Android guarantees neither — and sends it to the receiver in the
Eyepiece protocol over the forward. It keeps the main project's frame cap (a large keyframe once turned the
goggles' screen black until a power cycle on the PC route), so no frame is sent over the cap. *Sends:* Eyepiece
frames carrying H.264 Annex-B. *Stops safely:* an encoder error or a frame over the cap stops the run through the
receiver's normal stop, never by killing it. *Skipped:* no.

**12. Keyframe on `EP_NEEDKEY`.** When the receiver asks for a keyframe (`EP_NEEDKEY`), the encoder forces one on
the next picture, as on the PC. *Sends:* the keyframe the receiver asked for. *Stops safely:* none beyond step 11's.
*Skipped:* no.

**13. Stop through the receiver's normal stop.** The phone stops the run the way the PC program does: the
receiver's normal stop, never a kill, then the ADB session and the USB interface are released and closed in every
case, including on an error or a pulled cable. Service mode is temporary and the installed files stay until the
uninstall step removes them, as with the PC program. *Sends:* the receiver's stop, then the teardown. *Stops
safely:* if the stop does not complete the phone says so and asks the user to switch the goggles off and on. *Skipped:* no.

**One client per goggles** runs through all thirteen steps: if the PC program or another app already holds the
goggles, the phone stops and says so at step 1 and never takes over a running session.

## The three open questions

The task asks for each to be answered or turned into the smallest safe test. None of them is answered by a run on
goggles yet, because no contributor's agent runs against real goggles; each is turned into the smallest read-only
test the maintainer's lab can run after the review.

**1. Cable direction — which side becomes the USB host.** What is known from public sources and the main project's
reading of the goggles' own logs: a phone has been the host of a Goggles 3 once, in public (the
[goggles-bridge](https://github.com/Ammaar-Alam/goggles-bridge/blob/main/docs/research/GOGGLES3.md) test of
2026-11-08, an Android 16 phone as host and power source, the goggles' "OTG Wired Connection" setting on, the
cable not stated); the goggles seem to decide the role, not the phone (the phone's `dumpsys usb set-port-roles`
failed both ways in that test); DJI names a "USB-C to USB-C data cable" for phones and the "OTG Wired Connection
to Mobile Device" setting for the N3; and the order of steps matters — switched on with nothing plugged in the port
goes host after about 13 s and stays host, switched on with the cable already in to a PC it is a device. The
smallest safe test is [g3-plain-cable-check](../tasks/g3-plain-cable-check.md) (stage M3.0): four read-only runs
on real goggles, the setting on and off, goggles first and cable first, recording `dumpsys usb` and looking for a
`0x2ca3` device in the phone's host list. This note takes that test's verified result as given — the phone is the
USB host — and designs the chain for it. What the app tells the user when the phone is *not* the host (no `0x2ca3`
device appears, or the goggles stay the host): a plain-language line that the cable or the goggles' "OTG Wired
Connection" setting or the order of switching on is wrong, pointing at the M3.0 test, and it sends nothing to the
goggles.

**2. The ADB key — does the goggles' adbd ask a new host for approval?** [adb-usb-host](../tasks/adb-usb-host.md)
(stage M3.2) proves Kadb against another Android phone and records what that phone showed ("Allow USB debugging?"
with a fingerprint, or nothing); that answer is the stand-in for the goggles'. On the goggles it is one read-only
connect after the PC program has put them in service mode. The smallest safe test: the phone creates its ADB key on
first use and keeps it in the app's private storage, then makes exactly one read-only ADB connect to the prepared
goggles and reports what the goggles showed — an approval prompt with a fingerprint, or a silent connect. If an
approval is needed, the user confirms it once (the goggles' own screen, or the DJI app); the phone never works
around it and never sends a key the user has not seen. This note does not assume the answer; the chain's step 6
stops safely until the test says which way it goes.

**3. Receiver start on prepared goggles — does it need SELinux permissive again, and can a phone do it?** The PC
program's install sets SELinux permissive with a single byte write to the kernel's `selinux_state` through
`/dev/mem` (the address from `KNOWN_BUILDS` for the firmware, or exactly one structural match — never a
`setenforce`), and remounts `/vendor` read-write to push the payload. The phone's rules forbid `setprop` and
`setenforce`, and the phone does not push, so it does not need the `/vendor` remount at all. The open part is
whether *starting* the receiver needs SELinux permissive again after the goggles have been switched off and on
(the permissive write is runtime and does not survive a power cycle). The smallest safe test, read-only first: on
prepared goggles, `getenforce` (read-only) to see the current state, then start the receiver and see whether it
runs while enforcing. If it does not, the follow-up is whether the phone may make the same single `/dev/mem` byte
write the PC program makes — the same mechanism, not a `setenforce` — within the rules, which is a question for the
goggles-safety review, not something this note decides. Until the test answers it, step 9 stops safely and says
what it could not do.

## Comparison with g3-console, and the ADB library

[g3-console](https://github.com/lingxin14520/g3-console) (AGPL-3.0) is the one public phone-side app for this
chain; [g3-console-review](../research/g3-console-review.md) (PR #28) reads it step by step against a pinned
commit. The facts we use from it: DUML on the bulk interface with OUT endpoint 4 and IN endpoint 5 (the same
interface and endpoints our chain claims at step 2), and an ADB client written in Kotlin for Android's USB host.
The things we do not copy: it carries a list of candidate command ids `0x60`-`0x6F` where our gate allows exactly
one (`0x64`), and it sends JPEG frames to its own frame-buffer receiver rather than our Eyepiece receiver. Facts
yes, that code no — nothing is copied into this repository.

For ADB the research of 2026-12-13 chose [Kadb](https://github.com/flyfishxu/Kadb) (Apache-2.0, Kotlin,
maintained): it talks to adbd through Android's USB host API and has the TCP forward step 10 needs, while dadb
needs an adb server, libadb-android is TCP only, AdbLib has no USB channel and Easycontrol is stale. Kadb goes in
as a pinned Gradle dependency, listed in `NOTICE` with its license, and no jar or other binary is committed. The
DUML packets are not Kadb's: they are our own Kotlin port of the main project's `orchestrator/duml.py` (ported from
grom-labs/toolya, AGPL-3.0), behind the gate above, so the bytes the phone sends are the bytes the PC program sends.

## Safety

The hard rules of [docs/warnings.md](../warnings.md) and the main project's
[safety rules](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/CONTRIBUTING.md#safety-rules-do-not-break-these)
bind every step above: never write to `/system`; device writes only to `/vendor/natartos/` and `/data/local/tmp/`,
written as a temporary file and then moved with SHA-256 checked before and after; identify the model before any
command that changes something; pick the goggles only by their name on the USB bus; no reboot, `setprop`,
`setenforce` or `rm` outside our folders, and outside a live run only read-only commands; stop by the app's normal
exit and its stop step, never by killing the receiver; one client per goggles, never taking over a running session;
and the firmware gate stays where the main project puts it. The phone never writes the goggles' firmware, keys or
calibration. This note sends nothing to goggles; Part 2's code that does will carry its own separate goggles-safety
review before the maintainer's first live run, and nothing here is called working before a check on real goggles.

## What happens after this note is approved

Part 2 (stages M3.4-M3.5) implements the chain in `android/` behind a small named bridge — the UI never talks to
devices — using the [g3-duml-kotlin](../tasks/g3-duml-kotlin.md) gate and the [g3-usb-handshake](../tasks/g3-usb-handshake.md)
identity read, with Kadb for ADB, every USB call behind a small interface tested on the JVM with a fake device, and
the Eyepiece sender from stage M3.2 passing the fake receiver before it ever meets goggles. The first live run is
the maintainer's lab, then at least two testers on Goggles 3 on firmware the main project lists; until then the app
says it is a prototype and not tested on goggles.