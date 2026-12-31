<!-- title: Android to DJI Goggles Integra and Goggles 2 over USB accessory (AOA): the YMirror transport behind our guard | status: design note + JVM-tested transport, nothing run on goggles | refs #12, stages M2.5-M2.6 | repo: mobile -->

# Android to DJI Goggles Integra and Goggles 2 over USB accessory (AOA) — the phone route behind the guard (design, #12)

**Status: design note plus the transport module (`android/transport`), JVM-tested; nothing here has been run on
goggles.** Refs #12, stages M2.5-M2.6 of [the route](../plan.md#route-to-the-first-android-picture-in-goggles).
It builds on #7 (the app shell, PR #30), #9 (screen capture and the encoder, PR #32), #10 (the USB bus-name pick,
PR #31) and the guard from [aoa-guard](../tasks/aoa-guard.md) (PR #24, `android/guard`). The live checks — the
maintainer's lab on Integra first, then testers — are deferred and tracked in
[AndriiShramko/shramko-goggles-link-mobile#34](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/34);
until then this app is a prototype and **not tested on goggles**.

Sources this note is built from, all read-only: [YMirror](https://github.com/YLabs-FPV/YMirror) (GPL-3.0, Kotlin —
`protocol/Control.kt`, `protocol/Video.kt`, `protocol/Duml.kt`, `goggles/Session.kt`, read from a pinned shallow
clone); goggles-bridge `docs/research/MOBILE_PROTOCOL.md` (the DUML V1 / V2 and LogicLink wire layout, confirmed by
native emulation of DJI's own `libUE4.so`); the main project's `orchestrator/bridge_goggles2.py` (`TEMPLATES`,
`STAGE_TEMPLATES`, `MODELS`, `check_outgoing`, `GuardedTransport`, `MAX_FRAME_BYTES`) and
`tests/test_bridge_goggles2.py`; and part 3 of the [research of 2026-12-13](../research/android-to-goggles-2026-12-13.md).
Facts from those are cited; nothing below is a promise of a number, a date or a version.

## The two routes, and why the phone route is different

The same "More > DJI Virtual Flight" path on the goggles has two ends. The **PC route** (the main project's
`orchestrator/bridge_goggles2.py`) makes the PC the USB host and sends DUML **V1** video — 1023-byte packets,
13 bytes of framing plus 32 bytes of video metadata, 978 encoded bytes each — over the control interface
(`MI_04`). The **phone route** (#12) is the inverse: the goggles in Virtual Flight are the USB host and the phone
is a USB **accessory** under Android Open Accessory (AOA). Nothing is installed on the goggles; the user opens
*More > DJI Virtual Flight* on them and the phone answers DJI's accessory request.

The phone route does not speak V1. Per YMirror and goggles-bridge's `MOBILE_PROTOCOL.md`, it speaks DUML **V2**
video and wraps every packet — control or video — in the **LogicLink** channel prefix. The guard from
[aoa-guard](../tasks/aoa-guard.md) checks parsed fields, not raw bytes copied from the PC templates, and reads both
layouts: the V1 packets both routes use for control, and of V2 the one video packet of the phone route. The four
templates, the two stages, the identity gate and the frame cap are those of the PC route, which earned them after real
incidents on goggles. Two things differ on the phone route, and both are fixed in the guard (`Route.PHONE`): the sender
is the phone's address (type 2 / ID 0) instead of the PC's (`0x2a`), and video goes out in V2 instead of V1. Neither is
proven on goggles yet.

**What speaks against V2 so far.** goggles-bridge tried V2 video over the **PC cable** (the goggles as the USB device,
Goggles 2), with and without LogicLink, from the PC's address and the app's: the screen stayed black in every run, up to
180 s and 10,798 pictures (its first V2 run lost the USB connection after 16.6 s), and only the change to V1 gave a picture (its
[experiments](https://github.com/Ammaar-Alam/goggles-bridge/blob/main/docs/research/EXPERIMENTS.md)). That does not
disprove the accessory route, where the goggles are the host and expect DJI's phone app, but nobody has shown here that
it works. If the first run on goggles stays black, this is the first thing to look at.

## The accessory identity

In AOA the phone is the accessory and the goggles are the host. The phone answers DJI's accessory request with an
identity; DJI's Virtual Flight recognises the LogicLink accessory by manufacturer `DJI` and model
`com.dji.logiclink`. YMirror and goggles2-android-bridge also accept `WM160` and `com.dji.link` — fallbacks for
goggles or firmware that enumerate under a different name.

The guard's `isDjiAccessory(manufacturer, model)` accepts **only** `DJI` / `com.dji.logiclink`, exactly as
[aoa-guard](../tasks/aoa-guard.md) point 4 specifies, and this note keeps it that way. Which name an Integra or a
Goggles 2 really gives is **not known here**: the research of 2026-12-13 only says that YMirror answers to
`com.dji.logiclink` and also to `WM160` and `com.dji.link`. If the maintainer's lab run finds goggles that enumerate
under one of the other two, that is the evidence the separate goggles-safety review needs before the set is widened,
not a reason to widen it now on a guess. `TransportRun.connect`, the only way to a session, asks this function first:
another accessory ends the run before the first packet.

## The packet layout the phone route uses

Every write the phone makes is a LogicLink-wrapped DUML packet. The two layers, both from `MOBILE_PROTOCOL.md`:

**LogicLink** is an optional eight-byte prefix in front of the inner packet: little-endian `<HHI>` — magic `0xcc55`
(on the wire `55 cc`), a channel, and the inner packet length. The video channel is `0x574a` ("Video Stream A"),
the command channel `0x5749`; wrapped video starts with `55 cc 4a 57`. The prefix carries no checksum and its
channel values are separate from USB endpoint numbers. `android/transport`'s `LogicLink.wrap` / `channel` /
`unwrap` are written from this description; the length field is read as the low 16 bits, which is exact for every
valid inner packet because the largest one is 65,465 bytes.

**DUML V2** is the phone route's video packet: a 27-byte header (`55 18 08`, then total length, `(ack & 7) << 5`,
sequence, sender, sender index, receiver, receiver index, a CRC-8 of bytes 0..22, command set, command ID), then
the payload, then a CRC-16. V2 video is command `0b/53`, ACK 3, sender type 2 / ID 0 / index `0101`; the ZV900
(Goggles 2) destination is type 28 / ID 1 / index `0900`. The protocol page gives that address for ZV900 only; that the
Integra (ZV901) has the same one is our assumption, not proven. The sequence is 32 bits here and 16 bits in V1. The
guard compares this header byte for byte; only the length, the sequence and the checksums may differ.

Inside the payload sits the same
**32-byte video metadata** the PC route uses — the multi-fragment flag, the last-fragment flag, the 32-bit fragment
counter, the timestamp, the metadata size (32), the chunk size and the first-fragment flag — then up to **65,404**
encoded bytes. The largest inner V2 video packet is therefore 65,465 bytes (65,473 with LogicLink), which is where
the 65,404 chunk size comes from. The CRC-8 (seed `0x77`, reflected polynomial `0x8c`) and CRC-16 (seed `0x3692`,
reflected polynomial `0x8408`) are the guard's, shared between the V1 and V2 parsers.

The **timestamp** is the one field with a subtlety. `MOBILE_PROTOCOL.md` is exact here, confirmed by native
emulation of DJI's own binary: the send routine samples the system clock, keeps the **low 32 bits** and
**sign-extends to 64** (the controlled time `1794000000123` ms yields `7b 94 bb b2 ff ff ff ff`). The transport
writes the stamp sign-extended, as the protocol says. YMirror writes the high 32 bits as `0xff ff ff ff`
unconditionally, which agrees with sign-extension over the current date range (where the low 32 bits of the system
millisecond count are negative); it also ORs a `0x4000_0000` floor into its clock base because "the goggles stall on
a clock that starts near zero." Our transport injects its clock and the app layer (#30's shell) supplies wall-clock
milliseconds — billions, never near zero — so the floor is not needed here; if a lab run ever shows a near-zero
stamp stalling the goggles, the floor is the first thing to add. The stamp is never repeated: the session keeps the
last one and forces each new stamp at least one greater, as YMirror does. Whether the exact stamp encoding paces the
goggles correctly is a lab question, not a JVM one — the guard and the JVM tests do not inspect it.

## The allowlist, and YMirror's two queries

What this section and the next ones say about YMirror's code was read by the author of the first version of this note;
the review of this change had no copy of YMirror and did not check it.

The guard sends only its **four whole packets** — heartbeat `00/00`, identity `00/ff`, simulator mode `0b/1a`,
video `0b/53` — and only in the stage that allows them. The Goggles 3 service-mode packet (`0x07/0x64`) is not
among them and never passes. A packet is compared as a whole: sender, receiver, flags, command and payload.

YMirror's session opens with four commands: a ping (`00/00` to `0x1c`), a version query (`00/ff` to `0x3c`), an
info query (`00/4f` to `0xbc`) and a show (`0b/1a` to `0x1c`), then pings every 500 ms. Read against the guard:

- the **ping** (`00/00` to `0x1c`, payload `00 00 20 00 00 00`) has the fields of the guard's **heartbeat**;
- the **show** (`0b/1a` to `0x1c`, payload `01 01 00 00`) has the fields of the guard's **simulator mode**;
- the **version query** (`00/ff` to `0x3c`, payload `00`) has the fields of the guard's **identity** request — the
  phone route's identity request *is* YMirror's version query, so it is not an extra packet at all;
- the **info query** (`00/4f` to `0xbc`, a 9-byte payload) is the only one **outside the four templates**: `0x4f`
  is not a command this path sends and `0xbc` is not a receiver it addresses. The guard refuses it.

So the answer to "are YMirror's version and info queries needed" is **no**. The version query is redundant — the
identity request the session already sends at stage 1 is the same packet. The info query asks for firmware details
the video path does not use: the identity gate has already proven the model (`ZV901` / `ZV900`) before any video
goes out, which is the only thing the info query would tell us that matters here. The four templates are
sufficient; the info query is dropped, and the guard would drop it anyway. (The research of 2026-12-13 counts the
version and info queries as "two queries outside the four templates"; read against the guard's parsed fields the
version query lands on the identity template, and only the info query is genuinely outside.)

## The identity gate

The two stages are the PC route's. **Stage 1** — every new connection, before the goggles have named themselves —
allows only the identity request (`00/ff`). The guard judges the answer itself, from the bytes read: a whole packet with
valid checksums, from 28/1 to us, the response bit, our own sequence, status `00`. Anything else is no answer, and no
caller can tell the guard a model name. The answer goes through the gate:

- an exact **Integra** identity (`E3T ZV901 ...`) opens **stage 2**;
- **Goggles 2** (`E3T ZV900 ...`) is experimental, as in the main project: stage 2 opens **only with the app's own
  risk-screen consent** (contract C1). Without it the guard raises `ConsentRefused` (code `goggles2_needs_consent`)
  and nothing more is sent. The app passes the consent flag only after its own risk screen, never by default;
- a **Goggles 3** (`E3T ZV902 ...`) or any other answer **ends the session** — `Goggles3Answered` or
  `IdentityRefused` — and nothing more is sent on this route. Goggles 3 has no Virtual Flight and needs the main
  project's separate chain (#11), so this path never touches it. The refusal is final for the whole run: a new
  connection is refused too, until a person starts again.

**The order of a connection** is the PC program's: identity (one request, 1.5 s to answer), heartbeat, identity again,
simulator mode, and a picture only after the goggles answered simulator mode with `00`. Every step waits for the answer
to the one before; a request without one is repeated after 0.5 s, three times at most, and the whole start may take 4 s.
Then a heartbeat goes out every 0.5 s and three without an answer end the connection. A run asks for the identity at
three connections without an answer, then it ends. A cable that was pulled, a write that failed or a new connection ends
the session, and the next session asks for the identity again: on the same port another model may be plugged in. The
caller can only step a session and hand it pictures (`android/transport`, `TransportSession`), and one lock covers check
and write, so two threads cannot pass a check together.

One difference from the PC program: an answer other than `00` to simulator mode (`d6`, when the Virtual Flight screen is
not open) ends the run at once. The PC program does the same at the first start and waits 5, 10 and 45 s only when a
picture was on the screen before.

**Stage 2** allows all four templates. This is the model check before video the open apps lack: no video packet is
ever packetized until the goggles have named themselves as an Integra or a consented Goggles 2.

## The frame-size cap, the bitrate ceiling, and how the stream stops

The cap is the guard's `FrameGuard`, ported from the main project's `GuardedTransport`: **56,000 bytes, never
raised.** A frame over the cap of which nothing has gone out is **dropped whole**; the frames after it are dropped
until one that **starts with a keyframe** (a resync); and the stream **stops** on any of three rules — three drops
within 10 s, no keyframe within 3 s of a drop, or a frame that grows past the cap after part of it was already
written (those bytes can not be taken back, so it stops exactly as the first oversize frame did). The cap stays at
56,000 until a lab run under the guard and the review say otherwise; testers never raise it. This is the rule the
PC route earned after a large keyframe once turned the goggles' screen black until a power cycle — YMirror's
protocol notes claim the Android route has no size limit, and that claim is what the lab run will test, not what
the app assumes.

The **bitrate ceiling** is the encoder's, set in the app layer (#9's capture and #30's shell), not in the transport:
the encoder starts at the lowest bitrate it offers and is capped at **16 Mbps**, the value the main project's stop
message recommends (`--bridge-bitrate-mbps=16`; the PC route's choices run 8-40). The transport does not set the
bitrate — it measures every frame across writes and lets the cap decide. Whether a phone's keyframes stay under the cap
at 16 Mbps is **not measured**. goggles-bridge measured a keyframe of 67 KB at 20 Mbps with an encoder buffer of eight
frames, on a PC; what a phone's encoder does was not looked at. If keyframes are over the cap, the stream stops at the
third one within ten seconds, so this has to be measured on phones before any run on goggles.

**How the stream stops.** Three ways, all through the guard, never by killing anything:

1. the identity gate refuses — a Goggles 3, an unknown model, or a Goggles 2 without consent ends the session
   before stage 2, and nothing more is sent;
2. the frame guard stops the stream — three drops in 10 s, no keyframe within 3 s of a drop, or a frame that grows
   past the cap after part was written; every later write raises `FrameTooLarge` and the session ends;
3. the encoder-output gate refuses a frame that does not start as H.264 (see below) — it is never packetized; the
   session goes on.

The first two end the run: no later write and no new connection gets through. **There is no app code for this route
yet**, so nobody releases the accessory and nobody tells the person what happened. Whoever writes it has to do both, in
plain language, without a retry with a different packet and without suggesting root.

## The encoder-output check

YMirror checks no NAL types; it sends whatever MediaCodec hands it. The main project's `tools/check_h264.py` is the
full rule-by-rule check on a recorded stream — a phone step, deferred to the lab because it needs a real encoder
output on two phones (#12's "done means" asks for `--route integra` on at least two phones). The transport runs the
host-side gate before it packetizes a frame: `EncoderCheck.startsWithNal` requires an Annex-B start code and a first
NAL header without the forbidden bit and with a type H.264 defines (1 to 16 and 19 to 21). It looks at the first NAL
only, so it says that the bytes start as H.264, not that the access unit is well formed. A frame that fails is refused,
never packetized. The full `check_h264.py` pass on two phones is the lab remainder.

## Reused or rewritten

**Rewritten from the protocol description, with credit — no YMirror code is copied into this repository.** The
transport (`android/transport`: `LogicLink`, `DumlV2Video`, `EncoderCheck`, `TransportRun`, `TransportSession`) and
the guard's V2 parser are written from `MOBILE_PROTOCOL.md` and the H.264 spec, with YMirror's `Control.kt` / `Video.kt` /
`Session.kt` (GPL-3.0) read as the reference for the handshake order, the chunk size, the timestamp rule and the
never-repeat stamp. Because no GPL code is copied, no GPL header is carried; `NOTICE` names the protocol page the
packets are written from. The credit chain that does exist — the main project's `duml.py` / `bridge_goggles2.py`, ported from
grom-labs/toolya (AGPL-3.0) — is already in the repository `NOTICE`, and the guard and transport keep the
AGPL-3.0-or-later header and a line of credit to the main project. Had YMirror's code been copied, the issue's
"done means" would require its GPL-3.0-only header and copyright line kept and listed in `NOTICE`, and an APK
containing it under AGPL-3.0 version 3 (GPLv3 section 13); rewriting avoids that and keeps the bytes the phone
sends under our own guard. The design decision the issue asks for is made here: **rewritten, with credit.**

## Safety

The hard rules of [docs/warnings.md](../warnings.md) and the main project's
[safety rules](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/CONTRIBUTING.md#safety-rules-do-not-break-these)
bind this route: Integra, Goggles 2 and Goggles 3 share the USB id, so the model is identified before any video and
nothing but the identity request is ever sent to a Goggles 3 on this route; only the four allowlisted packets go out, whole, in the stage
that allows them; no DJI app code is used; the frame cap is never raised by a tester; and nothing is tested against
real goggles before the separate goggles-safety review — a contributor's agent never runs the lab check. The phone
writes nothing to the goggles beyond the allowlisted DUML packets; it never touches the goggles' firmware, keys or
calibration. The stream stops through the guard, never by killing anything. Nothing in the app uses these libraries
until a person decides so (`tests/test_android_shell.py` checks it).

## What is tested, and what waits for the lab

The transport is pure Kotlin/JVM — no `android.*`, no `UsbManager`, no sockets — so it is tested on any computer
with no goggles (`android/guard` 25 and `android/transport` 27 JVM tests; the goggles are a script, the send sink and the
clocks injected). They cover the packets byte for byte (goggles-bridge's own V2 packet for the same picture, sequence and
time), every field of every template, the order and the times of a connection, no picture before simulator mode is
answered, the final refusal, the new question after a new connection, two threads, the frame cap and the encoder check.
Each mirrors a rule above and a test in the main project's `tests/test_bridge_goggles2.py`.

What waits for the lab, in order: the goggles-safety review; then `tools/check_h264.py --route integra` on two
phones; then the maintainer's lab on Integra, then testers on Integra and Goggles 2. The open questions only a run
on goggles can answer — whether V2 gives a picture on the accessory route at all, whether the goggles answer control
packets from the phone's address, whether the Integra takes the Goggles 2 address, which accessory name they give,
whether the 56,000-byte cap can be raised, whether the timestamp encoding paces correctly,
whether a C-to-C cable works or an OTG adapter on the goggles is needed (YMirror says C-to-C works, devilcg says it
fails on Goggles 2) — stay open until then. Nothing in this note is called working before a check on real goggles.
