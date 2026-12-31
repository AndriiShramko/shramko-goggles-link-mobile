"""tools/check_h264.py: the verdict of every encoder rule on files ffmpeg actually encodes.

One good file (1080p, -bf 0, -refs 1, -g 30, AUD delimiter — the shape docs/ARCHITECTURE.md of the main
project asks for) and one bad file per rule (wrong size, no AUD, keyframe without SPS/PPS, B-frames,
refs > 1, four slices per picture, frames over the Integra 56 000-byte cap), each generated with the
user's own ffmpeg. Every version of ffmpeg and x264 decides a little differently, so each test first proves
from the bytes of its file, with the small reader below and not with the checker, that the file really has
the fault; only then does the checker's verdict say anything. The whole module skips when ffmpeg is missing — the checker's NAL parsing is still
covered by the good/bad verdicts below wherever ffmpeg can produce the shape.
Run: python -m pytest -q tests. Part of Shramko Goggles Link Mobile (AGPL-3.0-or-later).
"""
import importlib.util
import json
import re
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
    # 4:2:0 as a phone's encoder writes it: from this source ffmpeg would choose 4:4:4 by itself
    cmd += ['-c:v', 'libx264', '-pix_fmt', 'yuv420p', *enc, *extra]
    if bsf:
        cmd += ['-bsf:v', 'h264_metadata=aud=insert']
    cmd += ['-f', 'h264', str(out)]
    r = subprocess.run(cmd, capture_output=True, text=True, timeout=300)
    assert r.returncode == 0, r.stderr[-2000:]
    return out


class _Bits:
    """The bits of one NAL unit, read as H.264 7.2 and 9.1 say: u(n) and ue(v)."""

    def __init__(self, payload):
        raw = payload.replace(b'\x00\x00\x03', b'\x00\x00')      # without the emulation prevention bytes
        self.bits, self.at = ''.join(format(b, '08b') for b in raw), 0

    def u(self, n):
        self.at += n
        return int(self.bits[self.at - n:self.at], 2)

    def ue(self):
        zeros = self.bits.index('1', self.at) - self.at
        self.at += zeros
        return self.u(zeros + 1) - 1


def _nals(path):
    """(type, payload behind the header byte) of every NAL unit, found without the checker."""
    units = re.split(rb'\x00\x00\x01', path.read_bytes())[1:]
    return [(u[0] & 0x1F, u[1:]) for u in units if u]


def _sps_refs(path):
    """max_num_ref_frames of every SPS of the file (H.264 7.3.2.1.1): what the stream itself declares."""
    found = []
    for kind, payload in _nals(path):
        if kind != 7:
            continue
        b = _Bits(payload)
        profile = b.u(8)
        b.u(16)                                     # constraint flags, level
        b.ue()                                      # seq_parameter_set_id
        if profile in (100, 110, 122, 244):         # the High profiles x264 writes
            if b.ue() == 3:                         # chroma_format_idc
                b.u(1)
            b.ue(), b.ue(), b.u(1)                  # bit depths, lossless flag
            assert b.u(1) == 0, 'a scaling matrix: this reader does not know it'
        b.ue()                                      # log2_max_frame_num
        order = b.ue()                              # pic_order_cnt_type
        assert order in (0, 2), order
        if order == 0:
            b.ue()
        found.append(b.ue())
    return found


def _b_slices(path):
    """How many slices of the file are B slices (slice_type 1 or 6 in the slice header, H.264 7.4.3)."""
    n = 0
    for kind, payload in _nals(path):
        if kind in (1, 5):
            b = _Bits(payload[:16])
            b.ue()                                  # first_mb_in_slice
            n += b.ue() % 5 == 1
    return n


def _kinds(path):
    return [kind for kind, _ in _nals(path)]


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
        # b-adapt=0: two B-frames in a row always, not only where this x264 finds them worth it
        'bframes': _encode(d / 'bframes.h264', enc=('-bf', '2', '-refs', '1'), extra=('-x264-params', 'b-adapt=0')),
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
    assert set(_sps_refs(files['good'])) == {1} and _b_slices(files['good']) == 0
    v = _verdicts(files['good'])
    assert all(v[n] is True for n in range(1, 8)), v
    assert v[8] is None  # the cap is only enforced on the integra route


def test_wrong_resolution_fails_rule_2(files):
    results, _ = check_h264.check(str(files['small']), 'goggles3')
    assert results[1][2] is False and results[1][3] == 'got 1280x720'      # the size was read, not missing


def test_missing_aud_fails_rule_3(files):
    assert 9 not in _kinds(files['noaud']) and 9 in _kinds(files['good'])
    assert _verdicts(files['noaud'])[3] is False


def test_keyframe_without_param_sets_fails_rule_4(files):
    kinds = _kinds(files['nohdr'])
    assert kinds.count(5) >= 2 and kinds.count(7) == kinds.count(8) == 1
    assert _verdicts(files['nohdr'])[4] is False


def test_b_frames_fail_rule_5(files):
    assert _b_slices(files['bframes']) > 0
    assert _verdicts(files['bframes'])[5] is False


def test_more_than_one_reference_fails_rule_5(files):
    assert min(_sps_refs(files['refs4'])) > 1
    assert _verdicts(files['refs4'])[5] is False


def test_an_ffprobe_that_did_not_decode_is_not_believed(monkeypatch):
    """ffprobe 4.2 to 7.1 says refs=1 for any raw stream unless it counts the frames: the answer to a stream
    with four reference frames, whichever ffprobe this computer has."""
    def old_ffprobe(cmd, **_):
        stream = {'width': 1920, 'height': 1080, 'has_b_frames': 0, 'refs': 4 if '-count_frames' in cmd else 1}
        return subprocess.CompletedProcess(cmd, 0, json.dumps({'streams': [stream]}), '')
    monkeypatch.setattr(check_h264.shutil, 'which', lambda name: name)
    monkeypatch.setattr(check_h264.subprocess, 'run', old_ffprobe)
    assert check_h264.ffprobe_stream('any.h264')['refs'] == 4


def test_unknown_reference_frames_are_a_skip_not_a_pass(files, monkeypatch):
    monkeypatch.setattr(check_h264, 'ffprobe_stream', lambda path: {'width': 1920, 'height': 1080, 'has_b_frames': 0})
    assert _verdicts(files['good'])[5] is None


def test_four_slices_per_picture_fails_rule_6(files):
    kinds = _kinds(files['slices4'])
    assert kinds.count(1) + kinds.count(5) == 4 * kinds.count(9)      # one AUD per picture
    assert _verdicts(files['slices4'])[6] is False


def test_keyframe_gap_is_reported(files):
    _, summary = check_h264.check(str(files['good']), 'goggles3')
    assert summary['keyframes'] >= 2
    assert 0 < summary['largest_keyframe_gap'] <= 30  # -g 30: a keyframe at least every second at 30 fps


def test_integra_route_enforces_the_frame_cap(files):
    # five pictures: when the average is over the cap, at least one picture is
    assert files['bigframe'].stat().st_size / 5 > check_h264.MAX_FRAME_BYTES == 56_000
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