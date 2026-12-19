"""tools/check_h264.py: the verdict of every encoder rule on files ffmpeg actually encodes.

One good file (1080p, -bf 0, -refs 1, -g 30, AUD delimiter — the shape docs/ARCHITECTURE.md of the main
project asks for) and one bad file per rule (wrong size, no AUD, keyframe without SPS/PPS, B-frames,
refs > 1, four slices per picture, frames over the Integra 56 000-byte cap), each generated with the
user's own ffmpeg. The whole module skips when ffmpeg is missing — the checker's NAL parsing is still
covered by the good/bad verdicts below wherever ffmpeg can produce the shape.
Run: python -m pytest -q tests. Part of Shramko Goggles Link Mobile (AGPL-3.0-or-later).
"""
import importlib.util
import json
import shutil
import subprocess
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parent.parent
FFMPEG = shutil.which('ffmpeg')

_spec = importlib.util.spec_from_file_location('check_h264', ROOT / 'tools' / 'check_h264.py')
check_h264 = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(check_h264)

pytestmark = pytest.mark.skipif(FFMPEG is None, reason='ffmpeg not available')

SOURCE_1080P = 'testsrc=size=1920x1080:rate=30'


def _encode(out, source=SOURCE_1080P, vf=None, frames=None, enc=('-bf', '0', '-refs', '1', '-g', '30'),
            bsf=True, extra=()):
    """One ffmpeg H.264 Annex-B recording; asserts the encode succeeded."""
    cmd = [FFMPEG, '-v', 'error', '-y', '-f', 'lavfi', '-i', source]
    cmd += ['-frames:v', frames] if frames else ['-t', '2']
    if vf:
        cmd += ['-vf', vf]
    cmd += ['-c:v', 'libx264', *enc, *extra]
    if bsf:
        cmd += ['-bsf:v', 'h264_metadata=aud=insert']
    cmd += ['-f', 'h264', str(out)]
    r = subprocess.run(cmd, capture_output=True, text=True, timeout=300)
    assert r.returncode == 0, r.stderr[-2000:]
    return out


def _strip_param_sets_after_first_au(data):
    """The good stream with every SPS/PPS that follows the first picture removed, so a later keyframe
    carries no parameter sets (x264's repeat-headers=0 trips the h264_metadata bsf, so the shape is
    produced by byte surgery on a real recording)."""
    out = bytearray()
    seen_vcl = False
    for nal in check_h264.split_nals(data):
        t = nal['type']
        if 1 <= t <= 5:
            seen_vcl = True
        elif t in (7, 8) and seen_vcl:
            continue
        out += data[nal['start']:nal['end']]
    return bytes(out)


@pytest.fixture(scope='module')
def files(tmp_path_factory):
    d = tmp_path_factory.mktemp('h264')
    good = _encode(d / 'good.h264')
    nohdr = d / 'nohdr.h264'
    nohdr.write_bytes(_strip_param_sets_after_first_au(good.read_bytes()))
    return {
        'good': good,
        'small': _encode(d / 'small.h264', source='testsrc=size=1280x720:rate=30'),
        'noaud': _encode(d / 'noaud.h264', bsf=False),
        'nohdr': nohdr,
        'bframes': _encode(d / 'bframes.h264', enc=('-bf', '2', '-refs', '1')),
        'refs4': _encode(d / 'refs4.h264', enc=('-bf', '0', '-refs', '4')),
        'slices4': _encode(d / 'slices4.h264', extra=('-x264-params', 'slices=4')),
        'bigframe': _encode(d / 'bigframe.h264', vf='noise=alls=60:allf=t+u', frames='5',
                            enc=('-bf', '0', '-refs', '1', '-g', '30', '-crf', '10')),
    }


def _verdicts(path, route='goggles3'):
    """rule number -> passed (True/False/None=SKIP) for one file."""
    results, _ = check_h264.check(str(path), route)
    return {r[0]: r[2] for r in results}


def test_good_file_passes_every_checked_rule(files):
    v = _verdicts(files['good'])
    assert all(v[n] is True for n in range(1, 8)), v
    assert v[8] is None  # the cap is only enforced on the integra route


def test_wrong_resolution_fails_rule_2(files):
    assert _verdicts(files['small'])[2] is False


def test_missing_aud_fails_rule_3(files):
    assert _verdicts(files['noaud'])[3] is False


def test_keyframe_without_param_sets_fails_rule_4(files):
    assert _verdicts(files['nohdr'])[4] is False


def test_b_frames_fail_rule_5(files):
    assert _verdicts(files['bframes'])[5] is False


def test_more_than_one_reference_fails_rule_5(files):
    assert _verdicts(files['refs4'])[5] is False


def test_four_slices_per_picture_fails_rule_6(files):
    assert _verdicts(files['slices4'])[6] is False


def test_keyframe_gap_is_reported(files):
    _, summary = check_h264.check(str(files['good']), 'goggles3')
    assert summary['keyframes'] >= 2
    assert 0 < summary['largest_keyframe_gap'] <= 30  # -g 30: a keyframe at least every second at 30 fps


def test_integra_route_enforces_the_frame_cap(files):
    assert _verdicts(files['good'], 'integra')[8] is True
    assert _verdicts(files['bigframe'], 'integra')[8] is False
    assert _verdicts(files['bigframe'], 'goggles3')[8] is None


def test_cli_exit_codes_and_json(files, capsys):
    assert check_h264.main([str(files['good'])]) == 0
    capsys.readouterr()
    assert check_h264.main([str(files['small'])]) == 1
    capsys.readouterr()
    assert check_h264.main([str(files['good']), '--json']) == 0
    out = json.loads(capsys.readouterr().out)
    assert out['ok'] is True and out['route'] == 'goggles3'
    assert len(out['rules']) == 8