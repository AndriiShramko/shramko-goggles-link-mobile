#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-only
# Copyright (c) 2026 FPV Studio and Goggle 3 LiveView contributors
#
# LiveView receiver for the DJI Goggles 3: takes the picture the goggles show
# out over their RNDIS/UDP LiveView link and saves it as a raw H.264 stream.
#
# Adapted from goggle-3-liveview (FPV Studio),
# https://github.com/knpuma/goggle-3-liveview  (SPDX AGPL-3.0-only):
#   * the session / reassembly logic is a port of
#     Windows/Goggles3.Core/LiveProtocol.cs ("own implementation of the same
#     UDP session validated on macOS");
#   * the UDP receive loop is a port of Windows/Goggles3.Core/UdpVideoReceiver.cs.
# The protocol is the same one the upstream C probe (Sources/GogglesRNDISProbe/
# main.c) drives over IOKit on macOS; here it runs over an ordinary UDP socket,
# so on macOS the goggles' RNDIS adapter has to appear as a network interface
# first (a free RNDIS driver such as RNDISaurus, or HoRNDIS / rndis-mac) --
# macOS has no built-in RNDIS support. See docs/goggles-to-mac-liveview.md.
#
# Real goggles (after the RNDIS interface is up and has 192.168.60.x):
#     python3 tools/goggles_liveview_recv.py --local 192.168.60.1 --output picture.h264
# Remux without re-encoding (the stream is H.264 Annex-B, bytes as on the wire):
#     ffmpeg -r 30 -f h264 -i picture.h264 -c copy picture.mp4
#
# Self-test without any goggles (mock UDP sender): tests/test_goggles_liveview.py
#     python3 -m pytest tests/test_goggles_liveview.py -q

import argparse
import random
import socket
import sys
import time

HANDSHAKE_LEN = 48
ACK_LEN = 30
GOGGLES_HOST = "192.168.60.2"
GOGGLES_PORT = 9003
LOCAL_PORT = 12346


class LiveProtocol:
    """LiveView UDP session: handshake, datagram validation, video reassembly.

    Port of goggle-3-liveview LiveProtocol.cs (AGPL-3.0-only). Single-threaded.
    Completed units keep a dedup marker but not their payload; at most 32 units
    are retained (oldest is evicted first).
    """

    # goggle-3-liveview LiveProtocol.cs CreateHandshake() template; bytes [2:4]
    # are the session id (written at create time) and byte [7] its XOR checksum.
    _HANDSHAKE = bytes([
        0x30, 0x80, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        0xd0, 0xe9, 0x64, 0x00, 0x64, 0x00, 0xc0, 0x05,
        0x14, 0x00, 0x00, 0x0a, 0x00, 0x64, 0x00, 0x64,
        0x00, 0xc0, 0x05, 0x14, 0x00, 0x00, 0x64, 0x00,
        0x14, 0x00, 0x64, 0x00, 0xc0, 0x05, 0x14, 0x00,
        0x00, 0x64, 0x00, 0x01, 0x01, 0x04, 0x0a, 0x02,
    ])
    # goggle-3-liveview LiveProtocol.cs CreateAck() template; bytes [2:4] are
    # the session id, bytes [8:12] the acknowledged sequence (twice), byte [7]
    # its XOR checksum.
    _ACK = bytes([
        0x1e, 0x80, 0x00, 0x00, 0x00, 0x00, 0x04, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0xd0, 0xe9,
        0xd0, 0xe9, 0x00, 0x00, 0xd0, 0xe9, 0xd8, 0xe9,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
    ])

    def __init__(self, session_id=None):
        self.session = session_id if session_id is not None else random.randrange(0x10000)
        self.video_bytes = 0
        self._units = {}
        self._order = []

    @staticmethod
    def header_xor(data):
        result = 0
        for i in range(7):
            result ^= data[i]
        return result

    def create_handshake(self):
        b = bytearray(self._HANDSHAKE)
        b[2] = self.session & 0xFF
        b[3] = (self.session >> 8) & 0xFF
        b[7] = self.header_xor(b)
        return bytes(b)

    def _unit(self, key, count):
        unit = self._units.get(key)
        if unit is None:
            if len(self._units) >= 32:
                del self._units[self._order.pop(0)]
            unit = {"count": count, "parts": [None] * count, "received": 0, "complete": False}
            self._units[key] = unit
            self._order.append(key)
        return unit

    def create_ack(self, sequence):
        b = bytearray(self._ACK)
        b[2] = self.session & 0xFF
        b[3] = (self.session >> 8) & 0xFF
        b[8] = sequence & 0xFF
        b[9] = (sequence >> 8) & 0xFF
        b[10] = sequence & 0xFF
        b[11] = (sequence >> 8) & 0xFF
        b[7] = self.header_xor(b)
        return bytes(b)

    def accept(self, message):
        """Validate one datagram payload and reassemble.

        Returns (video_frame_or_None, ack_or_None, handshake_confirmed_bool),
        matching goggle-3-liveview LiveProtocol.Accept / PacketResult.
        """
        n = len(message)
        if (n < 8
                or ((message[0] | (message[1] << 8)) & 0x7FFF) != n
                or (message[2] | (message[3] << 8)) != self.session
                or message[7] != self.header_xor(message)):
            return (None, None, False)
        if message[6] == 0:
            return (None, None, True)
        if message[6] != 2 or n < 20:
            return (None, None, False)
        count = message[17] & 0x7F
        part = (message[17] >> 7) | (message[18] << 1) | (message[19] << 9)
        if count == 0 or part >= count:
            return (None, None, False)
        sequence = message[4] | (message[5] << 8)
        key = ((sequence & 0xFFF8) - part * 8) & 0xFFFF
        unit = self._unit(key, count)
        if len(unit["parts"]) != count:
            return (None, None, False)
        ack = self.create_ack(sequence) if part + 1 == count else None
        if unit["complete"] or unit["parts"][part] is not None:
            return (None, ack, False)
        unit["parts"][part] = bytes(message[20:])
        self.video_bytes += n - 20
        unit["received"] += 1
        if unit["received"] != count:
            return (None, ack, False)
        frame = b"".join(unit["parts"])
        unit["complete"] = True
        unit["parts"] = [None] * count
        return (frame, ack, False)


def receive(sock, protocol, out, peer=None, max_seconds=None, max_video_packets=None,
            log=None):
    """Receive and reassemble LiveView datagrams; write the H.264 to `out`.

    `sock` is a bound UDP socket. When `peer` is given the handshake is (re)sent
    to it every second until the first video packet arrives, mirroring
    goggle-3-liveview UdpVideoReceiver.RunAsync. Returns (video_packets, bytes).
    Testable: pass a localhost socket and a mock sender as `peer`.
    """
    if log is None:
        log = lambda m: None
    handshake = protocol.create_handshake()
    started = False
    video_packets = 0
    last_subscribe = -1.0
    last_stats = time.monotonic()
    last_bytes = 0
    started_at = time.monotonic()
    while True:
        now = time.monotonic()
        if peer is not None and not started and now - last_subscribe >= 1.0:
            try:
                sock.sendto(handshake, peer)
            except OSError:
                pass
            last_subscribe = now
        if max_seconds is not None and now - started_at >= max_seconds:
            break
        if max_video_packets is not None and video_packets >= max_video_packets:
            break
        sock.settimeout(0.25)
        try:
            data, addr = sock.recvfrom(65536)
        except socket.timeout:
            continue
        except OSError:
            break
        video, ack, confirmed = protocol.accept(data)
        if confirmed:
            log("LiveView session confirmed.")
        if ack is not None:
            try:
                sock.sendto(ack, addr)
            except OSError:
                pass
        if video is not None:
            started = True
            video_packets += 1
            out.write(video)
            out.flush()
            now = time.monotonic()
            if now - last_stats >= 1.0:
                log("bitrate %.2f Mbit/s" % ((protocol.video_bytes - last_bytes) * 8
                                             / (now - last_stats) / 1_000_000))
                last_stats = now
                last_bytes = protocol.video_bytes
    return (video_packets, protocol.video_bytes)


def _parse_args(argv):
    p = argparse.ArgumentParser(description="Receive the DJI Goggles 3 LiveView picture over RNDIS/UDP.")
    p.add_argument("--local", default="0.0.0.0",
                   help="local address to bind (set to the RNDIS interface address, e.g. 192.168.60.1)")
    p.add_argument("--port", type=int, default=LOCAL_PORT, help="local UDP port (default 12346)")
    p.add_argument("--remote", default="%s:%d" % (GOGGLES_HOST, GOGGLES_PORT),
                   help="goggles address host:port (default 192.168.60.2:9003)")
    p.add_argument("--output", default="goggles-liveview.h264", help="output H.264 file")
    p.add_argument("--seconds", type=float, default=None, help="stop after N seconds (default: run until Ctrl-C)")
    p.add_argument("--quiet", action="store_true", help="only print errors")
    return p.parse_args(argv)


def main(argv=None):
    args = _parse_args(argv if argv is not None else sys.argv[1:])
    host, _, port = args.remote.rpartition(":")
    peer = (host, int(port))
    log = (lambda m: None) if args.quiet else (lambda m: print(m, file=sys.stderr))
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    try:
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_RCVBUF, 2 * 1024 * 1024)
    except OSError:
        pass
    sock.bind((args.local, args.port))
    log("listening on %s:%d, subscription -> %s:%d" % (args.local, args.port, peer[0], peer[1]))
    try:
        with open(args.output, "wb") as out:
            log("saving H.264 to %s (Ctrl-C to stop)" % args.output)
            packets, nbytes = receive(sock, LiveProtocol(), out, peer=peer,
                                      max_seconds=args.seconds, log=log)
            log("done: %d video packet(s), %d bytes H.264" % (packets, nbytes))
    except KeyboardInterrupt:
        log("interrupted")
    finally:
        sock.close()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())