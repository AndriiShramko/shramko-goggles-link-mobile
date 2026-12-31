#!/usr/bin/env python3
"""check_h264.py: check a recorded H.264 file against the goggles' decoder rules.

A phone's hardware encoder must give a stream the goggles' decoder accepts. This tool reads one H.264 file
(Annex-B byte stream) and says, rule by rule, PASS or FAIL, so the Android app's test recordings (#9) and
every phone report can be checked on a computer before anything is sent to the goggles. No phone, no goggles.

The rules come from the main project's docs/ARCHITECTURE.md ("Encoder requirements") and its loopback test
eyepiece-pc/selftest.py (malformed(), checks()); the NAL-splitting approach follows the main project's
eyepiece-pc/annexb.py (Shramko Goggles Link, AGPL-3.0-or-later, itself adapted from Ammaar-Alam/goggles-bridge
goggles_bridge/annexb.py, GPL-3.0). The NAL split below is written from the Annex-B description with only the
Python standard library; the user's own ffprobe is used only for size, reference frames and B-frames.

    python tools/check_h264.py FILE [--route goggles3|integra] [--json]

One PASS/FAIL line per rule and a short summary; exit code 0 when all checked rules pass, 1 otherwise.
--route integra additionally enforces the 56 000-byte frame cap of the Integra / Goggles 2 Virtual Flight
route (the main project's MAX_FRAME_BYTES in orchestrator/bridge_goggles2.py: larger frames left the
goggles' screen black until a power cycle).

Part of Shramko Goggles Link Mobile, AGPL-3.0-or-later.
"""
import argparse
import json
import re
import shutil
import subprocess
import sys

# H.264 NAL unit types: the low 5 bits of the NAL header byte (the byte after the start code).
_NAL_SLICE_NON_IDR = 1
_NAL_IDR = 5
_NAL_SEI = 6
_NAL_SPS = 7
_NAL_PPS = 8
_NAL_AUD = 9

# The Integra / Goggles 2 Virtual Flight route's hard frame cap, never raised
# (the main project's orchestrator/bridge_goggles2.py MAX_FRAME_BYTES).
MAX_FRAME_BYTES = 56_000

_START = re.compile(rb'\x00\x00\x00\x01|\x00\x00\x01')


def split_nals(data):
    """Split an Annex-B byte stream into its NAL units.

    Returns a list of dicts: the NAL type (the low 5 bits of the header byte) and the unit's byte span in
    `data` (start code to the next start code). The approach follows the main project's eyepiece-pc/annexb.py
    (AGPL-3.0-or-later); written from the Annex-B description, standard library only."""
    matches = list(_START.finditer(data))
    nals = []
    for i, m in enumerate(matches):
        header = m.end()
        end = matches[i + 1].start() if i + 1 < len(matches) else len(data)
        if header < end:
            nals.append({'type': data[header] & 0x1F, 'start': m.start(), 'end': end})
    return nals


def group_access_units(nals):
    """Group NAL units into access units (one picture each), as a list of lists of NAL dicts.

    An access unit delimiter (NAL 9) starts a new access unit and the parameter sets and SEI after it belong
    to that picture; with the delimiter present, further slices belong to the same picture (the -slices
    case). Without delimiters each slice starts a new picture, and parameter sets that follow a slice belong
    to the next picture. selftest.py malformed() checks exactly this shape: every picture starts with an AUD
    and every keyframe carries its SPS."""
    aus = []
    current = []
    for nal in nals:
        t = nal['type']
        has_vcl = any(1 <= x['type'] <= 5 for x in current)
        if t == _NAL_AUD:
            if current:
                aus.append(current)
            current = [nal]
        elif 1 <= t <= 5:
            if not current or not has_vcl:
                current.append(nal)          # the picture for the parameter sets accumulated so far
            elif current[0]['type'] == _NAL_AUD:
                current.append(nal)          # another slice of the same AUD-delimited picture
            else:
                if current:
                    aus.append(current)
                current = [nal]              # no delimiter: a new picture starts here
        else:
            if has_vcl:
                if current:
                    aus.append(current)
                current = [nal]              # parameter sets after a slice belong to the next picture
            else:
                current.append(nal)
    if current:
        aus.append(current)
    return aus


def au_size(au):
    """The access unit's size in bytes as recorded in the file (start code to the next access unit)."""
    return au[-1]['end'] - au[0]['start']


def ffprobe_stream(path):
    """The user's own ffprobe on the file: the video stream's width/height/refs/has_b_frames, or None.

    ffprobe is used only for size, reference frames and B-frames, as the task asks; the NAL split is pure
    Python. The frames are always counted (decoded): only then does ffprobe know the reference frames of a
    raw H.264 stream. Without it ffprobe up to 7.1 answers refs=1, its own default, for every stream (newer
    ones leave the field out), so a stream with four reference frames would pass. Returns None when ffprobe
    is missing or the file does not probe."""
    ffprobe = shutil.which('ffprobe')
    if ffprobe is None:
        return None
    r = subprocess.run([ffprobe, '-v', 'error', '-count_frames', '-select_streams', 'v:0', '-show_entries',
                        'stream=width,height,refs,has_b_frames', '-of', 'json', str(path)],
                       capture_output=True, text=True)
    if r.returncode != 0:
        return None
    try:
        return json.loads(r.stdout)['streams'][0]
    except (KeyError, IndexError, ValueError):
        return None


def check(path, route):
    """Check the file against the goggles' rules. Returns (results, summary).

    results is a list of (rule, name, passed, detail); passed is True/False, or None for SKIP (a rule that
    needs ffprobe when ffprobe is missing, or the frame cap on the goggles3 route where it is not enforced).
    summary holds the reported numbers: pictures, keyframes, largest frame, largest keyframe gap."""
    with open(path, 'rb') as f:
        data = f.read()
    nals = split_nals(data)
    aus = group_access_units(nals)
    results = []

    # Rule 1: Annex-B byte stream (start codes), H.264.
    if not nals:
        results.append((1, 'Annex-B H.264 byte stream', False, 'no Annex-B start codes found'))
    else:
        types = {n['type'] for n in nals}
        h264 = bool(types & {_NAL_AUD, _NAL_SPS, _NAL_PPS, _NAL_IDR, _NAL_SLICE_NON_IDR})
        results.append((1, 'Annex-B H.264 byte stream', h264,
                        'Annex-B start codes, H.264 NAL units' if h264 else 'no H.264 NAL units found'))

    probe = ffprobe_stream(path)

    # Rule 2: exactly 1920x1080 (the panel has no scaler).
    if probe is None:
        results.append((2, 'Exactly 1920x1080', None, 'SKIP: ffprobe not available'))
    else:
        w, h = probe.get('width'), probe.get('height')
        ok = (w, h) == (1920, 1080)
        results.append((2, 'Exactly 1920x1080', ok, '1920x1080' if ok else 'got %sx%s' % (w, h)))

    # Rule 3: every access unit starts with an access unit delimiter (NAL 9).
    if not aus:
        results.append((3, 'Every access unit starts with an AUD', False, 'no access units found'))
    else:
        bad = [i for i, au in enumerate(aus) if au[0]['type'] != _NAL_AUD]
        results.append((3, 'Every access unit starts with an AUD', not bad,
                        'all %d access units start with an AUD' % len(aus) if not bad
                        else '%d of %d access units do not start with an AUD (no AUD delimiter?)'
                             % (len(bad), len(aus))))

    # Rule 4: every keyframe (IDR, NAL 5) carries its SPS (NAL 7) and PPS (NAL 8).
    idr_aus = [au for au in aus if any(n['type'] == _NAL_IDR for n in au)]
    missing = [au for au in idr_aus if not {_NAL_SPS, _NAL_PPS} <= {n['type'] for n in au}]
    results.append((4, 'Every keyframe carries SPS + PPS', not missing,
                    'all %d keyframes carry SPS + PPS' % len(idr_aus) if not missing
                    else '%d keyframes lack SPS or PPS' % len(missing)))

    # Rule 5: no B-frames; one reference frame (refs = 1 from ffprobe when it reports it).
    if probe is None:
        results.append((5, 'No B-frames, one reference frame', None, 'SKIP: ffprobe not available'))
    else:
        b, refs = probe.get('has_b_frames'), probe.get('refs')
        problems = []
        if str(b if b is not None else '0') != '0':
            problems.append('has_b_frames=%s' % b)
        if refs is not None and str(refs) != '1':
            problems.append('refs=%s' % refs)
        if not problems and (b is None or refs is None):
            results.append((5, 'No B-frames, one reference frame', None,
                            'SKIP: this ffprobe does not report has_b_frames and refs'))
        else:
            results.append((5, 'No B-frames, one reference frame', not problems,
                            'no B-frames, refs=%s' % refs if not problems else '; '.join(problems)))

    # Rule 6: one slice per picture (count NAL 1/5 per access unit).
    if not aus:
        results.append((6, 'One slice per picture', False, 'no access units found'))
    else:
        multi = [au for au in aus if sum(1 for n in au if 1 <= n['type'] <= 5) != 1]
        results.append((6, 'One slice per picture', not multi,
                        'every picture has one slice' if not multi
                        else '%d pictures do not have exactly one slice' % len(multi)))

    # Rule 7: regular keyframes — report the largest gap between keyframes in frames.
    key_idx = [i for i, au in enumerate(aus) if any(n['type'] == _NAL_IDR for n in au)]
    if len(key_idx) < 2:
        gap = 0
        results.append((7, 'Regular keyframes', bool(key_idx),
                        '%d keyframe(s), no gap to measure' % len(key_idx)))
    else:
        gap = max(key_idx[i + 1] - key_idx[i] for i in range(len(key_idx) - 1))
        results.append((7, 'Regular keyframes', True,
                        'largest keyframe gap %d frames (%d keyframes)' % (gap, len(key_idx))))

    # Rule 8 (--route integra): the largest frame in bytes, fail when any frame is larger than the cap.
    largest = max((au_size(au) for au in aus), default=0)
    if route == 'integra':
        over = [au_size(au) for au in aus if au_size(au) > MAX_FRAME_BYTES]
        results.append((8, 'Frame cap %d bytes (integra)' % MAX_FRAME_BYTES, not over,
                        'largest frame %d bytes' % largest if not over
                        else '%d frames over %d bytes, largest %d' % (len(over), MAX_FRAME_BYTES, largest)))
    else:
        results.append((8, 'Frame cap %d bytes (integra route only)' % MAX_FRAME_BYTES, None,
                        'largest frame %d bytes (cap not enforced on the goggles3 route)' % largest))

    summary = {'pictures': len(aus), 'keyframes': len(key_idx),
               'largest_frame': largest, 'largest_keyframe_gap': gap}
    return results, summary


def main(argv=None):
    ap = argparse.ArgumentParser(
        description="Check a recorded H.264 file against the goggles' decoder rules.")
    ap.add_argument('file', help='the H.264 Annex-B file to check')
    ap.add_argument('--route', choices=('goggles3', 'integra'), default='goggles3',
                    help='goggles3 (default) or integra (enforces the 56000-byte frame cap)')
    ap.add_argument('--json', action='store_true', help='machine-readable output')
    args = ap.parse_args(argv)

    try:
        results, summary = check(args.file, args.route)
    except OSError as e:
        print('check_h264: can not read %s: %s' % (args.file, e), file=sys.stderr)
        return 2

    failed = any(r[2] is False for r in results)
    if args.json:
        print(json.dumps({'file': args.file, 'route': args.route,
                          'rules': [{'rule': r[0], 'name': r[1], 'passed': r[2], 'detail': r[3]}
                                    for r in results],
                          'summary': summary, 'ok': not failed}, indent=2))
    else:
        for num, name, passed, detail in results:
            verdict = 'SKIP' if passed is None else ('PASS' if passed else 'FAIL')
            print('%-4s rule %d (%s): %s' % (verdict, num, name, detail))
        print('Summary: %d pictures, %d keyframes, largest frame %d bytes, largest keyframe gap %d frames'
              % (summary['pictures'], summary['keyframes'], summary['largest_frame'],
                 summary['largest_keyframe_gap']))
    return 1 if failed else 0


if __name__ == '__main__':
    sys.exit(main())