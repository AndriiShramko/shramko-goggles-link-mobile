#!/usr/bin/env python3
"""fake_receiver.py: a stand-in for the Goggles 3 receiver (Eyepiece) on your PC, to test a phone sender.

On DJI Goggles 3 the picture goes to our receiver (Eyepiece) over one TCP connection that `adb forward`
carries over USB. This tool plays the receiver's side of that connection on the PC: it listens on
127.0.0.1 only (never on all interfaces), accepts one sender, answers like the real receiver does —
an EP_INFO first, an EP_FRAME acknowledgement per picture — saves everything the sender sent to a file
and says PASS or FAIL for what it received, so an Android sender can be tested without goggles
(docs/guides/test-a-phone-sender-without-goggles.md). The phone reaches it over the cable with
`adb reverse tcp:42420 tcp:42420`.

The wire format is the ported tools/ep_protocol.py (the main project's eyepiece-pc/ep_protocol.py,
AGPL-3.0-or-later); the picture-shape checks follow the main project's eyepiece-pc/selftest.py
(malformed(), checks()) and the NAL-splitting approach follows its eyepiece-pc/annexb.py
(AGPL-3.0-or-later). The user's own ffprobe is used only for B-frames and reference frames.

    python tools/fake_receiver.py [--port 42420] [--frames N] [--out FILE] [--json]

One PASS/FAIL line per check and a short summary; exit code 0 when every check passes (a check that
needs ffprobe prints SKIP and does not fail the run when ffprobe is missing), 1 on any FAIL. A run in which
no picture arrived is a FAIL: there was nothing to check.

Part of Shramko Goggles Link Mobile, AGPL-3.0-or-later.
"""
import argparse
import json
import re
import shutil
import socket
import subprocess
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import ep_protocol as ep  # noqa: E402  (the ported protocol, next to this file)

_START = re.compile(rb'\x00\x00\x00\x01|\x00\x00\x01')


def nal_types(access_unit):
    """The NAL unit types of one access unit (the low 5 bits of each NAL header byte), in order.
    The approach follows the main project's eyepiece-pc/annexb.py (AGPL-3.0-or-later)."""
    return [access_unit[m.end()] & 0x1F for m in _START.finditer(access_unit)
            if m.end() < len(access_unit)]


def is_idr(access_unit):
    return 5 in nal_types(access_unit)


def malformed(access_unit, key):
    """Is this access unit not what the goggles' decoder takes? Every picture must start with an access
    unit delimiter (NAL 9) and every keyframe must carry its SPS (NAL 7) — the main project's
    eyepiece-pc/selftest.py malformed() (issue #12, JF-Belanger)."""
    types = nal_types(access_unit)
    return not types or types[0] != 9 or (key and 7 not in types)


def probe(path):
    """The user's own ffprobe on the saved stream: has_b_frames and refs, or None. A raw H.264 stream
    reports refs only when the frames are counted, so count them (the main project's selftest.py probe())."""
    ffprobe = shutil.which('ffprobe')
    if ffprobe is None:
        return None
    r = subprocess.run([ffprobe, '-v', 'error', '-count_frames', '-select_streams', 'v:0',
                        '-show_entries', 'stream=width,height,refs,has_b_frames',
                        '-of', 'json', str(path)], capture_output=True, text=True)
    if r.returncode != 0:
        return None
    try:
        return json.loads(r.stdout)['streams'][0]
    except (KeyError, IndexError, ValueError):
        return None


def serve(port, out_path, frames):
    """Listen on 127.0.0.1:port, accept one sender, record what it sends into out_path.

    Answers like the main project's selftest.py FakeReceiver: an EP_INFO right after the connection,
    an EP_FRAME acknowledgement per picture. Returns the session dict: what arrived and how it looked.
    `frames` stops after that many pictures (0 = until the sender closes the connection)."""
    s = dict(first_type=None, stream=None, video=0, keys=0, key_mismatch=0, malformed=0, bytes=0)
    srv = socket.socket()
    srv.bind(('127.0.0.1', port))
    srv.listen(1)
    s['port'] = srv.getsockname()[1]
    print('fake_receiver: listening on 127.0.0.1:%d — waiting for the sender (Ctrl-C to stop)'
          % s['port'], file=sys.stderr, flush=True)
    conn, _ = srv.accept()
    rd = ep.Reader()
    stop = False
    with open(out_path, 'wb') as out:
        info = ep._INFO.pack(ep.EP_VERSION, 1920, 1080, 2, 0, 0)
        conn.sendall(ep.header(ep.EP_INFO, len(info)) + info)
        while not stop:
            try:
                data = conn.recv(1 << 20)
            except OSError:
                break
            if not data:
                break
            for mtype, flags, payload in rd.feed(data):
                if s['first_type'] is None:
                    s['first_type'] = mtype
                if mtype == ep.EP_STREAM:
                    w, h, codec, fps, _ = ep._STREAM.unpack(payload)
                    s['stream'] = dict(w=w, h=h, codec=codec, fps=fps)
                elif mtype == ep.EP_VIDEO:
                    au = payload[ep._VIDEO.size:]
                    key = bool(flags & ep.EP_FLAG_KEY)
                    s['video'] += 1
                    s['keys'] += key
                    s['key_mismatch'] += key != is_idr(au)
                    s['malformed'] += bool(malformed(au, key))
                    s['bytes'] += len(au)
                    out.write(au)
                    # acknowledge the picture like the bridge does (ep_frame_t)
                    fr = ep._FRAME.pack(0, 0, 0, 3000, 0, 0, 0)
                    try:
                        conn.sendall(ep.header(ep.EP_FRAME, len(fr)) + fr)
                    except OSError:
                        pass
                    if frames and s['video'] >= frames:
                        stop = True
                        break
    conn.close()
    srv.close()
    return s


def checks(s, pr):
    """Named PASS/FAIL checks of one run — the same names the main project's selftest.py checks()
    prints for the parts that do not need the sender's own statistics. A check is None (SKIP) when it
    needs ffprobe and the probe did not run, or needs a picture and none arrived."""
    st = s['stream'] or {}
    pictures = s['video'] > 0
    out = {
        'STREAM sent first': s['first_type'] == ep.EP_STREAM,
        'STREAM is 1920x1080 h264': (st.get('w'), st.get('h'), st.get('codec')) == (1920, 1080, ep.EP_CODEC_H264),
        'at least one picture arrived': pictures,
        'keyframe flag == IDR': s['key_mismatch'] == 0 if pictures else None,
        'every picture starts with an AUD, keyframes carry SPS': s['malformed'] == 0 if pictures else None,
    }
    if pr is None:
        out['no B-frames'] = None
        out['one reference frame'] = None
    else:
        out['no B-frames'] = str(pr.get('has_b_frames', '0')) == '0'
        out['one reference frame'] = str(pr.get('refs', '1')) == '1'
    return out


def main(argv=None):
    ap = argparse.ArgumentParser(
        description="A stand-in for the Goggles 3 receiver (Eyepiece) on your PC, to test a phone sender.")
    ap.add_argument('--port', type=int, default=ep.EP_PORT,
                    help='the TCP port to listen on (default 42420; the phone reaches it with '
                         '"adb reverse tcp:42420 tcp:42420")')
    ap.add_argument('--frames', type=int, default=0,
                    help='stop after N pictures (0 = until the sender closes the connection)')
    ap.add_argument('--out', default=None,
                    help='where to save the received Annex-B stream (default fake-receiver.h264 here)')
    ap.add_argument('--json', action='store_true', help='machine-readable output')
    args = ap.parse_args(argv)

    out_path = Path(args.out) if args.out else Path.cwd() / 'fake-receiver.h264'
    s = serve(args.port, out_path, args.frames)
    pr = probe(out_path) if s['video'] else None
    result = checks(s, pr)
    failed = any(v is False for v in result.values())

    if args.json:
        print(json.dumps({'port': s['port'], 'stream': s['stream'], 'video': s['video'],
                          'keys': s['keys'], 'bytes': s['bytes'], 'out': str(out_path),
                          'probe': pr, 'checks': result, 'ok': not failed}, indent=2))
    else:
        for name, passed in result.items():
            verdict = 'SKIP' if passed is None else ('PASS' if passed else 'FAIL')
            print('%-4s %s' % (verdict, name))
        print('Received %d pictures (%d keyframes, %d bytes); saved to %s'
              % (s['video'], s['keys'], s['bytes'], out_path))
    return 1 if failed else 0


if __name__ == '__main__':
    sys.exit(main())