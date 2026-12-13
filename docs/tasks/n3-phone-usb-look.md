<!-- title: [Phone] DJI Goggles N3 owners: what does your Android phone see on the cable? (read-only, no programming) | labels: help wanted, test-on-your-goggles, any-ai-plan, research, level: 20$-chat | repo: mobile -->

**Level:** `level: 20$-chat` · **Part of:** [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1),
stage M5.1 of [the route](../plan.md#route-to-the-first-android-picture-in-goggles) · **Needs:** DJI Goggles N3, an
Android phone, a USB-C to USB-C cable, and if you have one a USB-A OTG adapter with a USB-A to USB-C cable.
No programming. Read-only: nothing is sent to the goggles.

## Goal

DJI Goggles N3 is not supported by the phone apps yet, and our research of 2026-12-13
([docs/research/android-to-goggles-2026-12-13.md](../research/android-to-goggles-2026-12-13.md), part "N3") found
one big unknown that only an N3 owner can answer: **when an Android phone is plugged into the N3, which side becomes
the USB host?** With DJI Fly, the N3 is the host and the phone is an accessory (that is how the goggles send their
camera view to the phone). For a phone app that sends a picture into an N3 the way the PC tools do, the phone would
have to be the host. Nobody has looked yet.

## What to do

1. Note the N3 firmware (goggles menu, About) and your phone model and Android version.
2. Plug the phone into the N3 with the USB-C to USB-C cable. Write down what the phone shows: a notification
   ("USB connected", "charging", "open DJI Fly?"), anything in the goggles.
3. If you have an OTG adapter: phone → OTG adapter → USB-A to USB-C cable → N3. Write down the same.
4. Optional, once the read-only probe page of
   [#5](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/5) is merged (`tools/usb-probe.html`):
   open it in Chrome on the phone with the cable in, press its button, and copy what it lists (product name, vendor
   and product id, interface classes). It never opens the device and never shows serial numbers.
5. Report with the ["I tested it" form](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/new?template=tested.yml).
   "Nothing happened" is a result too.

## Done means

- [ ] At least one report per cable way (C-to-C, OTG) with the N3 firmware, phone and Android version.
- [ ] No serial numbers in the report.
- [ ] Optional: a pull request that adds your findings to `docs/research/n3-phone-usb.md` (your AI chat can write it
      from your notes; every fact with the date you saw it).

## Safety

- Do **not** install apps or scripts that "root", "enable ADB" or "unlock" the N3 for this task, and do not run
  the main project's experimental N3 tools for it. This task only looks.
- Do not update or downgrade the goggles' firmware for this task.
- Read the main project's [warnings](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/docs/warnings.md)
  and [safety rules](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/CONTRIBUTING.md#safety-rules-do-not-break-these).

## Give this to your AI agent

```
I have DJI Goggles N3 and an Android phone. Help me do a read-only look for
https://github.com/AndriiShramko/shramko-goggles-link-mobile/blob/main/docs/tasks/n3-phone-usb-look.md
(read it and docs/warnings.md first). Guide me one step at a time and wait for my answer after each: find the
goggles' firmware and my phone's model and Android version, plug the cable in (C-to-C, then with an OTG adapter if I
have one), tell me what to look at on the phone and in the goggles. Never ask me to install root or ADB tools,
change goggles settings or firmware, or send anything to the goggles. Then help me fill in the "I tested it" form
of that repository without any serial numbers.
```

**Take it:** comment "I'm taking it: n3-phone-usb-look" in [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1),
or in this task's own issue once it has one. Several owners can report: each report counts.
