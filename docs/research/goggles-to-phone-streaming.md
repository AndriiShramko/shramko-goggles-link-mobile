# Goggles to phone and PC over USB: research and design (2026-12-16)

What this is: a research-and-design pass for the phone apps, made on 2026-12-16 from public sources and read-only
GitHub API calls. It covers the **other** direction from this repository's main route: not the phone's screen into the
goggles, but the picture the goggles show, taken out to a phone (Android, iPhone) or a PC over a USB cable. The PC half
of the same direction is already planned in the main project
([issue #229](https://github.com/AndriiShramko/shramko-goggles-link/issues/229) and its
`docs/goggles-to-device/PLAN.md`); this document is the phone-side complement and the shared bitrate design.
**Nothing here was run on goggles or phones by us.** Every claim about a third-party project is its author's claim.
The same facts as data, each with its source, the date read and a confidence:
[goggles-to-phone-streaming.json](goggles-to-phone-streaming.json).

## 0. Why this direction lives in this repository

The main route of this repository ([docs/plan.md](../plan.md)) is phone screen to goggles. But the same plan states the
reason this research is here too: *"an Android encoder and a USB transport written here are meant to serve both
directions."* The reverse direction is what the main project calls **goggles to device** (#229): *"record the goggles'
picture at the highest resolution, bitrate and fps they can give, because DJI's own liveview is weak."* The phone apps
share the encoder and the transport with that work, so the prior art and the bitrate design are recorded here as well.

## 1. What already exists (eco-scan, 2026-12-16)

The two generations of goggles behave differently on the USB bus, so the prior art splits in two.

### Old generation (DJI FPV Goggles, Goggles V2): the goggles are a USB *device*

Any host can read the stream. No role swap, no accessory mode.

- **[fpv-wtf/voc-poc](https://github.com/fpv-wtf/voc-poc)** (MIT, 488 stars) — the proof of concept this whole niche
  grew from. Send the magic packet `0x524d5654` to the Bulk-OUT endpoint, read H.264 from Bulk-IN. On Windows the Bulk
  endpoint needs a WinUSB driver via Zadig — the same libwdi/WinUSB track our main project already uses. It has 40+
  forks and ports in C, C++, Go and JavaScript (`fpvout/fpvout-c`, `-cpp`, `-go`, `live.fpvout.com`,
  `ZhaoGY-N/voc-poc`, `mariansoban/dji-voc-gstreamer`). It seeded the community projects: WideFPV (Chrome webapp),
  CosmoStreamer (paid Raspberry Pi image), CosmoStreamer-NG (free native Windows app), DigiView-SBC (Pi image) and
  [fpv-dvca](https://github.com/d4rken/fpv-dvca) (Android, DVR + VR mode).
- **[dr00min/o3-usb-decoder](https://github.com/dr00min/o3-usb-decoder)** (MIT) — Goggles 2 / O3 USB live video to a
  Raspberry Pi HDMI output.

### Current generation (Goggles 3, N3): the goggles are the USB *host*

The roles are reversed from the old generation: the phone (or a board impersonating one) is the device. This is the
generation every current project targets.

- **[wllm-rbnt/third-eye](https://github.com/wllm-rbnt/third-eye)** (MIT, 20 stars) — receive the live H.264 of
  Goggles 3 over USB on Linux. A board (Raspberry Pi 4B) acts as the phone through the kernel's USB Raw Gadget, with
  two transports: Android Open Accessory 2.0, or an Apple role swap into iAP2. **The iOS transport needs no MFi
  coprocessor: on this link the goggles are the party that authenticates and the host only verifies** (this refines
  the iPhone verdict of [issue #18](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/18)). Output
  is H.264 Annex-B, 1920x1080 at 30 fps, bytes as on the wire; record with `-c copy`. **Bitrate is not given, and
  there is no control over resolution or frame rate** — the goggles decide. It is the open counterpart to the
  closed-source CosmoStreamer and the current-generation equivalent of voc-poc. 3 forks, no pull requests yet.
- **[knpuma/goggle-3-liveview](https://github.com/knpuma/goggle-3-liveview)** (MIT, 29 stars) — "FPV Studio" for
  macOS and Windows. Uses the goggles setting *OTG Wired Connection* plus LiveView sharing: the goggles appear as a
  USB network adapter (RNDIS) and send UDP from `192.168.60.2:9003`. Preview 1080p; records H.264 or H.265 MP4 at
  three quality levels; clean output for OBS. Its own note: *"FPS, resolution and bitrate describe the video processed
  by the computer, not the aircraft radio link."*
- **[Kristian-Buriasco/gogglecast](https://github.com/Kristian-Buriasco/gogglecast)** (GPL-3.0-or-later, 8 stars) —
  native macOS live view over USB-C. A root launch daemon claims the goggles over libusb and runs a privately
  reverse-engineered protocol; the app decodes H.264 passthrough with VideoToolbox. Up to 59/60 fps *"when the goggles
  send it"*; **about 30 fps is the goggles' own encode mode, not the app's choice**. RTMP/SRT/NDI outputs, recording,
  stats overlay (resolution, framerate, bitrate, dropped frames).
- **[jtm2kfpv-git/DJI-Unchained-VOC](https://github.com/jtm2kfpv-git/DJI-Unchained-VOC)** (Apache-2.0, 10 stars) —
  Android receiver for the wired live view of **Goggles N3** with O4 Air Unit Pro or Avata 2. Android Open Accessory
  discovery, H.264 on port `0x574a` with incremental `logiclink` framing, hardware decode to a `SurfaceView`, and a
  **lossless MP4 remux of the original stream (no re-encode)**. No `INTERNET` permission, no root. Its protocol is
  pinned to `samuelsadok/dji_protocol`. Active: 14 merged pull requests.
- **[samuelsadok/dji_protocol](https://github.com/samuelsadok/dji_protocol)** (no licence stated) — the protocol notes
  the two projects above build on. For N3: iOS role by MFi, interface 1 alt 1, DUML plus video on port 22346; **N3
  needs two DUML start commands repeated every 5 s**. Raw H.264, size not named.
- **[brendan779/N3Live](https://github.com/brendan779/N3Live)** (7 stars) — live N3 FPV video on macOS over USB-C
  (research / WIP).
- **SquirrelCast** ([public site](https://xnuclearsquirrel.github.io/SquirrelCast-Public/), closed source) — O3/O4
  and Goggles 3: an Android phone on USB-C to the goggles, a Windows receiver over the goggles' Wi-Fi sharing,
  WebRTC/RTSP out. Frame parameters not named.
- **E420Z Goggles Stream** (in [E420Z/DJI-GOGGLE-N3-ADB-ROOT-SHELL-APP](https://github.com/E420Z/DJI-GOGGLE-N3-ADB-ROOT-SHELL-APP),
  AGPL-3.0-or-later) — goggles to PC **up to 60 Mbps** through the same root method as the N3 control deck.

### What the eco-scan shows

- The reverse direction is real and active, but there is **no single dominant open solution**; each project picks one
  platform or one transport.
- **Every public USB or Wi-Fi reverse gives 1080p30.** The main project's plan puts it bluntly: the goggles' liveview
  branch *"seems to cut the picture below what the goggles show"* — that is the "weak DJI quality" to beat.
- **No public USB-video reverse exists for Goggles 2 or Integra yet.** They need a USB capture of DJI Fly talking to
  the goggles (usbmon on a rooted phone, a hardware analyser, or a gadget board like third-eye).
- **None of the receiving apps controls the stream's bitrate.** It is set by the goggles' encode mode. This is the gap
  the design below addresses.

## 2. The bitrate problem ("the built-in terrible low bitrate")

The phrase from #229 is *"DJI's own liveview is weak."* Concretely, from the public sources:

- The goggles **composite and encode** the liveview stream, so its ceiling is DJI's liveview ceiling: 1080p, about
  30 fps (possibly 60), and a bitrate that no public source names but every source describes as weak.
- The **air unit can give far more**: the O4 Air Unit Pro does 1080p at 30/48/50/60/100 fps, and with Goggles 3 +
  Avata 2 the link maximum is **60 Mbps** (DJI specs; 100/130 Mbps look like recording rates on the unit, not the
  link). The main project's Track B taps this stream inside the goggles, where it is clean of OSD by nature.

So "the built-in terrible low bitrate" is the **goggles' liveview output**. There are two ways past it, and the main
project's plan names them as two tracks:

- **Track A — DJI liveview over USB, no root.** Take the stream the goggles already share. Bitrate stays at DJI's
  ceiling. This is what third-eye, goggle-3-liveview, gogglecast and DJI-Unchained-VOC do.
- **Track B — the air unit's own stream, tapped inside the goggles (advanced).** Up to 60 Mbps / 1080p100, clean of
  OSD. Needs the project's service mode (a temporary root) and its device-safety rules; starts read-only.

## 3. How others handle bitrate (numbers and links)

| Project | Direction | Bitrate | Where the number comes from |
|---|---|---|---|
| [YMirror](https://github.com/YLabs-FPV/YMirror) | phone to goggles | MediaCodec default **16 Mbps** | its `ScreenEncoder.kt`, read in the 2026-12-13 research |
| E420Z Goggles Stream | goggles to PC | **up to 60 Mbps** | the N3 root method, #229 |
| O4 Air Unit Pro link | air unit to goggles | **up to 60 Mbps**, 1080p100 | DJI specs, quoted in the main PLAN.md |
| third-eye, gogglecast, goggle-3-liveview | goggles to PC | **not named; the goggles decide** | their READMEs |
| main project PC pipeline | goggles to PC | **stream copy by default**; re-encode only to a user target | `docs/goggles-to-device/PLAN.md` |
| [scrcpy](https://github.com/Genymobile/scrcpy) (way B) | phone to PC | selectable bitrate | scrcpy options |

The pattern is consistent: **the sender sets the bitrate.** In the phone-to-goggles direction that is the phone's
encoder, which we own and can make selectable. In the goggles-to-phone/PC direction it is the goggles' liveview
encoder (fixed and weak, Track A) or the air unit (high, Track B). **Nobody has publicly built an auto-adjusting
bitrate for either direction over USB** — that is the open part of this design.

## 4. Design: a selectable bitrate that auto-adjusts

The key fact from the eco-scan is that **bitrate control lives on the encoder side.** Our apps own the encoder in the
phone-to-goggles direction (this repository's main route). In the goggles-to-phone/PC direction the app does not
encode the source — it receives H.264. So a "selectable, auto-adjusting bitrate" for the reverse direction means one
of three things, and the design supports all three under one controller:

1. **Ask the goggles for a better encode mode** (DUML). Whether the liveview bitrate or mode can be requested over
   DUML is an open question (§7); if it can, the controller sends the request and the goggles raise their own ceiling.
2. **Take Track B** — the air unit's stream at up to 60 Mbps — where the "low bitrate" problem disappears at the
   source.
3. **Re-encode on the device** to a user-chosen or auto-chosen target, which is what the main project's PC pipeline
   already does for an OBS or live output.

### The BitrateController

One small controller, shared by all three platforms, picks the encoder's target bitrate:

- **Manual mode** — the user picks a target (for example 8 / 16 / 30 / 60 Mbps). Used for a known-stable recording,
  and for stream copy when the source is already good (Track B at 60 Mbps needs no re-encode).
- **Auto mode** — starts conservative and adapts inside a measured envelope, never a guessed one:
  - the **USB bulk throughput** actually measured on the link, not assumed;
  - the **encoder and decoder load** on the device (a phone or a Pi must not overheat or drop frames);
  - the **frame-size cap** — the AOA guard's 56,000-byte cap with keyframe resync, because goggles-bridge's tests saw
    large keyframes turn the picture black until a power cycle;
  - **dropped-frame feedback** — back off when the device or the link falls behind.

The default stays **stream copy** when the source is already within budget (near-zero CPU, nothing to overheat); the
controller only re-encodes when the user asks for another size, bitrate or fps, or when auto mode sees the source is
over the envelope. This matches the main project's PC pipeline and extends it with the auto mode neither has yet.

### Per platform

- **Android.** USB host API (plus libusb where needed), MediaCodec for H.264 encode and decode, MediaMuxer for
  recording. AOA is how DJI Fly works, and third-eye shows the goggles open the stream to a phone role. The auto mode
  drives MediaCodec's bitrate parameter inside the frame cap; the encoder requirements are the main project's
  (exactly 1920x1080, no B-frames, one reference frame, regular keyframes).
- **Windows.** WinUSB through our libwdi track, or the RNDIS path goggle-3-liveview uses. Hardware decode
  (D3D11VA / NVDEC / QSV) for the preview, hardware encode (NVENC / QSV / AMF) for a re-encode target, record by
  stream copy by default. This is the main project's PC pipeline; the phone apps share the codec knowledge.
- **iPhone / iPad.** Direct USB needs Apple MFi (iAP2), which is not open to us — the verdict of
  [issue #13](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/13) and #18. third-eye gets around
  it by faking the role on a board with no MFi chip, because on this link the goggles authenticate and the host only
  verifies. The realistic phone path is a **Wi-Fi relay** (WebRTC or LL-HLS) from a PC or an Android device to a
  browser on the iPhone; the bitrate is chosen on the relay or sender side, so the same BitrateController applies
  there. DriverKit on M-series iPads is a separate, still-open cable question.

## 5. Auto against manual (justification)

- **Auto is needed because the envelope is unknown and varies.** USB bandwidth depends on the cable, the port and the
  host role; encoder and decoder power varies by device; and the AOA frame cap can freeze the goggles if a keyframe
  is too large. A fixed high bitrate risks stalls or a black screen; a fixed low bitrate wastes the link. Auto adapts
  inside the measured envelope and keeps the picture alive — which is exactly what "auto-adjusts to the device's
  capabilities" asks for.
- **Manual is still needed** because a person recording a flight wants a known, stable target, and stream copy when
  the source is already 60 Mbps.
- **Both, as the task allows:** manual selection for control, auto as the safe default. This is how scrcpy and the
  main project's PC pipeline already behave (copy by default, re-encode to a user target), extended with the auto
  mode that neither has yet.

## 6. Licences and reuse (this repository is AGPL-3.0-or-later)

| Project | Licence | Reuse for us |
|---|---|---|
| third-eye, goggle-3-liveview, voc-poc and the `fpvout-*` ports, o3-usb-decoder | MIT | yes, with the notice kept |
| DJI-Unchained-VOC | Apache-2.0 | yes, with the notice kept |
| gogglecast | GPL-3.0-or-later | read-only for now; ask the author first, then credit |
| YMirror, goggles2-android-bridge, goggles-bridge | GPL-3.0-only | combine under GPLv3 section 13; copied files keep their GPL-3.0-only header |
| dji_protocol | none stated | facts only, no code |
| SquirrelCast | closed source | facts only |

Licences were read on 2026-12-16 from the projects' own pages. Any code reuse keeps the author's copyright line and
goes into `NOTICE`.

## 7. Open questions, and the smallest safe test for each

| Unknown | Smallest safe test |
|---|---|
| The Goggles 3 liveview maximum above 1080p30, and what limits it | run third-eye or the main project's `tools/goggles-recv` on real goggles and log the numbers — #229 asks for exactly this |
| Whether the bitrate or encode mode can be requested from the goggles over DUML | a read-only DUML probe on prepared goggles |
| Whether Track B (the air unit's stream) can be read without touching the picture | the read-only decoder-input check on Goggles 3 and N3 |
| The Goggles 2 / Integra USB format | a USB capture of DJI Fly talking to the goggles |
| Latency of any of these paths | a stopwatch photo through the goggles next to the PC clock, as in the main project's latency gate G9 |

Found a mistake or a newer source? The research-check task in [docs/tasks/](../tasks/README.md) is for exactly that.