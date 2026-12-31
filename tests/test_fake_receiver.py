"""tools/fake_receiver.py: the verdicts of a tiny Python sender — one good run and three planted faults.

The sender is a plain socket client in this file (the wire format is tools/ep_protocol.py, the ported
protocol); the good stream is a recording the test makes with the user's own ffmpeg. The receiver runs
as a subprocess with --json, so the test sees exactly what a user sees. The module skips with a
message when ffmpeg is missing.
Run: python -m pytest -q tests. Part of Shramko Goggles Link Mobile (AGPL-3.0-or-later).
"""
import importlib.util
import json
import re
import shutil
import socket
import subprocess
import sys
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parent.parent
TOOLS = ROOT / 'tools'
FFMPEG = shutil.which('ffmpeg')


def _load(name):
    spec = importlib.util.spec_from_file_location(name, TOOLS / (name + '.py'))
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


ep = _load('ep_protocol')
fake_receiver = _load('fake_receiver')

pytestmark = pytest.mark.skipif(FFMPEG is None, reason='ffmpeg not available')


@pytest.fixture(scope='module')
def aus(tmp_path_factory):
    """A one-second 1080p recording (AUD-delimited, one keyframe) split into its access units."""
    d = tmp_path_factory.mktemp('fake-receiver')
    rec = d / 'good.h264'
    r = subprocess.run([FFMPEG, '-v', 'error', '-y', '-f', 'lavfi',
                        '-i', 'testsrc=size=1920x1080:rate=30', '-t', '1',
                        '-c:v', 'libx264', '-bf', '0', '-refs', '1', '-g', '30',
                        '-bsf:v', 'h264_metadata=aud=insert', '-f', 'h264', str(rec)],
                       capture_output=True, text=True, timeout=300)
    assert r.returncode == 0, r.stderr[-2000:]
    data = rec.read_bytes()
    starts = [m.start() for m in re.finditer(rb'\x00\x00\x00\x01', data)
              if m.end() < len(data) and data[m.end()] & 0x1F == 9]
    assert starts, 'the recording has no AUD-delimited access units'
    return [data[starts[i]:starts[i + 1] if i + 1 < len(starts) else len(data)]
            for i in range(len(starts))]


def _free_port():
    s = socket.socket()
    s.bind(('127.0.0.1', 0))
    port = s.getsockname()[1]
    s.close()
    return port


def _send(port, aus, stream_first=True, key_on_index=None, strip_aud_index=None):
    """One sender run over the cable the phone would use: STREAM first (unless the fault says
    otherwise), then every access unit as one VIDEO message with the keyframe flag set when the
    picture is an IDR — or with a planted fault (a keyframe flag on a non-IDR, a picture without
    its AUD)."""
    def au_bytes(i):
        au = aus[i]
        if strip_aud_index == i:
            m = re.match(rb'\x00\x00\x00\x01|\x00\x00\x01', au)
            assert m and au[m.end()] & 0x1F == 9, 'picture %d does not start with an AUD' % i
            return au[m.end():]
        return au

    sock = socket.create_connection(('127.0.0.1', port), timeout=60)
    try:
        def video(i):
            au = au_bytes(i)
            key = True if key_on_index == i else fake_receiver.is_idr(au)
            sock.sendall(ep.video_msg(au, i * 33333, key))

        if not stream_first:
            video(0)
        sock.sendall(ep.stream_msg(1920, 1080, 30))
        for i in range(1 if not stream_first else 0, len(aus)):
            video(i)
        # half-close, then drain the receiver's EP_INFO and EP_FRAME acknowledgements: closing with
        # them unread would send a reset that can discard the tail of what was already sent.
        sock.shutdown(socket.SHUT_WR)
        sock.settimeout(30)
        while sock.recv(65536):
            pass
    finally:
        sock.close()


def _run_case(d, name, aus, **sender_kwargs):
    """Start the receiver as a subprocess, wait for its listening line, send one run, return its
    --json verdict plus the exit code and the saved file."""
    port = _free_port()
    out = d / ('received-%s.h264' % name)
    p = subprocess.Popen([sys.executable, str(TOOLS / 'fake_receiver.py'), '--port', str(port),
                          '--out', str(out), '--json'],
                         stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    try:
        line = p.stderr.readline()
        assert 'listening' in line, 'fake_receiver did not start listening: %r' % line
        _send(port, aus, **sender_kwargs)
        stdout, _ = p.communicate(timeout=120)
    finally:
        if p.poll() is None:
            p.kill()
            p.communicate()
    result = json.loads(stdout)
    result['returncode'] = p.returncode
    result['out'] = out
    return result


def test_good_run_passes_every_check(aus, tmp_path):
    r = _run_case(tmp_path, 'good', aus)
    for name in ('STREAM sent first', 'STREAM is 1920x1080 h264', 'keyframe flag == IDR',
                 'every picture starts with an AUD, keyframes carry SPS'):
        assert r['checks'][name] is True, (name, r)
    if shutil.which('ffprobe'):
        assert r['checks']['no B-frames'] is True, r
        assert r['checks']['one reference frame'] is True, r
    assert r['returncode'] == 0
    assert r['video'] == len(aus)
    assert r['out'].read_bytes() == b''.join(aus)


def test_video_before_stream_fails(aus, tmp_path):
    r = _run_case(tmp_path, 'video-first', aus, stream_first=False)
    assert r['checks']['STREAM sent first'] is False
    assert r['returncode'] == 1


def test_keyframe_flag_on_non_idr_fails(aus, tmp_path):
    r = _run_case(tmp_path, 'keyflag', aus, key_on_index=1)
    assert r['checks']['keyframe flag == IDR'] is False
    assert r['returncode'] == 1


def test_picture_without_aud_fails(aus, tmp_path):
    r = _run_case(tmp_path, 'no-aud', aus, strip_aud_index=1)
    assert r['checks']['every picture starts with an AUD, keyframes carry SPS'] is False
    assert r['returncode'] == 1


def test_a_run_without_a_picture_fails(aus, tmp_path):
    r = _run_case(tmp_path, 'no-picture', [])       # connects, announces the stream, sends no video
    assert r['video'] == 0 and r['checks']['STREAM sent first'] is True
    assert r['checks']['at least one picture arrived'] is False
    assert r['checks']['keyframe flag == IDR'] is None      # nothing to judge: SKIP, never PASS
    assert r['returncode'] == 1 and r['ok'] is False


def test_it_listens_on_this_computer_only():
    source = (TOOLS / 'fake_receiver.py').read_text(encoding='utf-8')
    # anything that listens has to name this computer: a test tool must not take pictures from the network
    assert re.findall(r"\.bind\((.*)\)", source) == ["('127.0.0.1', port)"]
    assert not re.search(r'create_server|start_server|socketserver|http\.server', source)
