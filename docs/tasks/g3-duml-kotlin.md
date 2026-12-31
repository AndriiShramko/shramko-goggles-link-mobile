<!-- title: [Phone] Kotlin port of the main project's Goggles 3 DUML packets and send rules, JVM tests, no device | labels: enhancement, help wanted, code-agent, level: agent-200 | repo: mobile -->

**Level:** `level: agent-200` · **Part of:** [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1),
stage M3.2 of [the route](../plan.md#route-to-the-first-android-picture-in-goggles), needed by
[g3-usb-handshake](g3-usb-handshake.md) and [#11](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/11)
· **Needs:** a coding agent on a top plan, or Kotlin yourself, and Python 3 to make the test vectors. **No phone and
no goggles:** everything is tested on the JVM.

## Goal

To drive DJI Goggles 3 the phone sends them a few short DUML packets, exactly the ones the PC program sends: the
identity request, the handshake, and one packet that switches on their service mode. Nothing else, ever. The main
project keeps these packets and their rules in pure code with no I/O: `orchestrator/duml.py` (ported from
grom-labs/toolya, AGPL-3.0), with `orchestrator/tinkerglass_guard.py` and `orchestrator/device_profiles.py`. This task
ports them to a small Kotlin library with no Android types, so that it is tested on any computer and the USB code
only has to call it.

## What it must do (read `duml.py` and `tests/test_duml.py` in the main project)

1. **Framing and checksums:** `crc8` (reflected 0x8C, init 0x77), `crc16` (reflected 0x8408, init 0x3692), `frame`,
   `make_pkt`. At load, build the known service-mode packet and compare it with `550e04662a1b112740076401349d`, as
   `duml.py` does at import; if it differs, the library refuses to build any packet.
2. **The packets:** `identity_pkt`, `adb_enable_pkt`, `enable_plan` (the 4 init packets, the 24 handshake packets,
   the one enable packet, the expected reply, the two ports), `pkt_kind`, `parse_identity`. Same bytes as Python for
   the same inputs: write a short script that prints test vectors from the main project's `duml.py` and keep its
   output as test data, with the main project's commit hash in the file.
3. **Send rules, as one gate every packet passes:**
   - a device not yet identified as `zv902` (Goggles 3) gets **only** the identity request `00/ff` (the main
     project's device-safety rule 2);
   - after a `zv902` reply: the handshake and the single enable packet `0x07/0x64` to WMS target `0x1B`, exactly as
     `enable_plan` builds them;
   - anything else is refused with an error and nothing is sent: other command ids, other targets, partial packets,
     bytes that do not parse.
4. **Not ported, on purpose:** `dev_scan_candidates` (the developer-only 0x60-0x6F scan) and everything N3
   (`n3_cmd_pkt` and the `N3_*` values). Add a test that no public function can build a packet with cmd_set `0x07`
   and a cmd_id from 0x60 to 0x6F other than 0x64.
5. **tinkerglass check as pure logic:** goggles with bcdDevice `0x0540` to `0x0542` run tinkerglass' USB mode; the gate refuses
   before the first packet (from `tinkerglass_guard.py`). The USB code passes the descriptor value in.

## Done means

- `android/duml/` builds with Gradle and its JVM tests pass in CI; the test vectors match the Python output.
- A test for each rule in point 3, point 4 and point 5, each shown failing when the rule is removed (say how you
  checked that in the PR).
- Every ported file starts with a header naming the source file in the main project and toolya (AGPL-3.0), and
  `NOTICE` lists them. This repository is AGPL-3.0 too.

## Files to touch

`android/duml/` (new), `NOTICE`. Nothing in `ui/`. No `UsbManager`, no sockets: that is
[g3-usb-handshake](g3-usb-handshake.md).

## Safety

This library is the only place where packets for Goggles 3 are built, so the gate is the point of the task. Code that
sends to goggles needs a separate goggles-safety review. Rules: [AGENTS.md](../../AGENTS.md) ("Goggles safety"), the
main project's [safety rules](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/CONTRIBUTING.md#safety-rules-do-not-break-these)
and [warnings](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/docs/warnings.md). Never connect
anything to real goggles for this task.

## Give this to your AI agent

```
Repository: https://github.com/AndriiShramko/shramko-goggles-link-mobile (fork it first, ask me before any push).
Read AGENTS.md and docs/tasks/g3-duml-kotlin.md. In https://github.com/AndriiShramko/shramko-goggles-link read
orchestrator/duml.py, orchestrator/device_profiles.py, orchestrator/tinkerglass_guard.py and tests/test_duml.py.
Port the packets and send rules to a Kotlin library in android/duml/ with no Android types and JVM tests, exactly as
the task file says: same bytes as Python (make test vectors with a small script and keep them as test data), one
gate that lets only the identity request through until a zv902 reply, then only the handshake and the single 0x64
enable packet; do not port dev_scan_candidates or anything N3. Show each rule's test failing when the rule is
removed. Put the source header on every ported file and list it in NOTICE. Never connect anything to real goggles.
Commit with `git commit -s` and open a pull request that links this task.
```

**Take it:** comment "I'm taking it: g3-duml-kotlin" in [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1).
