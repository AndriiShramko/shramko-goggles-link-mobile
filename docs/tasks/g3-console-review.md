<!-- title: [Phone] Read-only review of g3-console's Android app against our Goggles 3 safety rules | labels: help wanted, research, code-agent, level: agent-100 | repo: mobile -->

**Level:** `level: agent-100` · **Part of:** [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1),
stage M3.3 of [the route](../plan.md#route-to-the-first-android-picture-in-goggles), input for
[#11](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/11) · **Needs:** a coding agent that can
read Kotlin and Python. **No phone, no goggles; nothing is built or run.**

## Goal

[lingxin14520/g3-console](https://github.com/lingxin14520/g3-console) (AGPL-3.0) has an `android-app/` that, per its
code, does on a phone what our PC program does for DJI Goggles 3: service mode over USB, its own ADB client, starting
a receiver on the goggles, sending the screen. It is the only public phone-side code for Goggles 3 we know of. Before
anyone designs our own chain (#11), we want a written comparison: step by step, what g3-console does, where it breaks
the main project's goggles-safety rules, and what we can learn from it as facts.

## Done means

- [ ] `docs/research/g3-console-review.md`, against a pinned commit (write the full commit id at the top; at the time
      of writing the latest was `47f587141619`): for each of the 13 steps of the PC chain (listed in
      [the research](../research/android-to-goggles-2026-12-13.md), part 3, and in the main project's
      `docs/ARCHITECTURE.md`), what g3-console does, with `file:line` links to that commit, and one of:
      same as ours / different but allowed / **breaks a rule** (which rule, quoted with its link).
- [ ] At least these questions answered from the code: How does it pick the device (bus name or only VID:PID)? Does
      it check the goggles' model before service mode? Which DUML command ids does it send (the research saw a list
      0x60-0x6F where our rules allow exactly one, 0x64)? What does it write on the goggles, where, and does it check
      a hash? Does it call `reboot`, `setprop`, `setenforce`, write to `/system` or remount anything? How does its
      ADB client authenticate? What does it send to the goggles' receiver (the research saw JPEG frames)?
- [ ] A short list "facts we can use" (USB interface and endpoint numbers, packet layouts, ADB-over-USB details), each
      with its `file:line`, and "do not copy" for every rule break.
- [ ] No code copied into this repository. `python tools/check_ui.py` ends with `0 faults`.

## Files to touch

`docs/research/g3-console-review.md` (new). Nothing else.

## Safety

This task only reads code on GitHub. Do **not** build or install g3-console's APK, and do not run anything against
goggles. The rules to compare against: this repository's [AGENTS.md](../../AGENTS.md) ("Goggles safety") and the main
project's [safety rules](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/CONTRIBUTING.md#safety-rules-do-not-break-these)
and [warnings](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/docs/warnings.md).

## Give this to your AI agent

```
Repository: https://github.com/AndriiShramko/shramko-goggles-link-mobile (fork it first, ask me before any push).
Read AGENTS.md ("Goggles safety"), docs/tasks/g3-console-review.md and part 3 of
docs/research/android-to-goggles-2026-12-13.md. In https://github.com/AndriiShramko/shramko-goggles-link read
CONTRIBUTING.md (safety rules) and docs/ARCHITECTURE.md (the Goggles 3 chain).
Then read, without building or running anything, android-app/ of https://github.com/lingxin14520/g3-console at one
pinned commit (write its full id). Write docs/research/g3-console-review.md: a table of the 13 steps of the PC chain
with what g3-console does at each (file:line links to that commit) and a verdict (same / different but allowed /
breaks a rule, with the rule quoted and linked), answers to the questions in the task file, a list of facts we can
use and a list of things not to copy. Copy no code. Run `python tools/check_ui.py` (0 faults). Commit with
`git commit -s`.
```

**Take it:** comment "I'm taking it: g3-console-review" in [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1).
You will be credited in CONTRIBUTORS.md.
