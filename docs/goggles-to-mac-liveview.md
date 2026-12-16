# Goggles 3 LiveView out to a Mac / PC — the receiver

`tools/goggles_liveview_recv.py` takes the picture your DJI Goggles 3 show and saves it, over the
USB cable, as a raw H.264 stream you can watch or record. It is the first working piece of the
"goggles to device" direction (the reverse of this repository's main phone-to-goggles route).

You do not need to program anything. Follow the steps below.

## What you need

- A **DJI Goggles 3** and a USB-C cable.
- A **Mac** (or a Windows / Linux PC — see "Other computers" below).
- **Python 3** (already on macOS and most Linux; on Windows install it from python.org).
- A free **RNDIS driver** on the Mac, because macOS does not speak the goggles' USB network
  protocol out of the box. Install **RNDISaurus** (Mac App Store, free, works on Apple Silicon and
  Intel) — or HoRNDIS / rndis-mac if you prefer. This makes the goggles appear as a network adapter.
- **ffmpeg** (only for turning the saved `.h264` into a normal `.mp4` video file).

## Step 1 — put the goggles in LiveView mode

1. Power on the Goggles 3.
2. In the goggles settings, turn **OTG Wired Connection** on.
3. Turn **LiveView sharing** on (this is what makes the goggles send the picture over USB).

## Step 2 — connect and check the network adapter

1. Plug the goggles into the Mac / PC with the USB-C cable.
2. On the Mac, after installing RNDISaurus, a new network adapter appears. macOS gives it an
   address in the `192.168.60.x` range (the goggles are `192.168.60.2`, the computer is usually
   `192.168.60.1`). You can check in *System Settings → Network* — look for the new USB adapter.

## Step 3 — run the receiver

Open a terminal, go to this repository, and run (replace the local address with the one your
adapter got if it is not `192.168.60.1`):

```
python3 tools/goggles_liveview_recv.py --local 192.168.60.1 --output picture.h264
```

The receiver subscribes to the goggles and writes the live H.264 picture to `picture.h264`.
Press **Ctrl-C** to stop. To record for a fixed time, add `--seconds 30`.

## Step 4 — watch or keep the recording

The saved file is a raw H.264 stream (the bytes exactly as they arrive). To make it a normal video
file without losing quality (no re-encoding):

```
ffmpeg -r 30 -f h264 -i picture.h264 -c copy picture.mp4
```

Then open `picture.mp4` as usual.

## How this was tested (without any goggles)

The protocol logic and the receive loop are covered by `tests/test_goggles_liveview.py`, which runs
a **mock UDP sender** that plays the part of the goggles over local UDP sockets. So the receiver can
be verified on a dev machine with no goggles and no Mac:

```
python3 -m pytest tests/test_goggles_liveview.py -q
```

All tests pass. The real-goggles run (Steps 1–4 above) is the part that still needs your hardware —
the protocol, the fragmentation/reassembly and the acknowledgement handling are exercised by the
tests, and the upstream project validated this same session on macOS.

## Other computers (Windows / Linux)

On Windows and Linux the goggles' RNDIS adapter appears as a network interface with no extra driver,
so the same command works — point `--local` at that interface's `192.168.60.x` address.

## Prior art and attribution

- **Adapted from:** [goggle-3-liveview (FPV Studio)](https://github.com/knpuma/goggle-3-liveview),
  Copyright (c) 2026 FPV Studio and Goggle 3 LiveView contributors, **SPDX AGPL-3.0-only**.
  The LiveView UDP session and reassembly logic is a port of its `LiveProtocol.cs` ("own
  implementation of the same UDP session validated on macOS") and the receive loop is a port of its
  `UdpVideoReceiver.cs`. The adapted file keeps the AGPL-3.0-only header and the upstream copyright;
  see the `NOTICE` entry. **Authors to invite:** @knpuma (goggle-3-liveview).
- The same protocol is driven over IOKit on macOS by the upstream C probe
  (`Sources/GogglesRNDISProbe/main.c`); this receiver runs it over an ordinary UDP socket, which is
  why a RNDIS driver is needed on macOS.
- Research background: `docs/research/goggles-to-phone-streaming.md`.

## Known limits / next steps

- **Bitrate is what the goggles' encode mode gives** (about 1080p30); this receiver does not change
  it yet. The selectable + auto-adjusting bitrate (the `BitrateController` from the research doc) is
  the next piece of work.
- A driver-free macOS path (porting the upstream IOKit C probe) is a possible follow-up for people
  who do not want to install a RNDIS driver.