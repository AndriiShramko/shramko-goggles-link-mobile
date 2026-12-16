# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (c) 2026 Andrii Shramko
#
# Tests for tools/goggles_liveview_recv.py (the LiveView receiver adapted from
# goggle-3-liveview). These run without any goggles: a mock UDP sender plays the
# part of the DJI Goggles 3 and the receiver reassembles the H.264 it "streams".
#     python3 -m pytest tests/test_goggles_liveview.py -q

import os
import socket
import sys

import pytest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), "..", "tools"))
from goggles_liveview_recv import LiveProtocol, receive  # noqa: E402

SESSION = 0x1234


def craft_video(session, sequence, count, part, payload):
    """Build one LiveView video datagram payload, mirroring LiveProtocol.accept."""
    n = 20 + len(payload)
    m = bytearray(n)
    m[0] = n & 0xFF
    m[1] = (n >> 8) & 0x7F
    m[2] = session & 0xFF
    m[3] = (session >> 8) & 0xFF
    m[4] = sequence & 0xFF
    m[5] = (sequence >> 8) & 0xFF
    m[6] = 2  # video
    m[7] = LiveProtocol.header_xor(m)
    m[17] = (count & 0x7F) | ((part & 1) << 7)
    m[18] = (part >> 1) & 0xFF
    m[19] = (part >> 9) & 0xFF
    m[20:] = payload
    return bytes(m)


def split_frame(frame, count):
    n = len(frame)
    base, rem = divmod(n, count)
    parts, idx = [], 0
    for i in range(count):
        size = base + (1 if i < rem else 0)
        parts.append(frame[idx:idx + size])
        idx += size
    return parts


def test_handshake_length_session_and_checksum():
    p = LiveProtocol(session_id=SESSION)
    hs = p.create_handshake()
    assert len(hs) == 48
    assert (hs[2] | (hs[3] << 8)) == SESSION
    assert hs[7] == LiveProtocol.header_xor(hs)
    assert hs[0] == 0x30 and hs[1] == 0x80


def test_accept_rejects_wrong_session_and_bad_checksum():
    p = LiveProtocol(session_id=SESSION)
    good = craft_video(SESSION, 8, 1, 0, b"\x00\x00\x00\x01\x65aa")
    assert p.accept(good)[0] is not None  # single-part unit completes
    bad_session = bytearray(good); bad_session[2] ^= 0xFF
    assert p.accept(bytes(bad_session)) == (None, None, False)
    bad_xor = bytearray(good); bad_xor[7] ^= 0x01
    assert p.accept(bytes(bad_xor)) == (None, None, False)
    bad_len = bytearray(good); bad_len[0] ^= 0x01
    assert p.accept(bytes(bad_len)) == (None, None, False)


def test_accept_handshake_confirmation_is_type_zero():
    p = LiveProtocol(session_id=SESSION)
    n = 8
    m = bytearray(n)
    m[0] = n & 0xFF
    m[1] = (n >> 8) & 0x7F
    m[2] = SESSION & 0xFF
    m[3] = (SESSION >> 8) & 0xFF
    m[6] = 0  # acknowledgement / confirmation
    m[7] = LiveProtocol.header_xor(m)
    video, ack, confirmed = p.accept(bytes(m))
    assert (video, ack, confirmed) == (None, None, True)


def test_reassembly_of_fragmented_video_and_ack_on_last_part():
    p = LiveProtocol(session_id=SESSION)
    frame = bytes((i * 7 + 3) & 0xFF for i in range(200))
    count = 3
    parts = split_frame(frame, count)
    base_seq = 8
    video = None
    for part in range(count):
        seq = base_seq + part * 8
        v, ack, _ = p.accept(craft_video(SESSION, seq, count, part, parts[part]))
        if part < count - 1:
            assert v is None and ack is None
        else:
            assert ack is not None and (ack[2] | (ack[3] << 8)) == SESSION
            video = v
    assert video == frame
    assert p.video_bytes == sum(len(x) for x in parts)


def test_mock_udp_sender_streams_picture_to_receiver(tmp_path):
    """End-to-end without goggles: a mock sender streams a fragmented picture
    over real UDP localhost sockets; the receiver reassembles it to a file."""
    frame = bytes((i * 11 + 5) & 0xFF for i in range(150))
    count = 3
    parts = split_frame(frame, count)
    base_seq = 8

    rx = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    rx.bind(("127.0.0.1", 0))
    tx = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    tx.bind(("127.0.0.1", 0))
    try:
        for part in range(count):
            seq = base_seq + part * 8
            tx.sendto(craft_video(SESSION, seq, count, part, parts[part]), rx.getsockname())
        out = tmp_path / "picture.h264"
        with open(out, "wb") as f:
            packets, nbytes = receive(rx, LiveProtocol(session_id=SESSION), f,
                                      peer=None, max_video_packets=1, max_seconds=2)
        assert packets == 1
        assert out.read_bytes() == frame
        assert nbytes == len(frame)
    finally:
        rx.close()
        tx.close()