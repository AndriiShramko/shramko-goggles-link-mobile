<!-- title: [Phone] Android USB host: read DJI Goggles 3's identity over its DUML interface (one packet; live run by the maintainer after review) | labels: enhancement, help wanted, code-agent, level: agent-200 | repo: mobile -->

**Level:** `level: agent-200` · **Part of:** [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1),
stage M3.3 of [the route](../plan.md#route-to-the-first-android-picture-in-goggles), first step of the chain in
[#11](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/11) · **Builds on:**
[g3-duml-kotlin](g3-duml-kotlin.md) (the packets and the gate) and
[#10](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/10) (goggles picked by bus name) ·
**Needs:** a coding agent on a top plan, an Android phone for the build. **Goggles are not needed and are not used by
contributors' agents:** the first run on goggles is the maintainer's, after the goggles-safety review.

## Goal

When the phone is the USB host of DJI Goggles 3 on a plain USB-C to USB-C cable
([g3-plain-cable-check](g3-plain-cable-check.md) finds out how), the app must know for sure that these are Goggles 3
before it does anything else. On a PC the main project does that with one identity request on the goggles' DUML bulk
interface (`orchestrator/goggles_usb.py`, `detect()`). This task does the same from Android, read-only: it opens that
one interface, sends **only the identity request**, reads the reply, names the model, and closes.

## What it must do

1. Find the goggles: vendor `0x2ca3`, product `0x0020`, and the bus name check of #10 (Goggles 3, Integra, N3 and some
   drones share that id). Ask Android for USB permission in the normal dialog.
2. Before any packet: read bcdDevice from the device descriptor; `0x0540` to `0x0542` mean tinkerglass' USB mode, so stop and
   say so (the gate of g3-duml-kotlin decides; this code only passes the value in).
3. Claim only the DUML bulk interface the main project uses: interface 4, endpoints `0x04` OUT and `0x85` IN (the
   first port of `enable_plan`; `goggles_usb.py` knows a second one, interface 1, try it only the same way).
   goggles-bridge's notes list interface 4 as class `ff`, subclass `0x43`, protocol `0x01`: check it, do not rely on
   the number alone. Nothing else on the device is touched: no RNDIS, no storage, no ACM.
4. Send the identity request built by g3-duml-kotlin, through its gate. Goggles that were just switched on stay
   silent for several seconds: ask again every 2 seconds, up to a limit, as `orchestrator/service_mode.py` does.
5. Parse the reply with g3-duml-kotlin. `zv902`: show "DJI Goggles 3" and the firmware if the reply has it. Any other
   model: show it and stop. No reply: say so and stop.
6. Release the interface and close the connection in every case, also on errors and when the cable is pulled.

All USB calls go through a small interface of our own (open, claim, bulk out, bulk in, close), so that the logic is
tested on the JVM with a fake device: replies from Goggles 3, Integra, an unknown model, silence, a pulled cable,
tinkerglass' bcdDevice.

## Done means

- JVM tests for every case above pass in CI; one test shows that on a non-`zv902` reply nothing but identity requests
  were ever written to the fake device.
- A debug screen in the app (or a test app, if #7 is not merged yet) with one button "Read identity" and the result.
- The PR says plainly that it has not been run on goggles. The maintainer's lab runs it, then testers.

## Files to touch

`android/` (a `g3usb/` package or module next to the app shell of #7), `NOTICE` if anything is copied. Nothing in
`ui/` may talk to devices.

## Safety

- Only the identity request. No handshake, no service mode, no ADB in this task: those are
  [#11](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/11), after its design note is approved.
- One client per goggles: if the interface cannot be claimed (another app holds it), stop and say so; never force it.
- Contributors' agents never run this against real goggles. This code sends to goggles, so it needs a separate
  goggles-safety review before the maintainer's first live run.
- Rules: [AGENTS.md](../../AGENTS.md) ("Goggles safety"), the main project's
  [safety rules](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/CONTRIBUTING.md#safety-rules-do-not-break-these)
  and [warnings](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/docs/warnings.md).

## Give this to your AI agent

```
Repository: https://github.com/AndriiShramko/shramko-goggles-link-mobile (fork it first, ask me before any push).
Read AGENTS.md, docs/tasks/g3-usb-handshake.md and docs/tasks/g3-duml-kotlin.md. In
https://github.com/AndriiShramko/shramko-goggles-link read orchestrator/goggles_usb.py (detect), orchestrator/
service_mode.py (the 2-second retry) and orchestrator/tinkerglass_guard.py. Write Android code that finds DJI
Goggles 3 as a USB device (vendor 0x2ca3, product 0x0020, bus name check), stops on bcdDevice 0x0540 to 0x0542, claims only the
DUML bulk interface (interface 4, endpoints 0x04 and 0x85, checked against ff/43/01), sends only the identity request through the g3-duml-kotlin
gate, parses the model and closes. Put every USB call behind a small interface and test all cases on the JVM with a
fake device. Never run it against real goggles: the maintainer does that after review. Commit with `git commit -s`
and open a pull request that links this task and says it was not run on goggles.
```

**Take it:** comment "I'm taking it: g3-usb-handshake" in [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1).
If g3-duml-kotlin is not merged yet, take that first or agree with its taker on the gate's interface.
