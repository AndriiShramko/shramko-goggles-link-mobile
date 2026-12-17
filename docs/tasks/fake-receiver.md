<!-- title: [Phone] tools/fake_receiver.py: a stand-in for the Goggles 3 receiver on your PC, to test a phone sender without goggles | labels: enhancement, help wanted, code-agent, level: agent-100 | repo: mobile -->

**Level:** `level: agent-100` · **Part of:** [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1),
stage M3.2 of [the route](../plan.md#route-to-the-first-android-picture-in-goggles) · **Needs:** Python 3.9+, `ffprobe`
installed by you. **No phone and no goggles** to build it; an Android phone with USB debugging only for the optional
end-to-end check.

## Goal

On DJI Goggles 3 the picture goes to our receiver (Eyepiece) over one TCP connection that `adb forward` carries over
USB. The main project already has a fake receiver inside its loopback test (`eyepiece-pc/selftest.py`,
`FakeReceiver` and `checks()`), but it listens on a random local port and only inside that test. A phone sender
needs a stand-in it can talk to **without goggles**: the PC listens on port 42420, `adb reverse tcp:42420 tcp:42420`
lets the phone reach it over the cable, and the PC says PASS or FAIL for what the phone sent.

## Done means

- [ ] `tools/fake_receiver.py [--port 42420] [--frames N] [--out FILE] [--json]`: listens on 127.0.0.1 only, accepts
      one sender, answers like the real receiver does in `FakeReceiver` (an `EP_INFO` first, an `EP_FRAME` per
      picture), saves the received Annex-B stream, and prints the same named checks as the main project's
      `checks()`: `STREAM` first, 1920x1080 H.264, keyframe flag equals IDR, every picture starts with an AUD and
      keyframes carry SPS, no B-frames, one reference frame (via the user's `ffprobe`). Exit 0 on all PASS.
- [ ] The Eyepiece message format comes from the main project's `eyepiece-pc/ep_protocol.py` (AGPL-3.0-or-later, the
      same license): either a ported copy with a credit line at the top, or a small loader that imports it from a
      checkout path given by `--main-repo`. Say which in the PR and why.
- [ ] `tests/test_fake_receiver.py`: a tiny Python sender in the test sends a good stream (from a file the test
      makes with ffmpeg) and three bad ones (VIDEO before STREAM, a keyframe flag on a non-IDR, a picture without
      AUD); each verdict is checked. Skips with a message when ffmpeg is missing.
- [ ] `docs/guides/test-a-phone-sender-without-goggles.md`: the steps (`adb reverse`, start the fake receiver, start
      the phone sender), plain words, for a person with no programming.
- [ ] `python tools/check_ui.py` ends with `0 faults`; `python -m pytest -q tests` passes.

## Files to touch

`tools/fake_receiver.py`, `tests/test_fake_receiver.py`, `docs/guides/test-a-phone-sender-without-goggles.md`
(all new). If you port `ep_protocol.py`: `tools/ep_protocol.py` with its credit line, and a line in `NOTICE`.

## Safety

Listens on 127.0.0.1 only, never on all interfaces; runs nothing it receives; nothing touches goggles.

## Give this to your AI agent

```
Repository: https://github.com/AndriiShramko/shramko-goggles-link-mobile (fork it first, ask me before any push).
Read AGENTS.md and docs/tasks/fake-receiver.md. In https://github.com/AndriiShramko/shramko-goggles-link read
docs/ARCHITECTURE.md ("The Eyepiece protocol"), eyepiece-pc/ep_protocol.py, eyepiece-pc/annexb.py and
eyepiece-pc/selftest.py (FakeReceiver, malformed(), checks()).
Write tools/fake_receiver.py: listen on 127.0.0.1:42420 (option --port), accept one sender, send EP_INFO first and
EP_FRAME per picture like FakeReceiver, save the received Annex-B to --out, then print the named PASS/FAIL checks of
selftest.checks() that make sense without the sender's stats, using my own ffprobe; exit 1 on any FAIL. The
protocol code is AGPL-3.0-or-later like this repo: port it with a credit line or load it from --main-repo.
Write tests/test_fake_receiver.py with a small test sender (one good stream, three planted faults) and
docs/guides/test-a-phone-sender-without-goggles.md (adb reverse tcp:42420 tcp:42420, then start both sides).
Never listen on 0.0.0.0. Run `python -m pytest -q tests` and `python tools/check_ui.py` (0 faults). Show me the
diff, commit with `git commit -s`.
```

**Take it:** comment "I'm taking it: fake-receiver" in [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1),
or in this task's own issue once it has one. You will be credited in CONTRIBUTORS.md.
