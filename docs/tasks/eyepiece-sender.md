<!-- title: [Phone] Android: send the test recording to a stand-in receiver in the Eyepiece protocol (no goggles) | labels: enhancement, help wanted, code-agent, level: agent-200 | repo: mobile -->

**Level:** `level: agent-200` · **Part of:** [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1),
stage M3.2 of [the route](../plan.md#route-to-the-first-android-picture-in-goggles) · **Needs:** a coding agent on a top
plan, an Android phone with USB debugging, a PC with `adb`. **No goggles.** Builds on
[#7](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/7) (app shell),
[#9](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/9) (capture and encoder) and
[fake-receiver](fake-receiver.md).

## Goal

The Goggles 3 route ends in one TCP connection from the phone to our receiver on the goggles, in the Eyepiece
protocol. This task writes that sender in Kotlin and proves it against the PC stand-in receiver
(`tools/fake_receiver.py`), with the phone's own screen as the source. The only difference left for the real goggles
is the USB and ADB part (stage M3.4).

## Done means

- [ ] `android/.../eyepiece/` (Kotlin, no Android types in the protocol code so it is unit-tested on the JVM):
      header writer and reader for the 8-byte little-endian header (`'E' 'P' type flags u32 len`), `EP_STREAM` before
      any video, `EP_VIDEO` with `pts_us` and exactly one Annex-B access unit, keyframe flag only on IDR,
      `EP_PING`, `EP_CTRL` quit on stop; reads `EP_INFO`, `EP_FRAME`, `EP_PONG` and ignores unknown types safely.
      Values and layouts exactly as in the main project's `eyepiece-pc/ep_protocol.py`.
- [ ] Unit tests on the JVM: byte-exact headers against vectors taken from `ep_protocol.py` (write them down in the
      test with their source line), a stream that starts with VIDEO is refused by the sender itself, an access unit
      without AUD gets one inserted (`00 00 00 01 09 f0`) or is refused, never sent as is.
- [ ] A developer action in the app (behind the existing UI; the Start button stays off): "Send a test to a PC" that
      connects to `127.0.0.1:42420` (reached through `adb reverse tcp:42420 tcp:42420`), streams the screen for N
      seconds and stops cleanly with `EP_CTRL` quit.
- [ ] The PR has the fake receiver's output from at least one phone (model, Android version): all checks PASS, or
      which rule the phone's encoder breaks.
- [ ] `python tools/check_ui.py` ends with `0 faults`; the Android unit tests pass in CI.

## Files to touch

`android/` (new package for the protocol, its tests, the developer action), strings in all `ui/i18n/*.json` if the
page shows anything new. Nothing in `ui/` may talk to devices.

## Safety

No USB code and no goggles in this task: the phone talks only to `127.0.0.1` through `adb reverse`. Do not add any
DUML, service-mode or ADB-client code here; that is stage M3.4 with its own goggles-safety review.

## Give this to your AI agent

```
Repository: https://github.com/AndriiShramko/shramko-goggles-link-mobile (fork it first, ask me before any push).
Read AGENTS.md, docs/plan.md (route, stage M3.2), docs/tasks/eyepiece-sender.md and docs/tasks/fake-receiver.md.
In https://github.com/AndriiShramko/shramko-goggles-link read docs/ARCHITECTURE.md ("The Eyepiece protocol") and
eyepiece-pc/ep_protocol.py. In android/: write a Kotlin Eyepiece sender in a package with no Android imports (header
writer/reader, STREAM before VIDEO, one Annex-B access unit per VIDEO, keyframe flag only on IDR, AUD inserted when
missing, CTRL quit on stop) with JVM unit tests whose byte vectors are taken from ep_protocol.py. Add a developer
action "Send a test to a PC" that streams the MediaProjection/MediaCodec output to 127.0.0.1:42420 for N seconds.
No USB, no DUML, no ADB client code. Then walk me through: adb reverse tcp:42420 tcp:42420, python
tools/fake_receiver.py, the action on my phone; put the receiver's output in the PR. Run the unit tests and
`python tools/check_ui.py` (0 faults). Commit with `git commit -s`.
```

**Take it:** comment "I'm taking it: eyepiece-sender" in [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1),
or in this task's own issue once it has one. You will be credited in CONTRIBUTORS.md.
