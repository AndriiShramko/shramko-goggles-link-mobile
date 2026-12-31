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
[aoa-guard](../tasks/aoa-guard.md) was written to check parsed fields, not raw bytes copied from the PC templates,
so this PR extends its parser to read both layouts: the V1 control packets the PC route uses and the V2 video
packets the phone route uses. The allowlist, the two stages, the identity gate and the frame cap are unchanged —
they are the same rules the PC route earned after real incidents on goggles.

## The accessory identity

In AOA the phone is the accessory and the goggles are the host. The phone answers DJI's accessory request with an
identity; DJI's Virtual Flight recognises the LogicLink accessory by manufacturer `DJI` and model
`com.dji.logiclink`. YMirror and goggles2-android-bridge also accept `WM160` and `com.dji.link` — fallbacks for
goggles or firmware that enumerate under a different name.

The guard's `isDjiAccessory(manufacturer, model)` accepts **only** `DJI` / `com.dji.logiclink`, exactly as
[aoa-guard](../tasks/aoa-guard.md) point 4 specifies, and this note keeps it that way. The wider set is a fallback
we have no evidence we need: the research of 2026-12-13 and YMirror's own reports put Integra and Goggles 2 on
`com.dji.logiclink`. If the maintainer's lab run finds an Integra or Goggles 2 that enumerates as `WM160` or
`com.dji.link`, that is the evidence the separate goggles-safety review needs before the set is widened — not a
reason to widen it now on a guess. Until then a device that is not `DJI` / `com.dji.logiclink` is refused before
the first packet and nothing is sent to it.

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
(Goggles 2) and ZV901 (Integra) destination is type 28 / ID 1 / index `0900`. Inside the payload sits the same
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

The guard sends only its **four whole packets** — heartbeat `00/00`, identity `00/ff`, simulator mode `0b/1a`,
video `0b/53` — and only in the stage that allows them. The Goggles 3 service-mode packet (`0x07/0x64`) is not
among them and never passes. This is unchanged for the phone route.

YMirror's session opens with four commands: a ping (`00/00` to `0x1c`), a version query (`00/ff` to `0x3c`), an
info query (`00/4f` to `0xbc`) and a show (`0b/1a` to `0x1c`), then pings every 500 ms. Read against the guard:

- the **ping** (`00/00` to `0x1c`, payload `00 00 20 00 00 00`) is byte-for-byte the guard's **heartbeat**;
- the **show** (`0b/1a` to `0x1c`, payload `01 01 00 00`) is byte-for-byte the guard's **simulator mode**;
- the **version query** (`00/ff` to `0x3c`, payload `00`) is byte-for-byte the guard's **identity** request — the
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

The two stages are the guard's, unchanged. **Stage 1** — every new open, before the goggles have named themselves —
allows only the identity request (`00/ff`). The session's `identityRequest()` sends it and nothing else. The reply
goes through the guard's gate:

- an exact **Integra** identity (`E3T ZV901 ...`) opens **stage 2**;
- **Goggles 2** (`E3T ZV900 ...`) is experimental, as in the main project: stage 2 opens **only with the app's own
  risk-screen consent** (contract C1). Without it the guard raises `ConsentRefused` (code `goggles2_needs_consent`)
  and nothing more is sent. The app passes the consent flag only after its own risk screen, never by default;
- a **Goggles 3** (`E3T ZV902 ...`) or any other answer **ends the session** — `Goggles3Answered` or
  `IdentityRefused` — and nothing more is sent on this route. Goggles 3 has no Virtual Flight and needs the main
  project's separate chain (#11), so this path never touches it.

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
bitrate — it measures every frame across writes and lets the cap decide. In practice the 56,000-byte cap binds
before the bitrate does: at 16 Mbps and a one-second keyframe interval a keyframe stays under the cap, and a frame
that does not is dropped by the guard, not sent. The stop message tells the user to lower the bitrate.

**How the stream stops.** Three ways, all through the guard, never by killing anything:

1. the identity gate refuses — a Goggles 3, an unknown model, or a Goggles 2 without consent ends the session
   before stage 2, and nothing more is sent;
2. the frame guard stops the stream — three drops in 10 s, no keyframe within 3 s of a drop, or a frame that grows
   past the cap after part was written; every later write raises `FrameTooLarge` and the session ends;
3. the encoder-output gate refuses a frame that is not a well-formed H.264 access unit (see below) — it is never
   packetized.

When the stream stops the app releases the accessory and says what happened in plain language; it never retries with
a different packet, and it never suggests root.

## The encoder-output check

YMirror checks no NAL types; it sends whatever MediaCodec hands it. The main project's `tools/check_h264.py` is the
full rule-by-rule check on a recorded stream — a phone step, deferred to the lab because it needs a real encoder
output on two phones (#12's "done means" asks for `--route integra` on at least two phones). The transport runs the
host-side gate before it packetizes a frame: `EncoderCheck.isWellFormedAccessUnit` requires a non-empty H.264
Annex-B access unit whose start code is present and whose first NAL header carries no reserved bit and a type the
spec defines (1..23). A frame that fails is refused, never packetized. This is the check the open apps lack; the
full `check_h264.py` pass on two phones is the lab remainder.

## Reused or rewritten

**Rewritten from the protocol description, with credit — no YMirror code is copied into this repository.** The
transport (`android/transport`: `LogicLink`, `DumlV2Video`, `EncoderCheck`, `TransportSession`) and the guard's V2
parser are written from `MOBILE_PROTOCOL.md` and the H.264 spec, with YMirror's `Control.kt` / `Video.kt` /
`Session.kt` (GPL-3.0) read as the reference for the handshake order, the chunk size, the timestamp rule and the
never-repeat stamp. Because no GPL code is copied, no GPL header is carried and `NOTICE` needs no new entry for the
transport; the credit chain that does exist — the main project's `duml.py` / `bridge_goggles2.py`, ported from
grom-labs/toolya (AGPL-3.0) — is already in the repository `NOTICE`, and the guard and transport keep the
AGPL-3.0-or-later header and a line of credit to the main project. Had YMirror's code been copied, the issue's
"done means" would require its GPL-3.0-only header and copyright line kept and listed in `NOTICE`, and an APK
containing it under AGPL-3.0 version 3 (GPLv3 section 13); rewriting avoids that and keeps the bytes the phone
sends under our own guard. The design decision the issue asks for is made here: **rewritten, with credit.**

## Safety

The hard rules of [docs/warnings.md](../warnings.md) and the main project's
[safety rules](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/CONTRIBUTING.md#safety-rules-do-not-break-these)
bind this route: Integra, Goggles 2 and Goggles 3 share the USB id, so the model is identified before any video and
nothing is ever sent to a Goggles 3 on this route; only the four allowlisted packets go out, whole, in the stage
that allows them; no DJI app code is used; the frame cap is never raised by a tester; and nothing is tested against
real goggles before the separate goggles-safety review — a contributor's agent never runs the lab check. The phone
writes nothing to the goggles beyond the allowlisted DUML packets; it never touches the goggles' firmware, keys or
calibration. The stream stops through the guard, never by killing anything, and the app releases the accessory and
says what happened in plain language.

## What is tested, and what waits for the lab

The transport is pure Kotlin/JVM — no `android.*`, no `UsbManager`, no sockets — so it is tested on any computer
with no goggles (`android/transport`, 10 JVM tests, the send sink and the clock injected): the LogicLink
round-trip and channels; a V2 video packet parsing as the guard's video template with the phone sender; the
packetizer splitting a 70,000-byte picture over two chunks; video refused in stage 1; an Integra identity opening
stage 2 and video going out on the video channel; a Goggles 2 refused without consent and working with it; a
Goggles 3 ending the session; the frame cap dropping a 60,000-byte frame and a 1000-byte keyframe resyncing; the
encoder gate refusing a malformed frame; and the heartbeat and simulator mode going out as the guard's templates on
the command channel. Each mirrors a rule above and a test in the main project's `tests/test_bridge_goggles2.py`.

What waits for the lab, in order: the goggles-safety review; then `tools/check_h264.py --route integra` on two
phones; then the maintainer's lab on Integra, then testers on Integra and Goggles 2. The open questions only a run
on goggles can answer — whether the 56,000-byte cap can be raised, whether the timestamp encoding paces correctly,
whether a C-to-C cable works or an OTG adapter on the goggles is needed (YMirror says C-to-C works, devilcg says it
fails on Goggles 2) — stay open until then. Nothing in this note is called working before a check on real goggles.