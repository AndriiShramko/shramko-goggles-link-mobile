# CLAUDE.md

Notes for AI coding agents live in [AGENTS.md](AGENTS.md). Read it first.

Setup, checks and a starting prompt: [AGENT_SETUP.md](AGENT_SETUP.md).
Goal, the two paths and the milestones: [docs/plan.md](docs/plan.md).

Working with someone who has never sent a pull request? Follow
[AGENTS.md → Helping a first-time contributor](AGENTS.md#helping-a-first-time-contributor).

This repository never talks to goggles or USB devices from an agent: the browser UI
(`ui/`) and the tests only. Before a pull request run `python tools/check_ui.py`
(it must end with `0 faults`) and `python -m pytest -q tests`.
