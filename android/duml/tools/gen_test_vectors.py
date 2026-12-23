#!/usr/bin/env python3
"""Regenerate the DUML test vectors that android/duml's JVM tests pin.

The expected values in DumlTest.kt are the output of this script, run against the main project's
orchestrator/duml.py (Shramko Goggles Link). Point it at the directory that holds duml.py, for
example from android/duml/tools/ when the two repositories are checked out side by side:

    python gen_test_vectors.py ../../../../shramko-goggles-link/orchestrator

Copy the printed vectors into DumlTest.kt and note the main project's commit hash there (the
vectors currently pin commit 52c0b48274dfc5f0010b4bfc2347fa225ebf4137).
"""
import sys

if len(sys.argv) < 2:
    sys.exit("usage: python gen_test_vectors.py <path-to-shramko-goggles-link/orchestrator>")
sys.path.insert(0, sys.argv[1])
import duml  # noqa: E402


def hx(b):
    return bytes(b).hex()


SAMPLES = [b"", bytes([0x00]), bytes([0x55]), bytes([0x01, 0x02, 0x03]), bytes(range(8))]

print("=== CRC8 ===")
for b in SAMPLES:
    print("crc8 %s = 0x%02X" % (hx(b), duml.crc8(b)))

print("=== CRC16 ===")
for b in SAMPLES:
    print("crc16 %s = 0x%04X" % (hx(b), duml.crc16(b)))

print("=== FRAME / MAKE_PKT ===")
print("make_pkt(WMS,0x07,0x64,[0x01],0x40,0x2711) =",
      hx(duml.make_pkt(duml.WMS, duml.CMDSET_WMS, 0x64, [0x01], 0x40, 0x2711)))
print("make_pkt(IDENTITY_DST,0x00,0xFF,[0x00],0x40,0x2700) =",
      hx(duml.make_pkt(duml.IDENTITY_DST, 0x00, 0xFF, [0x00], 0x40, 0x2700)))
print("frame(bytes([0x2A,0x1F,0x10,0x27,0x40,0x00,0x01])) =",
      hx(duml.frame(bytes([0x2A, 0x1F, 0x10, 0x27, 0x40, 0x00, 0x01]))))

print("=== IDENTITY / ENABLE ===")
print("identity_pkt() =", hx(duml.identity_pkt()))
print("adb_enable_pkt(0x2711) =", hx(duml.adb_enable_pkt(0x2711)))

print("=== ENABLE_PLAN ===")
plan = duml.enable_plan()
print("init_count =", plan["init_count"])
print("handshake_n =", len(plan["handshake"]))
for i, h in enumerate(plan["handshake"]):
    print("hs%02d = %s" % (i, hx(h)))
print("enable =", hx(plan["enable"]))
print("expect =", plan["expect"])
print("ports =", [(p.iface, "0x%02X" % p.ep_out, "0x%02X" % p.ep_in) for p in plan["ports"]])

print("=== PKT_KIND ===")
print("pkt_kind(identity_pkt()) =", duml.pkt_kind(duml.identity_pkt()))
print("pkt_kind(adb_enable_pkt()) =", duml.pkt_kind(duml.adb_enable_pkt()))
print("pkt_kind(short) =", duml.pkt_kind(bytes([0x55, 0x0e])))

print("=== PARSE_IDENTITY ===")
for sample in [b"E3T ZV902", b"e3t_zv901", b"nothing here", b"ZV902 ZV901"]:
    print("parse_identity(%r) = %r" % (sample, duml.parse_identity(sample)))