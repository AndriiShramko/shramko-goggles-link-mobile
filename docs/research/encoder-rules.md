# The encoder rules tools/check_h264.py checks, and where each one comes from

The phone's hardware encoder has to produce a stream the goggles' decoder accepts. `tools/check_h264.py`
states those requirements as eight PASS/FAIL rules so a recording can be checked on a computer (task
[docs/tasks/check-h264.md](../tasks/check-h264.md)). Every rule below has a source in the main project
(AndriiShramko/shramko-goggles-link) or in the H.264/Annex-B specification — nothing here is invented.

| # | Rule | Source |
|---|------|--------|
| 1 | Annex-B byte stream, H.264 | Main project `docs/ARCHITECTURE.md`, "Encoder requirements": "Annex-B". The NAL split follows `eyepiece-pc/annexb.py` (AGPL-3.0-or-later, itself adapted from Ammaar-Alam/goggles-bridge `goggles_bridge/annexb.py`, GPL-3.0): a NAL unit starts at `00 00 00 01` or `00 00 01`, its type is the low 5 bits of the next byte (H.264 spec, 7.4.1.2.1). |
| 2 | Exactly 1920x1080 | Main project `docs/ARCHITECTURE.md`: "H.264, exactly **1080p** (the panel has no scaler)". The goggles' panel shows what the decoder gives it; a different size is not scaled, it is wrong. |
| 3 | Every access unit starts with an AUD (NAL 9) | Main project `eyepiece-pc/selftest.py`, `malformed()`: "Every picture must start with an access unit delimiter (NAL 9)" (issue #12, JF-Belanger). The AUD is what tells the decoder "a new picture starts here" when packets arrive over the wire (`eyepiece-pc` sends one access unit per VIDEO packet). |
| 4 | Every keyframe (IDR, NAL 5) carries its SPS (NAL 7) and PPS (NAL 8) | Main project `eyepiece-pc/selftest.py`, `malformed()`: "every keyframe must carry its SPS (NAL 7)" (issue #12, JF-Belanger). A decoder that joins mid-stream needs the parameter sets with the first IDR it sees. |
| 5 | No B-frames; one reference frame | Main project `docs/ARCHITECTURE.md`: "one reference picture per frame (otherwise the goggles' decoder waits and falls behind), … `-bf 0` and `-refs 1`". The refs part needs ffprobe to count the frames (see below); `selftest.py` keeps the same check macOS-only for the same reason (Windows hardware encoders write more references and the goggles show them fine — lead 32). |
| 6 | One slice per picture | Main project `docs/ARCHITECTURE.md`: "one slice per frame". Measured on the NVENC stream the goggles decode every day: "each picture is one slice". |
| 7 | Regular keyframes | Main project `docs/ARCHITECTURE.md`: "a keyframe every second". The tool reports the largest gap between keyframes in pictures; `selftest.py` has the same knob (`--keyframe-interval`, u164-q Q3c). |
| 8 | Frame cap 56 000 bytes (`--route integra` only) | Main project `orchestrator/bridge_goggles2.py`, `MAX_FRAME_BYTES = 56_000`, never raised: on the Integra / Goggles 2 Virtual Flight route larger frames left the goggles' screen black until a power cycle. The cap is route-specific, so the default route (`goggles3`) reports the size but does not fail on it. |

## How the tool reads a file

- The NAL split and the access-unit grouping are pure Python (standard library only), following the
  Annex-B description in the main project's `eyepiece-pc/annexb.py`. An AUD starts a new access unit;
  parameter sets and SEI after it belong to that picture; without AUDs each slice starts a new picture
  and parameter sets that follow a slice belong to the next one.
- The user's own `ffprobe` is used only for what the task allows — size, reference frames and B-frames
  (rule 2 and rule 5). `refs` on a raw H.264 elementary stream needs `-count_frames` (the decoder reads
  it from the SPS), so the tool always asks for it. Without it ffprobe 4.2 to 7.1 answers `refs=1` for every
  stream, also for one with four reference frames, and 8.1 and 9.1 leave the field out (measured 2026-12-31).
- Exit code 0 when every checked rule passes, 1 otherwise; `--json` for machine-readable output.

## Tests

`tests/test_check_h264.py` encodes one good file and one bad file per rule with the user's own ffmpeg
(the module skips when ffmpeg is missing) and asserts the verdict of the rule each file breaks. Each
test first proves from the bytes of its file (the SPS, the slice headers, the NAL types), without the checker, that
the file breaks the rule, so a version of ffmpeg that writes something else is noticed. The
keyframe-without-parameter-sets shape is produced by removing the repeated SPS/PPS from a real recording
(x264's `repeat-headers=0` trips the `h264_metadata` bitstream filter), and the over-cap shape by a
noisy 1080p recording at CRF 10.