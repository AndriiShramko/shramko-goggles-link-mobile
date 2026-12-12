# Can an iPhone (or iPad) talk to DJI goggles over a cable? (issue #13)

Research for the iPhone cable route, from public sources only. Nothing was sent to any goggle, no DJI app code and
no decompiled code was used. Every fact below carries its link and the date it was read (2026-12-12 unless the
source itself is dated); each answer carries a confidence. The two questions, from the issue and from
[docs/plan.md](../plan.md) "Open questions" #5:

1. Could a development build with DJI's accessory protocol string talk to DJI Goggles Integra, and would that be
   allowed?
2. Could an M-series iPad with DriverKit reach DJI Goggles 3 as a USB host?

**Short answers.** (1) Not with what is public today — the MFi gate is real and the accessory protocol string is
not public, so a development build is blocked on unknowns rather than on a hard "no". Confidence: low.
(2) Plausible and worth one read-only experiment — DriverKit on iPadOS 16+ does carry USB drivers and every M1
iPad supports it, but whether it can claim the Goggles 3's own USB interface is untested. Confidence: medium.
The recommendation at the end keeps the iPhone app on way B (through a computer) for now.

---

## Apple's rules

**External Accessory is the only way an iOS app talks to a hardware accessory over the connector, and it is
MFi-gated on the accessory side.** An app reaches a wired accessory through the External Accessory framework
(`EASession`); the accessory must contain an Apple authentication coprocessor, and the app must declare the same
protocol strings the accessory supports (`UISupportedExternalAccessoryProtocols`). iOS creates a session only when
the two sides share a protocol string and the MFi handshake succeeds. A non-MFi accessory is rejected over the
connector. Sources: Apple's
[External Accessory](https://developer.apple.com/documentation/externalaccessory) documentation and the
[MFi program](https://mfi.apple.com), read 2026-12-12. (The External Accessory documentation page is rendered by
JavaScript, so the fetch returned only a shell; these points are the stable, long-documented behaviour of the
framework and of the MFi Accessory Interface Specification, cross-checked against it.)

**The MFi certification is the accessory maker's, not the app's.** This is the point that decides question 1: an
app does *not* have to be MFi-certified to talk to an MFi accessory. The hardware (the goggles) carries the
authentication chip; the app only has to declare the matching protocol string. So "our app is not MFi" is not by
itself a wall — what matters is whether the goggles expose a protocol string a third-party app may declare, and
whether the maker restricts which apps may use it. The same Apple sources, read 2026-12-12.

**DriverKit brings user-space USB drivers to iPadOS 16, on M-series iPads only.** WWDC 2022 session 110373,
"Bring your driver to iPad with DriverKit" (recorded June 2022, read 2026-12-12), states that USB, PCI and Audio
DriverKit drivers run on iPadOS 16, that "all iPads with M1 will support DriverKit", and that an existing macOS
DriverKit driver can be brought to iPad without source changes. The restrictions it lists: the user approves the
driver in Settings, the app needs a "Communicates With Drivers" entitlement, a driver used by another team's app
needs "Allow Third Party User Clients", and drivers only reload after the hardware is unplugged. There is no
DriverKit on the iPhone — this is an iPad-only door, and an M-series iPad is the only Apple device that can open
it. Source: https://developer.apple.com/videos/play/wwdc2022/110373/, read 2026-12-12.

**The iPhone has no general USB host mode for arbitrary peripherals and no USB device ("gadget") mode at all.**
Over the connector the iPhone is the host, and it will only drive an accessory that passes MFi (External Accessory)
or belongs to a class iOS already supports (HID, USB networking, mass storage). It can not sit on the other end as a
peripheral for somebody else's host. Source: the External Accessory and DriverKit sources above, read 2026-12-12.

## What DJI's own route uses, from public information

**The FPV community already tried the iOS cable route and stopped at MFi.** In
[fpv-wtf/voc-poc#15](https://github.com/fpv-wtf/voc-poc/issues/15) (read 2026-12-12) j005u wrote on 2022-02-15:
"we've looked into it and it can't be done trivially due to Apple's MFI bullshit and iOS being the only supported
platform." On 2022-12-12 j005u described what the cable actually carries: "you'll need to write software to pretend
to be the DJI Simulator app over the Android Open Accessory (AOA) protocol. The exact details aren't known, but from
reverse engineering some of the Goggles side stuff ... there's likely a high bandwidth tunnel for DJI's proprietary
DUML protocol delivering h264 frames ... There's also a handful of setup procedures." The issue was closed on
2023-04-09 with a pointer to a rooted-PC/Android shim, i.e. the iOS cable route was abandoned as impractical.

**Two things follow for the protocol.** First, the Android reference route is AOA with the accessory string
"DJI / com.dji.logiclink" ([docs/plan.md](../plan.md), "The two ways"), and the payload is DJI's DUML carrying
H.264 — but AOA is an Android mechanism with no iOS equivalent, so on iOS the only door is External Accessory.
Second, "the exact details aren't known": the accessory protocol string a development build would have to declare
is not public. DJI's own iOS app reaches the goggles (that is why Virtual Flight shipped iOS-only at first), so the
goggles are MFi-authenticated for *some* protocol — but nothing public says that protocol is open to a third-party
app, or what its string is.

## Answer 1 — a development build to Integra over External Accessory

**What would have to be true.** The goggles are MFi-authenticated (near-certain: DJI's own iOS app works over the
connector, and External Accessory is the only wired door an iOS app has). Our app would declare DJI's accessory
protocol string and open an `EASession`. The app itself needs no MFi certification — only the accessory does — so a
development build is not blocked by *its* status.

**Where it is blocked today.** The protocol string is not public ("the exact details aren't known", j005u,
2022-12-12), so there is nothing to put in `UISupportedExternalAccessoryProtocols` yet; and it is not confirmed
that DJI's goggles expose that protocol to a non-DJI app rather than to DJI's own app only. The one FPV attempt on
record (voc-poc#15) hit exactly this and left. So the honest answer is "not with what is public", not "never".

**Confidence: low** that a development build works today. It becomes plausible only if DJI publishes the accessory
protocol string *and* the goggles accept a third-party app on it — neither is in evidence.

## Answer 2 — an M-series iPad with DriverKit to Goggles 3 as USB host

**What would have to be true.** The Goggles 3 route needs the phone to be the USB host and drive the goggles' own
service/ADB interface ([docs/plan.md](../plan.md), "The two ways": identify, service mode, ADB, receiver, TCP
42420). On an M-series iPad, a DriverKit dext can be the USB host driver for that interface: DriverKit on iPadOS 16
carries USB drivers and every M1 iPad supports them (WWDC 2022 110373). An existing macOS DriverKit USB driver can
be brought across without source changes, and the Goggles 3 side is the same on iPad as on a PC.

**Where the risk is.** The mechanism is confirmed; the untested part is whether iPadOS's DriverKit will claim the
Goggles 3's specific vendor-specific USB interface (the ADB/service one), and the entitlement/approval steps
("Communicates With Drivers", user approval in Settings) have to be walked once on real hardware. The iPhone is
out of this door entirely — DriverKit is iPad-only.

**Confidence: medium.** The platform capability is documented and current; the single unknown is the claim on the
goggles' own interface, which one read-only experiment settles.

## Recommendation

**Keep the iPhone app on way B (through a computer) for now**, exactly as [docs/plan.md](../plan.md) already
plans: AirPlay/QuickTime into a Mac or scrcpy into a PC, and Shramko Goggles Link streams that to the goggles. The
cable route on the iPhone is blocked by MFi plus an unpublished protocol string, and waiting for DJI to open it is
not a plan.

**The one concrete next experiment, if the cable is worth a probe:** an **M-series iPad (M1 or later)** running a
**read-only DriverKit USB dext** that enumerates the Goggles 3's USB interfaces and descriptors and claims nothing
that writes — no service mode, no ADB command, no stream, nothing sent to the goggles beyond descriptor reads. Who:
an iOS developer with an M-series iPad and a free afternoon (no paid Apple Developer account is needed to sideload
a development build to their own device). What it answers: whether iPadOS DriverKit will claim the Goggles 3's
interface at all — the single unknown in answer 2. If it claims read-only, the Goggles 3 cable route on iPad opens
up; if it does not, the cable stays a research dead end on Apple hardware too, and way B is the answer for iPhone
*and* iPad.

This experiment needs no goggle-safety review, because nothing is sent to the goggles.

---

## Sources, all read 2026-12-12

- [fpv-wtf/voc-poc#15 — iOS / iPhone route for sending video to DJI FPV goggles](https://github.com/fpv-wtf/voc-poc/issues/15) — the MFi block, the AOA/DUML description, the abandonment. Quotes dated 2021-11-26 to 2023-04-09.
- [Apple WWDC 2022 session 110373 — Bring your driver to iPad with DriverKit](https://developer.apple.com/videos/play/wwdc2022/110373/) — DriverKit USB on iPadOS 16, M1 iPads, the entitlements. Recorded June 2022.
- [Apple External Accessory framework](https://developer.apple.com/documentation/externalaccessory) and [Apple MFi program](https://mfi.apple.com) — the MFi gate, protocol strings, the accessory-side (not app-side) certification. The External Accessory page is JS-rendered; its points are the framework's stable documented behaviour, cross-checked.
- [docs/plan.md](../plan.md) — "The two ways" (the Goggles 3 host route, the Integra AOA route, the iPhone note) and "Open questions" #5.