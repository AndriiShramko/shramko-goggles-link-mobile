# g3-console's Android app, read against our Goggles 3 rules (2026-12-19)

What this is: the written comparison [docs/tasks/g3-console-review.md](../tasks/g3-console-review.md) asks for —
what [lingxin14520/g3-console](https://github.com/lingxin14520/g3-console) (AGPL-3.0) does on a phone, step by step
against the 13 steps of the PC chain (issue
[#11](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/11), part 3 of
[android-to-goggles-2026-12-13.md](android-to-goggles-2026-12-13.md)), where it breaks our goggles-safety rules and
what we can use as facts. **Read-only: nothing was built, installed or run; no g3-console code is copied into this
repository** (hex strings and file:line references only).

**Pinned commit: `47f5871416192c8e3a565599047849cb3a1b755a`** (the repository HEAD on 2026-12-19; the task file
names the same commit). Every `file:line` link below points at that commit. The rules quoted are
[docs/warnings.md](../warnings.md) ("Rules every pull request keeps", R1–R7), this repository's
[AGENTS.md](../../AGENTS.md#rules), the main project's
[CONTRIBUTING.md](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/CONTRIBUTING.md#safety-rules-do-not-break-these)
and [docs/ARCHITECTURE.md](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/docs/ARCHITECTURE.md).

The app is small: ten Kotlin files under `android-app/app/src/main/java/com/g3console/mobile/` plus the manifest and
a USB filter. Its own words (file headers): the DUML part is a "1:1 port of g3-console/src/device-adb-enable.ts &
duml-tables.ts (based on toolya.dev)" — the same toolya lineage our `duml.py` came from.

## The 13 steps of the PC chain, against g3-console

| # | Step (our chain) | What g3-console does at `47f5871` | Verdict |
|---|---|---|---|
| 1 | Pick the goggles by bus name | First device in `UsbManager.deviceList` with VID `0x2CA3` / PID `0x0020` — [MainActivity.kt L228-231](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/MainActivity.kt#L228-L231); the attach filter is the same VID:PID — [usb_device_filter.xml](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/res/xml/usb_device_filter.xml). No name, no model. | **breaks a rule** — R3: "Pick the goggles only by their name on the USB bus: Goggles 3 and Integra share the USB ID 2ca3:0020" ([warnings.md](../warnings.md#rules-every-pull-request-keeps)); the main project adds "the program must refuses to guess and ask the user" ([CONTRIBUTING.md](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/CONTRIBUTING.md#safety-rules-do-not-break-these)). An Integra, Goggles 2 or N3 plugged in matches too. |
| 2 | Identity request, only `zv902` continues | None. `enableAdb` goes straight from the port search to the handshake — [DumlAdbEnabler.kt L136-151](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/DumlAdbEnabler.kt#L136-L151). The only reply check is the `</dji>` tag in the IN stream ([L175-177](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/DumlAdbEnabler.kt#L175-L177)) — an acknowledgement, not the `E3T ZV902` identity of [ARCHITECTURE.md](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/docs/ARCHITECTURE.md). | **breaks a rule** — R2: "Identify the goggles model before any command that changes something; anything not recognised gets read-only questions at most" ([warnings.md](../warnings.md#rules-every-pull-request-keeps)). The service-mode packet changes something and is sent to whatever answered. |
| 3 | tinkglass guard | None — no `bcdDevice` check anywhere (the guard exists because tinkglass USB mode is the same VID:PID with `bcdDevice 0x0540` and its own interfaces, [tinkerglass_guard.py](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/orchestrator/tinkerglass_guard.py)). | different but allowed — a gap against the chain, not a rule: on tinkglass goggles the DUML port search would simply not find our endpoints and stop with an error. |
| 4 | Handshake | 28 frames: 4 one-shots (cmd_set `0x00`, ids `0x01`, `0x51`, `0x32`, `0x31`) + 24 frames of cmd_set `0x00`, ids `0x14`–`0x2B`, then it waits for the `</dji>` tag — [DumlAdbEnabler.kt L144-151, L178-190](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/DumlAdbEnabler.kt#L144-L190). | same as ours — the same toolya-derived handshake our `duml.py`/`DumlGate` carry (the 28 packets `hs00`–`hs27` of our test vectors); ours is only gated behind the identity request of step 2. |
| 5 | The single service-mode packet | The packet itself is byte-identical to the main project's reference: `makePacket(WMS 0x1B, 0x07, 0x64, [0x01], ack 0x40, seq 0x2711)` self-checked against `550e04662a1b112740076401349d` — [DumlAdbEnabler.kt L140-142](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/DumlAdbEnabler.kt#L140-L142) ([ARCHITECTURE.md](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/docs/ARCHITECTURE.md) names the same bytes). But when the goggles do not re-enumerate, it probes **16 candidate ids `0x64, 0x65, 0x66, 0x63, 0x67, 0x60`–`0x6F`**, on by default — [L153, L201-208](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/DumlAdbEnabler.kt#L153). | the packet: same as ours. The probe: **breaks a rule** — ARCHITECTURE.md: "Only cmd_id 0x64 is sent; if it does not switch the goggles, the program stops (a scan of other ids exists for developers only, off by default)". |
| 6 | Wait for ADB | No automatic wait: after the enable packet the app tells the user to wait ~3 s and press "Connect G3" manually — [DumlAdbEnabler.kt L194-213](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/DumlAdbEnabler.kt#L194-L213), [MainActivity.kt L123-135](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/MainActivity.kt#L123-L135). The ADB interface is found by class `0xFF`, subclass `0x42`, protocol `0x01` — [UsbAdbClient.kt L50-66](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/UsbAdbClient.kt#L50-L66). | different but allowed — manual where ours polls; the interface match is the same `acm,adb` the main project waits for. |
| 7 | Model check | None. The ADB banner from CNXN is logged ("G3 已连接：…"), never compared against `zv902` — [UsbAdbClient.kt L113-150](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/UsbAdbClient.kt#L113-L150). | missing — the chain has it; no rule is broken *by this step alone* because R2 is already broken at step 2. |
| 8 | Receiver files present, SHA-256 checked read-only | Existence only: `[ -f /vendor/natartos/inject.sh ] && [ -f /vendor/natartos/natartos_loader.so ]` — [NatartosController.kt L12-15](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/NatartosController.kt#L12-L15). No hash; the app installs nothing — the user installs Natartos on the goggles first ("请先在眼镜安装 Natartos"). | different but allowed — R1 governs what the app *writes*; g3-console writes nothing into `/vendor`, so no hash is needed for its own writes. Against our chain it skips the read-only SHA-256 check. |
| 9 | Start the receiver | `setsid sh /vendor/natartos/inject.sh` detached, then polls `/data/local/tmp/natartos.log` for `mods loaded:` and probes `pidof dji_glasses` + `/proc/<pid>/maps` for `natartos_loader.so` — [NatartosController.kt L8-9, L25-42](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/NatartosController.kt#L25-L42). Before it: `getenforce` must say Permissive/0 — [L18-19](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/NatartosController.kt#L18-L19). | same as ours — the same `inject.sh` natartos mechanism the PC program uses; the receiver it starts is g3-console's own `fb_receiver`, not Eyepiece. |
| 10 | Forward TCP 42420 | No `adb forward` at all. The video stream is the stdin of the receiver process opened as an ADB shell stream: `shell:/vendor/natartos/apps/stream/fb_receiver`, or `shell:cat > /data/local/tmp/fb_pipe` when that FIFO exists — [ScreenCastService.kt L46-48, L119-128](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/cast/ScreenCastService.kt#L119-L128). | different but allowed — its own transport; nothing in the rules mandates the TCP forward for a third-party app. |
| 11 | Stream in the Eyepiece protocol | Not Eyepiece, not H.264: MediaProjection capture → **JPEG** (quality 66, height 720, width even ≥ 320 — [ScreenCastService.kt L134, L164](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/cast/ScreenCastService.kt#L134)), each frame prefixed with a 4-byte little-endian length and written to the receiver's stdin — [L189-193](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/cast/ScreenCastService.kt#L189-L193). A second mode posts AES-GCM-encrypted `(timestamp ‖ JPEG)` to a PC over cleartext HTTP with a `g3pair://` pairing secret — [L196-215](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/cast/ScreenCastService.kt#L196-L215). | different but allowed — its own receiver decodes its own JPEG frames; the encoder rules of ARCHITECTURE.md bind the Eyepiece route, not this one. |
| 12 | Keyframe on `EP_NEEDKEY` | Not applicable: every JPEG frame decodes on its own, there is no reference chain and no receiver request channel. | different but allowed — the step does not exist on this transport. |
| 13 | Stop through the receiver's normal stop | `touch /data/local/tmp/fb_stop` (the receiver's own stop flag) and close the stream — [ScreenCastService.kt L226-231](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/cast/ScreenCastService.kt#L226-L231). The receiver process is never killed. | same as ours — R5 respected: "Stop by the app's normal exit and its stop step, never by killing the receiver" ([warnings.md](../warnings.md#rules-every-pull-request-keeps)). |

## The questions the task asks, answered from the code

- **How does it pick the device?** VID:PID only (`0x2CA3:0x0020`, first match in the device list) —
  [MainActivity.kt L228-231](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/MainActivity.kt#L228-L231),
  [usb_device_filter.xml](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/res/xml/usb_device_filter.xml). Not by bus name, not by model.
- **Does it check the model before service mode?** No — no identity request at all; only the `</dji>` ack tag
  ([DumlAdbEnabler.kt L136-190](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/DumlAdbEnabler.kt#L136-L190)).
- **Which DUML command ids does it send?** Service mode: exactly `0x64` (WMS `0x1B`, cmd_set `0x07`) with the
  reference bytes — plus a default-on probe of `0x60`–`0x6F` when the goggles do not re-enumerate
  ([L153, L201-208](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/DumlAdbEnabler.kt#L153)).
  Handshake: cmd_set `0x00`, ids `0x01`, `0x51`, `0x32`, `0x31` and `0x14`–`0x2B`. Our rules allow exactly one
  service-mode id (`0x64`), the scan being developers-only and off by default (ARCHITECTURE.md).
- **What does it write on the goggles, where, and does it check a hash?** Nothing into `/vendor` (Natartos is
  installed by the user beforehand). At run time it only touches `/data/local/tmp/`: `rm -f` of its own stop/pipe/log
  files before a session ([NatartosController.kt L22](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/NatartosController.kt#L22)),
  `touch fb_stop` to stop ([ScreenCastService.kt L228](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/cast/ScreenCastService.kt#L228)),
  `cat` of its log and input nodes. All inside R1's allowed folders; **no SHA-256 check anywhere**; no `/system`, no
  remount, no writes outside `/data/local/tmp/` and `/vendor/natartos/` (read-only).
- **Does it call `reboot`, `setprop`, `setenforce`, write to `/system` or remount?** No to all five. `getenforce` is
  read-only and gates the module start ([NatartosController.kt L18-19](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/NatartosController.kt#L18-L19));
  the `rm -f` stays inside `/data/local/tmp/` (R4 respected).
- **How does its ADB client authenticate?** Standard ADB RSA: a 2048-bit key pair is generated once and kept in the
  app's private storage (`adb_rsa_priv.pk8` / `adb_rsa_pub.x509`), the AUTH token is answered with a SHA1withRSA
  signature and then the public key — [UsbAdbClient.kt L131-150, L267-316](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/UsbAdbClient.kt#L267-L316).
  Whether the goggles' adbd accepts it without a manual confirm in service mode is still the open question of
  [#11](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/11) — g3-console's code assumes it does.
- **What does it send to the receiver?** JPEG frames (quality 66, 720-line height), each as a 4-byte little-endian
  length + the JPEG bytes, into the stdin of `/vendor/natartos/apps/stream/fb_receiver` over the ADB shell stream (or
  into the `/data/local/tmp/fb_pipe` FIFO when present) —
  [ScreenCastService.kt L119-128, L189-193](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/cast/ScreenCastService.kt#L119-L128).
  The research's "JPEG frames" note is confirmed.

## Facts we can use (each with its `file:line` at the pinned commit)

1. **DUML vendor-interface endpoints**: bulk OUT endpoint number `0x04`, bulk IN `0x05` —
   [DumlAdbEnabler.kt L119-134](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/DumlAdbEnabler.kt#L119-L134).
   Consistent with ARCHITECTURE.md's `0x04`/`0x85` (the endpoint number excludes the direction bit).
2. **The ADB interface after service mode**: class `0xFF`, subclass `0x42`, protocol `0x01` —
   [UsbAdbClient.kt L50-66](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/UsbAdbClient.kt#L50-L66).
3. **The reference enable packet is byte-identical to ours** (`550e04662a1b112740076401349d`, seq `0x2711`) —
   [DumlAdbEnabler.kt L140-142](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/DumlAdbEnabler.kt#L140-L142):
   an independent confirmation of the toolya lineage both projects share.
4. **Handshake liveness signal**: the `</dji>` tag in the IN stream —
   [DumlAdbEnabler.kt L175-177](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/DumlAdbEnabler.kt#L175-L177)
   — a usable "the goggles answered" check while waiting for re-enumeration.
5. **A dependency-free ADB-over-USB client in pure Kotlin** (CNXN/AUTH/OPEN/OKAY/WRTE/CLSE, 24-byte little-endian
   header, max-payload negotiation 4096…256 KiB) — [UsbAdbClient.kt](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/UsbAdbClient.kt):
   a second reference for the [adb-usb-host](../tasks/adb-usb-host.md) task next to Kadb (the research's choice).
6. **The RSA key pair persisted in app-private storage** —
   [UsbAdbClient.kt L267-281](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/UsbAdbClient.kt#L267-L281).
7. **A frame-buffer receiver works on Goggles 3 over the ADB shell**: 4-byte-length-prefixed JPEG into the receiver's
   stdin, stop via a flag file —
   [ScreenCastService.kt L119-128, L189-193, L226-231](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/cast/ScreenCastService.kt#L119-L128).
   Evidence for the #11 design note: the phone-as-host + ADB-shell-stream transport is viable on real goggles.
8. **Input nodes on the goggles**: `/sys/class/input/event*` named `omc_keys`, `gpio_keys`, `ext_touch`, `ext_key`,
   `wheel_keys`; evdev record size 24 bytes (64-bit) or 16 (32-bit) chosen by `uname -m` —
   [GogglesInputReader.kt L31-43](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/control/GogglesInputReader.kt#L31-L43).
9. **The FPV stick (穿越摇杆 3) is a touch pad**: `ext_touch` ABS_MT codes `0x35`/`0x36`/`0x39`, coordinates
   normalised against 1919×1079 — [GogglesInputReader.kt L60-90](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/control/GogglesInputReader.kt#L60-L90)
   — a 1920×1080 coordinate space, useful for head/stick tracking later.
10. **`getenforce` gates the module start** (Permissive or 0 required) —
    [NatartosController.kt L18-19](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/NatartosController.kt#L18-L19):
    a read-only way to check the SELinux state before `inject.sh`, which our chain can reuse.
11. **The Android USB attach + permission flow** (`USB_DEVICE_ATTACHED` intent filter, runtime `requestPermission`) —
    [MainActivity.kt L228-243](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/MainActivity.kt#L228-L243),
    [AndroidManifest.xml](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/AndroidManifest.xml).

## Do not copy (every rule break, with the rule)

1. **VID:PID-only device selection** — [MainActivity.kt L228-231](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/MainActivity.kt#L228-L231),
   [usb_device_filter.xml](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/res/xml/usb_device_filter.xml).
   Breaks R3 ("Pick the goggles only by their name on the USB bus") and the main project's "refuses to guess and ask
   the user" ([CONTRIBUTING.md](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/CONTRIBUTING.md#safety-rules-do-not-break-these)):
   Goggles 3, Integra, Goggles 2 and N3 all answer to `2ca3:0020`.
2. **No identity/model gate before the service-mode packet** —
   [DumlAdbEnabler.kt L136-151](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/DumlAdbEnabler.kt#L136-L151).
   Breaks R2 ("Identify the goggles model before any command that changes something").
3. **The default-on `0x60`–`0x6F` candidate probe** —
   [DumlAdbEnabler.kt L153, L201-208](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/DumlAdbEnabler.kt#L153).
   Breaks ARCHITECTURE.md: "Only cmd_id 0x64 is sent; … a scan of other ids exists for developers only, off by default".
4. **No one-client-per-goggles guard** — nothing checks whether the PC program or another app already holds the
   goggles before `enableAdb`/`connect` ([MainActivity.kt L110-135](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/MainActivity.kt#L110-L135)).
   Our R5 requires the phone app to stop and say so, never take over a running session.
5. **No SHA-256 check of the receiver files** — existence only
   ([NatartosController.kt L12-15](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/usb/NatartosController.kt#L12-L15));
   our chain's step 8 checks the hashes read-only before starting anything.
6. **Cleartext HTTP for the LAN mode** (`usesCleartextTraffic="true"`,
   [AndroidManifest.xml](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/AndroidManifest.xml);
   [ScreenCastService.kt L196-215](https://github.com/lingxin14520/g3-console/blob/47f5871416192c8e3a565599047849cb3a1b755a/android-app/app/src/main/java/com/g3console/mobile/cast/ScreenCastService.kt#L196-L215))
   — not a goggles rule, but the screen leaves the phone unencrypted on the local network (the AES-GCM payload with
   the pairing secret mitigates eavesdropping on the frame content, not the metadata); do not carry this into our app
   without a documented reason.

## What this means for our chain (#11)

g3-console is the cross-check the research asked for: the phone-as-USB-host route to Goggles 3 is real (DUML on the
bulk interface, service mode `0x64`, ADB over `ff/42/01`, a receiver started by `inject.sh`, a stop flag file), and
its reference packet and handshake confirm our port. Everything it does that breaks a rule is a rule we keep: select
by name, identity before changes, one service-mode id, one client per goggles. Its JPEG-over-shell-stream transport is
an alternative to the Eyepiece/TCP route worth one line in the #11 design note — with the frame-size question of the
Integra route still open for it.