<!-- title: [Phone] Kotlin port of the main project's Virtual Flight guard (allowlist, model gate, frame cap), JVM tests, no device | labels: enhancement, help wanted, code-agent, level: agent-200 | repo: mobile -->

**Level:** `level: agent-200` · **Part of:** [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1),
stage M2.4 of [the route](../plan.md#route-to-the-first-android-picture-in-goggles), needed by
[#12](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/12) · **Needs:** a coding agent on a top
plan, or Kotlin yourself. **No phone and no goggles:** everything is tested on the JVM with a fake link.

## Goal

The open Android apps for Integra and Goggles 2 (YMirror, goggles2-android-bridge) send whatever their code builds:
no allowlist of packets, no check of the goggles' model before video, no limit on frame size. The main project's PC
route has all three in `orchestrator/bridge_goggles2.py`, each written after a real incident on goggles. Our phone app
(#12) may only send through the same guard. This task ports that guard to Kotlin as a small library with no Android
types, so that it is tested on any computer and #12 only has to wire it in.

## What the guard must do (from `orchestrator/bridge_goggles2.py` and `tests/test_bridge_goggles2.py`)

1. **Allowlist of whole packets.** Exactly four command templates: heartbeat `00/00`, identity `00/ff`, simulator
   mode `0b/1a`, video `0b/53` (`TEMPLATES`). Anything else, a partial packet or bytes that do not parse as a packet,
   is refused with an error and nothing is written. The Goggles 3 service-mode packet (`0x07/0x64`) never passes.
2. **Stages.** Stage 1 allows only the identity request (`STAGE_TEMPLATES`). Stage 2 (all four) opens only after a
   reply that names Integra (`ZV901`) or Goggles 2 (`ZV900`); a reply naming Goggles 3 (`zv902`) or anything else ends
   the session (`Goggles3Answered`, `IdentityRefused`). Goggles 2 is experimental in the main project: stage 2 opens
   for `ZV900` only with the user's explicit consent (contract C1, `ConsentRefused`); Integra never needs it. Port
   that too, as a flag the app passes after its own risk screen.
3. **Frame cap 56,000 bytes, never raised** (`MAX_FRAME_BYTES`). A larger frame is dropped whole; frames are then
   dropped until one that starts with a keyframe; the stream stops on 3 drops within 10 s, on no keyframe within 3 s
   of a drop, or on a frame that grows past the cap after part of it was written (`GuardedTransport`, `DROP_LIMIT`,
   `DROP_WINDOW_S`, `RESYNC_LIMIT_S`). The clock is injected so tests do not sleep.
4. **Accessory identity.** A pure function that accepts only manufacturer `DJI` and model `com.dji.logiclink` (the
   apps above also accept `WM160` and `com.dji.link`; we do not until a review says why).

**Packet layout.** The PC route sends DUML V1; the phone route (per YMirror and goggles-bridge's
`docs/research/MOBILE_PROTOCOL.md`) wraps packets differently. The guard checks parsed fields (command set, command
id, receiver, length, checksum), not raw bytes copied from the PC templates. Write down which layout you parse and
where you read it. YMirror also sends an info query (`00/4f` to `0xBC`) that is outside the four templates: the guard
refuses it, and whether the phone route needs it is decided in #12's design note, not here.

## Done means

- [ ] `android/guard/` (Kotlin, no `android.*` imports): `Guard` (stage, `checkOutgoing`, counters), `FrameGuard`
      (cap, drop, resync, stop), `isDjiAccessory(manufacturer, model)`, typed errors. If `android/` does not exist yet
      (#7 not merged), make it a plain Kotlin JVM Gradle module with its own test task, without committing any
      `gradle-wrapper.jar` or other binary, and say in #1 so #7 can include it.
- [ ] JVM unit tests, one per rule, named after the main project's tests they mirror (for example
      `test_allowlist_is_exactly_the_four_virtual_flight_commands`, `test_service_mode_packet_never_passes_the_guard`,
      `test_frame_limit_is_56000_and_never_raised`, `test_frame_guard_drops_a_larger_frame_and_stops_after_three`,
      `test_identity_gate_sends_simulator_mode_only_to_zv900_zv901`), with a link to each source test in a comment.
- [ ] A negative check in the PR: change the cap to 56,001 or add a fifth template, show that the tests fail, undo.
- [ ] Ported code keeps a line of credit to the main project (same license, AGPL-3.0-or-later). If you take anything
      from goggles-bridge or YMirror (both GPL-3.0 only), that file keeps their license header and copyright line
      and is listed in `NOTICE`; better, write it from the protocol description.
- [ ] `python tools/check_ui.py` ends with `0 faults`; `python -m pytest -q tests` passes; the Kotlin tests pass.

## Files to touch

`android/guard/` (new), `NOTICE` (only if third-party code is used). Nothing in `ui/`.

## Safety

No USB, no `UsbManager`, no sockets in this task: the guard is pure logic and the tests use a fake link. Code that
sends to goggles is #12 and needs a separate goggles-safety review. Rules: [AGENTS.md](../../AGENTS.md) ("Goggles
safety"), the main project's [safety rules](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/CONTRIBUTING.md#safety-rules-do-not-break-these)
and [warnings](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/docs/warnings.md).

## Give this to your AI agent

```
Repository: https://github.com/AndriiShramko/shramko-goggles-link-mobile (fork it first, ask me before any push).
Read AGENTS.md and docs/tasks/aoa-guard.md. In https://github.com/AndriiShramko/shramko-goggles-link read
orchestrator/bridge_goggles2.py (TEMPLATES, STAGE_TEMPLATES, MODELS, check_outgoing, GuardedTransport with its drop
and resync rules, MAX_FRAME_BYTES, the identity gate and the Goggles 2 consent, contract C1) and tests/test_bridge_goggles2.py. In https://github.com/Ammaar-Alam/goggles-bridge
read docs/research/MOBILE_PROTOCOL.md for the phone-side packet layout (GPL-3.0-only: do not copy code from it).
Write android/guard/: a Kotlin library with no android.* imports that refuses every packet outside the four
templates, opens stage 2 only after an identity reply naming ZV901 (Integra) or ZV900 (Goggles 2, only with a
consent flag), caps frames at 56000 bytes with drop,
keyframe resync and the three stop rules (inject the clock), and accepts only the accessory DJI/com.dji.logiclink.
Write one JVM unit test per rule, named after the main project's test it mirrors. Show me a negative check (cap
56001 makes a test fail), then undo it. No USB, no sockets, no Android APIs. Run the tests and
`python tools/check_ui.py` (0 faults). Commit with `git commit -s`.
```

**Take it:** comment "I'm taking it: aoa-guard" in [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1).
You will be credited in CONTRIBUTORS.md.
