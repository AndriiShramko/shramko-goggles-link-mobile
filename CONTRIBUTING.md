# Contributing to Shramko Goggles Link Mobile

Thank you for helping. Our aim is at least 100 people who write code for these apps and keep developing them, and
most of them will work with an AI agent. You do not need to be a programmer.

## Start here: pick a level

Every task (issue) has one level label. Start with [the umbrella task](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1), which lists all of them.

| You have | Good tasks | Label |
|---|---|---|
| A $20 chat plan (Claude Pro, ChatGPT Plus, Gemini...) or no AI at all | Tests with your own phone, computer and goggles; translations; research from public sources; guides | [`level: 20$-chat`](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues?q=is%3Aopen+label%3A%22level%3A+20%24-chat%22) |
| A coding agent on a ~$100 plan (Claude Code, Cursor, Codex...) | The prototype UI, accessibility, small checks and tools | [`level: agent-100`](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues?q=is%3Aopen+label%3A%22level%3A+agent-100%22) |
| A coding agent on a top plan | The Android and iPhone app shells, screen capture and encoding, CI builds | [`level: agent-200`](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues?q=is%3Aopen+label%3A%22level%3A+agent-200%22) |
| You know USB, Android, iOS, H.264 or security review yourself | The cable routes to the goggles, protocols, review | [`level: pro`](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues?q=is%3Aopen+label%3A%22level%3A+pro%22) |

## How it works when you do not program

1. Open the task and read "Done means". If it fits you, comment **"I'm taking it"** so nobody does it twice.
2. Copy the block "Give this to your AI agent" into your agent (a chat or a coding agent). It names the repository,
   the files and the check.
3. A coding agent can fork, clone, change the files and run the checks for you. Ask it to explain every step in plain
   words and to ask you before anything that publishes (fork, push, pull request).
4. Check the result yourself with the task's list. Run `python tools/check_ui.py`; it must end with `0 faults`.
5. Open the pull request, fill in the template (including which agent and model helped) and sign off your commits.
6. Stuck? Write in the issue what you tried and what you saw, or ask on [Discord](https://discord.gg/rRDyyAXRv5).
   Questions are welcome; nobody expects you to know Git.

## How to send work (everyone)

- **One task = one pull request**, the smallest change that does what the task asks. No refactoring "while I'm here".
- Fork, then a branch with a short name, then commits signed off with **`git commit -s`** (DCO, below).
- Run the checks before the pull request: `python tools/check_ui.py` (CI runs it on every pull request) and
  `python -m pytest -q tests`.
- Say in the pull request how you checked it: on a phone (model, Android or iOS version), on goggles (model, firmware)
  or "not run on goggles".
- Changes to `AGENTS.md`, `AGENT_SETUP.md`, `llms.txt` or `.github/` go in their own pull request.

## Sign-off (DCO)

By signing off you state that you wrote the change or have the right to send it under this project's license
([Developer Certificate of Origin](https://developercertificate.org/)). `git commit -s` adds the line
`Signed-off-by: Your Name <your e-mail>`; use an e-mail you are fine to make public (GitHub's no-reply address works).

## Safety rules (do not break these)

People's goggles always stay working. These are the rules of the main project, and every phone app keeps them:
[the main project's safety rules](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/CONTRIBUTING.md#safety-rules-do-not-break-these)
and [docs/warnings.md](docs/warnings.md).

- Never write to `/system` on the goggles. Files only in `/vendor/natartos/` and `/data/local/tmp/`, written as a
  temporary file and then moved, with SHA-256 checked before and after.
- Pick the goggles only by their name on the USB bus. Goggles 3 and Integra share one USB ID; never "the first DJI
  device".
- No reboot, `setprop` or `setenforce` on the goggles. No binaries from other projects in this repository.
- Code that sends anything to goggles goes through a separate goggles-safety review before it is merged.
- Never write "works" about goggles before a check on real goggles; write "not tested on goggles".

## License of contributions

Contributions are under AGPL-3.0-or-later, the license of this repository and of the main project. Code you bring
from another project keeps its license and its authors: name the project and its license in the pull request, and
it goes into [NOTICE](NOTICE) and [CONTRIBUTORS.md](CONTRIBUTORS.md).

## Credit

Every contributor is credited in [CONTRIBUTORS.md](CONTRIBUTORS.md) and in the Community tab of the Shramko Goggles
Link program. Testers and translators too.

## Talk

[Discord: Shramko Team FPV Toolbox](https://discord.gg/rRDyyAXRv5), or a comment in the task you work on.
