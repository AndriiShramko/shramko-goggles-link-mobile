# Who is the USB host when an Android phone meets DJI Goggles 3 or Integra?

State: research from public sources only, read-only. Nothing was sent to the goggles. Every fact below names its
source and the date it was read (2026-12-12). What is still unknown is listed at the end; the optional on-goggles
test that can answer part of it is described there too. Part of the task
[AndriiShramko/shramko-goggles-link-mobile#5](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/5).

## Short answer

- **Goggles 3:** the phone has to become the USB host, the same role a PC takes today
  ([docs/plan.md](../plan.md), "The two ways"). With a USB-C to USB-C cable the two ports are both dual-role and
  the winner of the negotiation is not written down in any public source we found; on a Mac a C-to-C cable made the
  goggles the host (observed, reported in docs/plan.md). A USB-A adapter on the phone side is the known way to force
  the phone into the host role.
- **Integra and Goggles 2 (DJI Virtual Flight):** DJI's own setup runs the other way round — the goggles are the USB
  host and the phone is a USB accessory. DJI's advice is an OTG cable plus a data cable; the Integra manual says the
  goggles do not support a computer connection over a USB-C to USB-C cable.

## What the public sources say

1. **Android as a USB host.** "When your Android-powered device is in USB host mode, it acts as the USB host, powers
   the bus, and enumerates connected USB devices. USB host mode is supported in Android 3.1 and higher."
   — Android developers, "Connect to a USB host",
   <https://developer.android.com/develop/connectivity/usb/host>, read 2026-12-12.
   So a phone can be the host and enumerate the goggles, if it takes that role.

2. **Android as a USB accessory.** "When an Android-powered device is in USB accessory mode, the attached Android USB
   accessory acts as the host, provides power to the USB bus, and enumerates connected devices."
   — Android developers, "Connect to a USB accessory",
   <https://developer.android.com/develop/connectivity/usb/accessory>, read 2026-12-12.
   This is the DJI Virtual Flight arrangement: the goggles are the accessory-side host, the phone the peripheral.

3. **USB-C role negotiation is not fixed by the cable.** "Some products, such as some mobile phones, can take either
   role, whichever is opposite that of the connected equipment. Such equipment is said to have Dual-Role-Data (DRD)
   capability." "With USB-C, when two such devices are connected, the roles are first randomly assigned, but a swap
   can be commanded from either end…" "If both devices are only capable of the same role, no damage occurs but no
   link is established; if both devices are capable of both roles, they negotiate to determine which takes which
   role." The host-to-peripheral relationship is decided through the Configuration Channel (CC) in the cable.
   — Wikipedia, "USB-C", <https://en.wikipedia.org/wiki/USB-C>, read 2026-12-12.
   Two dual-role ports (a phone and the goggles) do not get their roles from the cable alone.

4. **OTG hardwires the roles.** In USB On-The-Go the initial role comes from the ID pin: a plug with the ID pin
   grounded makes that side the host (A-device); Host Negotiation Protocol (HNP) can then swap the roles.
   — Wikipedia, "USB On-The-Go", <https://en.wikipedia.org/wiki/USB_On-The-Go>, read 2026-12-12.
   This is why an OTG adapter or a USB-A cable settles the question: the host side is fixed by the connector, not
   negotiated.

5. **DJI's cable advice for DJI Virtual Flight.** "Connect the goggles to your mobile phone by using an OTG cable
   plus a USB data cable, USB-C to USB-C data cable, or USB-C to Lightning data cable. Ensure that the cables used
   are the OTG cable and data cable that included in the combo."
   — DJI support, "Introduction to DJI Virtual Flight",
   <https://support.dji.com/help/content?customId=en-us03400008917&spaceId=34&re=US&lang=en&documentType=artical&paperDocType=paper>,
   read 2026-12-12.

6. **The Integra manual, about its one USB-C port.** "USB-C Port — For charging, connecting headphones, or connecting
   the goggles to a computer. … It is recommended to use the USB-C OTG cable provided and a USB-A to USB-C cable to
   connect the goggles to a mobile device. The goggles do not support computer connection using a USB-C to USB-C
   cable." And: "The goggles only support standard USB-C protocols and MFI-certified Lightning cables."
   — DJI Goggles Integra User Manual (2023), pages 7 and 15,
   <https://dl.djicdn.com/downloads/DJI_Goggles_Integra/20230425/DJI_Goggles_Integra_User_Manual-EN.pdf>,
   read 2026-12-12.

7. **The accessory the phone meets in DJI Virtual Flight.** The DJI Android app registers the accessory identities
   `DJI / com.dji.logiclink` and `DJI / com.dji.link`, opens it with `UsbManager.openAccessory` and sends V2 video
   packets over the accessory (AOA) chain.
   — goggles-bridge, "Mobile protocol and native send chain",
   <https://github.com/Ammaar-Alam/goggles-bridge/blob/main/docs/research/MOBILE_PROTOCOL.md>, read 2026-12-12.
   This is the evidence that on Integra and Goggles 2 the phone works as an accessory, not as a host.

8. **This repository's plan** already describes both routes: Goggles 3 — "the phone is the USB host, as a PC is
   today"; Integra and Goggles 2 — "the goggles are the USB host and the phone is a USB accessory (Android Open
   Accessory, accessory `DJI / com.dji.logiclink`)".
   — [docs/plan.md](../plan.md), "The two ways", read 2026-12-12.

## What is still unknown

- With a plain USB-C to USB-C cable, which role a specific Android phone takes against DJI Goggles 3. The public
  sources above do not describe the goggles' side of the negotiation (their CC behaviour, firmware role preference),
  and the Mac observation in docs/plan.md shows the result can differ per host. Only a test on the real phone and
  goggles can answer it.
- Whether the Goggles 3 ADB asks a new host, such as a phone, for a key approval (docs/plan.md, open question 2).
- Whether a third-party AOA app is accepted by Integra the way DJI's own app is (docs/plan.md, open question 4).

## The optional read-only test

`tools/usb-probe.html` in this repository is a one-page probe for Chrome on Android. It asks the browser to list a
USB device with vendor id `0x2ca3` (the shared id of Goggles 3 and Integra, docs/plan.md) and prints the product
name, vendor and product ids and the interface classes. It never opens the device, never claims an interface and
never transfers anything, and it does not print the serial number.

How to read the result:

- The phone shows the goggles (vendor `0x2ca3`): the phone is the USB host in that cable arrangement. For Goggles 3
  this is the role the cable route needs.
- The phone shows nothing and the request finds no device: either the phone took the peripheral role, or the goggles
  are the host (the DJI Virtual Flight arrangement on Integra and Goggles 2). Both are answers.
- The browser refuses WebUSB altogether: the page must be opened from `https://` or from `localhost`; Chrome on
  Android does not expose WebUSB from `file://` or from a plain `http://` address on a local network.

### I tested it (fill in, no serial numbers)

- Phone model and Android version:
- Cable used (C-to-C / OTG adapter + data cable / other):
- Goggles model and firmware:
- Goggles mode (normal / DJI Virtual Flight):
- What the probe showed (device listed with name and ids, or nothing):
- Date: