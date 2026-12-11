## What this changes

Fixes / part of #

## How you checked it

- [ ] `python tools/check_ui.py` ends with `0 faults`
- [ ] `python -m pytest -q tests` (or which checks)
- [ ] On a phone: model, Android or iOS version, what you saw (or "not run on a phone")
- [ ] On goggles: model, firmware, what you saw (or "not run on goggles")

## Agent

Which AI agent and model helped (or "none"):

## Checklist

- [ ] One task, the smallest change; I read the whole diff and can explain every line
- [ ] Nothing writes to `/system` on the goggles; goggles are picked only by their name on the USB bus
- [ ] No secrets, serial numbers, firmware files or binaries from other projects
- [ ] Reused code keeps its license header and is named here (project, license)
- [ ] Commits signed off (`git commit -s`, DCO); license AGPL-3.0-or-later
- [ ] No changes to `AGENTS.md`, `AGENT_SETUP.md`, `llms.txt`, `.github/` (those go in a separate PR)

Where did you find this project? (optional):
