<!-- SEO/GEO keywords: stream Android screen to DJI Goggles 3, mirror iPhone to DJI goggles, play phone games in DJI
     Goggles 3, phone to DJI Goggles Integra, Android app for DJI goggles, iPhone app for DJI goggles, DJI Virtual
     Flight Android, scrcpy to DJI goggles, AirPlay to DJI goggles, open source, prototype, contributors wanted -->

# Shramko Goggles Link Mobile

**▶ The page for the phone apps: https://drony-bydgoszcz.flyreelstudio.eu/en/dji-goggles/phone/**

**Stream your Android or iPhone screen to DJI Goggles 3 or DJI Goggles Integra, for example to play a phone game in
your goggles: open-source phone apps "Shramko Goggles Link for Android" and "Shramko Goggles Link for iPhone". In
development: this repository has a clickable prototype and a first Android test app, and nothing streams yet.** We are
building it in the open with pilots, programmers and people who work with an AI agent: [pick a task](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1).

> **Status:** Android phone to goggles is **in progress**: Shramko Goggles Link 1.8.0 has a `--source phone` option
> for developers only. A first Android **test app** can be built from source ([android/](android/README.md)); there is
> no download. It looks for DJI goggles on the USB cable and records a 10-second test of the phone's screen into a
> file on the phone. It sends nothing to the goggles and does not stream, and we have not tried it on a phone yet.
> iPhone to goggles is **planned**. All goggles and what works on each:
> [Shramko Goggles Link](https://github.com/AndriiShramko/shramko-goggles-link#which-goggles-what-works) and
> [the goggles page](https://drony-bydgoszcz.flyreelstudio.eu/en/dji-goggles/). Test phones are one of the goals of
> [the fund](https://drony-bydgoszcz.flyreelstudio.eu/en/dji-goggles/fund/); a contribution buys no feature, date or
> early access.

> Shramko Goggles Link Mobile is an independent, unofficial open-source project. It is not made, endorsed, sponsored
> or supported by DJI (SZ DJI Technology Co., Ltd.) or any of its affiliates. DJI, DJI Goggles 3, DJI Goggles
> Integra, DJI Goggles 2 and DJI Goggles N3 are trademarks of their owner; they are used here only to say which
> goggles the apps are meant for.

<img src="brand/app-icon.svg" alt="Shramko Goggles Link Mobile icon: a phone with a play screen and a signal line to goggles" width="96" align="right">

Sibling of **[Shramko Goggles Link](https://github.com/AndriiShramko/shramko-goggles-link)**, the program that
already shows a PC or Mac screen in DJI goggles over the USB cable. Same license, same safety rules, same team.

**Talk to us on [Discord](https://discord.gg/rRDyyAXRv5).** Plan: [docs/plan.md](docs/plan.md).
Prototype: [ui/](ui/README.md).

## Questions this answers

- **Can I play an Android game in DJI Goggles 3?** Not with these apps yet: they are a prototype. One way may work
  today without new code: mirror the phone to a computer with [scrcpy](https://github.com/Genymobile/scrcpy) and let
  [Shramko Goggles Link](https://github.com/AndriiShramko/shramko-goggles-link) stream that screen to the goggles.
  We have not tested it ourselves: [try it and tell us](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/2).
- **How do I mirror my iPhone to DJI goggles?** Today only through a computer, and not tested by us: AirPlay the
  iPhone to a Mac (the Mac's own AirPlay Receiver) or to a Windows or Linux PC (an AirPlay receiver such as
  [UxPlay](https://github.com/FDH2/UxPlay)), then Shramko Goggles Link streams the computer screen. Testers wanted:
  [the iPhone test task](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/3).
- **Can I plug my phone straight into the goggles with a USB-C cable?** Not with our apps yet. For Integra and
  Goggles 2, other people's open apps already do it through DJI Virtual Flight (next question). For Goggles 3 the
  phone would have to do what the PC program does (the goggles' service mode and our receiver on the goggles);
  nobody has shown that whole chain on a phone with our safety rules yet. Our order since 2026-12-13: Goggles 3
  first, on an ordinary USB-C to USB-C cable, with Integra alongside, then N3
  ([the route](docs/plan.md#route-to-the-first-android-picture-in-goggles)). First step, no code: which side becomes
  the USB host on that cable ([g3-plain-cable-check](docs/tasks/g3-plain-cable-check.md)).
- **Does a phone work with DJI Goggles Integra?** DJI's own Virtual Flight app streams from a phone into Integra and
  Goggles 2: the goggles act as the USB host and the phone as a USB accessory. Two open Android apps use that route:
  [YMirror](https://github.com/YLabs-FPV/YMirror) (its author reports it stable on Integra) and
  [goggles2-android-bridge](https://github.com/devilcg/goggles2-android-bridge) (Goggles 2). They are not ours and
  not tested by us, and they lack the main project's safety guard (for example a limit on frame size):
  [try them and tell us](docs/tasks/test-integra-phone-apps.md). Our app builds on that route with the guard:
  [the task](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/12).
- **Will there be an iPhone app that connects by cable?** Probably not as a store app: iPhone apps cannot talk to
  arbitrary USB devices (Apple's rules). This is [being researched](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/13);
  the iPhone app starts with the path through a computer.
- **Does it work with DJI Goggles N3?** Not with a phone yet. On a PC, Shramko Goggles Link has N3 as beta since
  1.7.2 (not checked by us, we have no N3). Phone work for N3 waits for the N3 work of the main project. No dates.
- **Is it free, and who makes it?** Free and open source (AGPL-3.0-or-later), started by Andrii Shramko and built by
  everyone who joins. Not made by DJI.

## Two ways from the phone to the goggles

| | How | State |
|---|---|---|
| **A. Cable to the goggles** | The phone talks to the goggles itself over USB-C. Goggles 3: the phone is the USB host, like a PC, and starts our receiver on the goggles. Integra and Goggles 2: the goggles in DJI Virtual Flight are the USB host and the phone is a USB accessory. | Our apps: research and code tasks, nothing streams yet. Integra and Goggles 2: other people's open Android apps exist, not tested by us |
| **B. Through a computer** | The phone's screen is shown on a PC or Mac (Android: scrcpy; iPhone: an AirPlay receiver), and Shramko Goggles Link streams that screen to the goggles. | Maybe possible today with no new code; not tested by us, testers wanted |

## Status per phone and goggles

Nothing here is checked on real goggles yet. "Research" means the route is studied, not built.

| | DJI Goggles 3 | DJI Goggles Integra | DJI Goggles 2 | DJI Goggles N3 |
|---|---|---|---|---|
| Android, cable (A) | first on the route: cable check and code tasks, nothing streams yet | alongside; open apps by others exist, not tested by us | with Integra, experimental | last on the route; read-only look wanted |
| Android, through a computer (B) | not tested by us, testers wanted | not tested by us (Windows program) | experimental | beta on the PC side, not tested by us |
| iPhone, cable (A) | research: Apple's rules may block it | research: Apple's rules may block it | research | not started |
| iPhone, through a computer (B) | not tested by us, testers wanted | not tested by us (Windows program) | experimental | beta on the PC side, not tested by us |
| The apps themselves | prototype UI and a first Android test app built from source, does not stream yet | prototype UI | prototype UI | not started |

Through a computer, the goggles a computer supports are those of [Shramko Goggles Link](https://github.com/AndriiShramko/shramko-goggles-link#which-goggles-what-works):
Windows for Goggles 3 and Integra (Goggles 2 and N3 beta, not checked by us), the Mac beta and the Linux launcher for Goggles 3 only.

## Try the prototype

```
git clone https://github.com/AndriiShramko/shramko-goggles-link-mobile
cd shramko-goggles-link-mobile/ui
python -m http.server 8000
```

Open http://localhost:8000/ in a browser, in the phone view of its developer tools. Six screens in English, Polish,
Ukrainian and Russian: connect (way A or B), stream, our projects, build it with us, help, about. The Start button is
off and every screen says "Prototype: does not stream yet". Details: [ui/README.md](ui/README.md).

The Android test app shows the same screens on a phone. You build it yourself, there is no file to download:
[android/README.md](android/README.md) says how, and what it does and does not do.

## Build it with us

Our aim: **at least 100 people who write code for this project and keep developing it.** You do not need to be a
programmer. Every task has a level, a "done means" list and a ready prompt for your AI agent.

**Door 1: you do not program, but you have an AI agent** (a $20 chat, Claude Code, Codex, Cursor or another).
Pick a task with the level [`level: 20$-chat`](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues?q=is%3Aopen+label%3A%22level%3A+20%24-chat%22)
or [`level: agent-100`](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues?q=is%3Aopen+label%3A%22level%3A+agent-100%22),
copy the section "Give this to your AI agent" into your agent, check the result with the list in the task, and open a
pull request. Testing on your own goggles and phone counts as much as code. Stuck? Ask in the issue or on Discord.

**Door 2: you program** (Kotlin, Swift, USB, H.264, WebView, CI). Read [docs/plan.md](docs/plan.md) (architecture,
entry points, milestones), then take a task with
[`level: agent-200`](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues?q=is%3Aopen+label%3A%22level%3A+agent-200%22)
or [`level: pro`](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues?q=is%3Aopen+label%3A%22level%3A+pro%22).
Code that talks to goggles goes through a separate goggles-safety review.

**Your next step:** open [the umbrella task](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1) or [all tasks by level](docs/tasks/README.md), pick one task, comment "I'm taking it", fork, and open
a pull request with a DCO sign-off (`git commit -s`). How: [CONTRIBUTING.md](CONTRIBUTING.md).

We credit every contributor: in [CONTRIBUTORS.md](CONTRIBUTORS.md) and in the Community tab of the Shramko Goggles
Link program.

## Part of one ecosystem

These apps are one part of a family of open projects for DJI goggles. The same list is in
[ui/ecosystem.json](ui/ecosystem.json), which every app of the family is meant to read; the map of all of them is
[docs/ecosystem.md of the main project](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/docs/ecosystem.md).

- **[Shramko Goggles Link](https://github.com/AndriiShramko/shramko-goggles-link)**: your computer's screen in DJI
  Goggles 3 or Integra over the USB cable (Windows; Mac beta; Linux experimental). [Download page](https://drony-bydgoszcz.flyreelstudio.eu/en/dji-goggles/).
- **[Shramko Analog FPV Link](https://github.com/AndriiShramko/shramko-analog-fpv-link)**: analog 5.8 GHz FPV in DJI
  Goggles 3, software first; alpha, on the bench, not for flying.
- **[ShramkoGSFPV](https://github.com/AndriiShramko/ShramkoGSFPV)**: our free FPV drone simulator in the browser;
  fly it in your goggles. [Play](https://gsfpv.flyreelstudio.eu/en/).
- **[Goggles to a PC or phone](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/docs/goggles-to-device/PLAN.md)**:
  the goggles' picture on a PC or a phone; research ([join #229](https://github.com/AndriiShramko/shramko-goggles-link/issues/229)).
- **[vista-goggles-relay](https://github.com/EklavyaSehraway/vista-goggles-relay)**: a community project by
  EklavyaSehrawat (Vista / Air Unit picture on Goggles 3 through a Mac), experimental.
- **[Discord: Shramko Team FPV Toolbox](https://discord.gg/rRDyyAXRv5)**: one server for all these projects.

## Limits and safety

- The prototype in `ui/` does nothing to goggles or USB devices and collects nothing. It is a web page.
- The Android test app reads the phone's list of USB devices and opens none of them. It records the screen for ten
  seconds, only after you press the button and agree in Android's own dialog. The recording stays on the phone; the
  app shows where the file is and can delete it. On Android 8 and 9 other apps with the storage permission can read
  the recording, and on Android 10 some older apps can too.
- The future cable route to Goggles 3 would do on the goggles what the PC program does: a temporary root through the
  goggles' service mode and our receiver in `/vendor/natartos/`. Read
  [docs/warnings.md](docs/warnings.md) and the main project's
  [warnings](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/docs/warnings.md) before you test.
- Do not use a phone stream in the goggles while you fly a real aircraft: it replaces the drone's picture.
- Protected video (streaming services) usually shows black when mirrored.
- No numbers for delay or picture rate until they are measured on goggles, and no dates.

For agents and security: [AGENTS.md](AGENTS.md), [AGENT_SETUP.md](AGENT_SETUP.md), [llms.txt](llms.txt),
[SECURITY.md](SECURITY.md), [docs/warnings.md](docs/warnings.md).

## License

AGPL-3.0-or-later, the same license as Shramko Goggles Link. Why the same: the phone apps reuse the main project's
receiver, protocol and safety code, and its knowledge moves both ways; one license lets code move between the two
repositories freely, with the authors kept. Code taken from other projects keeps its own license and authors (see
[NOTICE](NOTICE)); for example code from goggles-bridge stays GPL-3.0-only. Cite: [CITATION.cff](CITATION.cff).

## Author & working together

<img src="docs/assets/andrii-shramko.webp" alt="Andrii Shramko" width="120" height="120" align="left">

**Andrii Shramko** — I scan whole cities and buildings as 3D/4D Gaussian splats with drones and 360° cameras, and build tools around them. I started Shramko Goggles Link to fly simulators in my DJI goggles; a phone in the goggles is the next step, and this repository opens that work to everyone.

**Open to interesting people and ready to help teams build ambitious projects** — FPV tools, goggles apps, VR, partnerships, licensing or funding. Get in touch:

- 📅 Book a call: <https://calendar.app.google/Ff729HqGk4RpzPNDA>
- 💼 LinkedIn: <https://www.linkedin.com/in/andrii-shramko/>
- ✉️ Email: zmei116@gmail.com
- 🐙 GitHub: <https://github.com/AndriiShramko>

<br clear="left">
