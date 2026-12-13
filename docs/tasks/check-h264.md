<!-- title: [Phone] tools/check_h264.py: check a recorded H.264 file against the goggles' decoder rules (no phone, no goggles) | labels: enhancement, help wanted, code-agent, level: agent-100 | repo: mobile -->

**Level:** `level: agent-100` · **Part of:** [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1),
stage M2.3 of [the route](../plan.md#route-to-the-first-android-picture-in-goggles) · **Needs:** Python 3.9+, `ffmpeg`
and `ffprobe` installed by you (nothing is bundled). **No phone and no goggles.** Split out of
[#9](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/9) so it can start today.

## Goal

A phone's hardware encoder must give a stream the goggles' decoder accepts. Before any phone code exists, we want
one command that reads an H.264 file and says, rule by rule, whether the goggles would take it. Later the Android
app's test recordings (#9) and every phone report are checked with it.

## The rules to check

From the main project's [docs/ARCHITECTURE.md](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/docs/ARCHITECTURE.md)
("Encoder requirements") and its loopback test `eyepiece-pc/selftest.py` (`malformed()`, `checks()`):

1. Annex-B byte stream (start codes), H.264.
2. Exactly 1920x1080 (the panel has no scaler).
3. Every access unit starts with an access unit delimiter (NAL type 9).
4. Every keyframe (IDR, NAL 5) carries its SPS (NAL 7) and PPS (NAL 8).
5. No B-frames; one reference frame (`refs` = 1 from ffprobe when it reports it).
6. One slice per picture (count NAL 1/5 per access unit).
7. Regular keyframes: report the largest gap between keyframes in frames.
8. For the Integra / Goggles 2 route: report the largest frame in bytes and fail when any frame is larger than
   56,000 bytes (the main project's `MAX_FRAME_BYTES` in `orchestrator/bridge_goggles2.py`: larger frames left the
   goggles' screen black until a power cycle). Option `--route integra` turns this rule on.

## Done means

- [ ] `tools/check_h264.py FILE [--route goggles3|integra] [--json]`: prints one PASS/FAIL line per rule, a short
      summary (pictures, keyframes, largest frame, largest keyframe gap), exit code 0 when all pass, 1 otherwise.
      Pure Python for the NAL split (no third-party Python packages); `ffprobe` only for size, `refs` and B-frames.
- [ ] `tests/test_check_h264.py`: makes small test files with the user's own `ffmpeg` (`testsrc` at 1920x1080 with
      `-bf 0 -refs 1 -bsf:v h264_metadata=aud=insert` for a good file; a planted bad file per rule: B-frames on,
      1280x720, no AUD, `-slices 4`, a huge keyframe for `--route integra`) and checks each verdict. Tests are skipped
      with a clear message when `ffmpeg` is missing.
- [ ] `docs/research/encoder-rules.md`: the rules above with their sources, and how to record a test file on a PC
      with ffmpeg for comparison.
- [ ] `python tools/check_ui.py` ends with `0 faults`; `python -m pytest -q tests` passes.

## Files to touch

`tools/check_h264.py` (new), `tests/test_check_h264.py` (new), `docs/research/encoder-rules.md` (new). Nothing else.

## Safety

Nothing here touches a phone, USB or goggles. Do not copy code from projects without a license; the main project's
`eyepiece-pc/annexb.py` is AGPL-3.0-or-later like this repository, so you may port it with a line of credit.

## Give this to your AI agent

```
Repository: https://github.com/AndriiShramko/shramko-goggles-link-mobile (fork it first, ask me before any push).
Read AGENTS.md and docs/tasks/check-h264.md. In https://github.com/AndriiShramko/shramko-goggles-link read
docs/ARCHITECTURE.md ("Encoder requirements"), eyepiece-pc/annexb.py, eyepiece-pc/selftest.py (malformed(), checks())
and the MAX_FRAME_BYTES lines of orchestrator/bridge_goggles2.py.
Write tools/check_h264.py: split an Annex-B H.264 file into access units at AUD (NAL 9), check the 8 rules of the
task (1920x1080, AUD first, SPS+PPS on every IDR, no B-frames, refs 1, one slice per picture, keyframe gaps,
and with --route integra every frame <= 56000 bytes), print PASS/FAIL per rule, exit 1 on any FAIL, --json for
machine output. Use only the Python standard library plus my own ffprobe for size/refs/B-frames.
Write tests/test_check_h264.py that generates a good file and one bad file per rule with my ffmpeg and checks every
verdict (skip with a message if ffmpeg is missing). Write docs/research/encoder-rules.md with the sources.
Run `python -m pytest -q tests` and `python tools/check_ui.py` (0 faults). Show me the diff, commit with
`git commit -s`.
```

**Take it:** comment "I'm taking it: check-h264" in [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1),
or in this task's own issue once it has one. You will be credited in CONTRIBUTORS.md.
