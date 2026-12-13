# Lane: Android signal in DJI goggles (research, route, tasks)

Started 2026-12-13 by the maintainer's agent session for this direction. Goal: an Android phone's picture in DJI
goggles as soon as honestly possible; research of open source on the gaps of the 2026-12-11 research (N3, Goggles 3
from a phone as USB host, anything new); a stage table in `docs/plan.md`; tasks for every level.

Research files of the agents (outside the repo): the session's shared notes folder, `android-research/A-*.md`,
`B-*.md`, `C-*.md`. Result in the repo: `docs/research/android-to-goggles-2026-12-13.json` and
`docs/research/android-to-goggles-2026-12-13.md`.

## Status

- [x] Read: plan, issues #1-#14 and their comments, open PRs #15-#18, rules (caps on new issues)
- [x] Research on the gaps: A (YMirror, Integra, Goggles 2), B (N3), C (Goggles 3 from a phone, ADB host libraries, encoders)
- [x] Research summary and JSON in `docs/research/`
- [x] Route and stage table in `docs/plan.md`; README "Two ways" and status table in step; AGENTS.md map rows
- [x] Task files in `docs/tasks/` (9 tasks and the index `README.md`)
- [x] Checks: `check_ui` 0 faults, pytest 8 passed; precheck; commit and push (this commit)
- [x] Existing issues rewritten (#1, #5, #9, #10, #11, #12; new titles for #11 and #12); `@` mentions removed from #1
- [x] Reply to YMirror's author in #1: posted on the maintainer's word of 2026-12-13 evening (one comment over the
      day's comment cap, which the maintainer raised for it)
- [x] Vault note (Russian) and the report to the maintainer
- [ ] Not in this lane: the lab run of YMirror on the maintainer's Integra (stage M2.1, needs the goggles lock and
      the maintainer); opening issues for the task files when the cap allows

- [x] Second pass, 2026-12-13 evening: the maintainer put Goggles 3 first, on an ordinary USB-C to USB-C cable.
      Research D (shared notes `android-research/D-goggles3-plain-cable.md`, facts D-F1 to D-F8 in the JSON);
      plan, README, task index reordered; new task files g3-plain-cable-check (M3.0), g3-duml-kotlin (M3.2),
      g3-usb-handshake (M3.3); #11 body points to them
- [ ] M3.0 lab run on the maintainer's Goggles 3 and Android phone (by hand, read-only; the maintainer)
- [ ] Next day, within the caps: #1 body (order), #5 body (link to g3-plain-cable-check); issues for the three new
      task files when the weekly cap on new issues allows

## Decisions

- 2026-12-13 evening, the maintainer: Goggles 3 first, ordinary cables only (no OTG adapter); tasks go to agents,
  the maintainers review, build the app and check it on their hardware.

- New issues: none from this session. The caps on new issues for both accounts (5 a day, 15 a week) are used up
  this week; missing tasks are written as files in `docs/tasks/` and listed in the umbrella task #1; anyone can take
  one by a comment in #1. The maintainer turns them into issues when the cap allows.

## Cost notes

- Most turns went to reading the 14 issue bodies and the main project's guard; three research agents in parallel
  kept the lead's context small. Cheaper next time: a script that dumps issue bodies to files once.
