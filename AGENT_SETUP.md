# AGENT_SETUP.md — set up, check, update, remove

For people and their AI agents. Nothing here touches goggles or USB devices.

## Needs

- Git, Python 3.9 or newer (standard library only), any browser.
- For the future native shells: Android Studio / JDK 17 (Android) or Xcode on a Mac (iPhone). Not needed today.

## Set up

```
git clone https://github.com/AndriiShramko/shramko-goggles-link-mobile
cd shramko-goggles-link-mobile
python tools/check_ui.py
```

The last line must end with `0 faults`.

## Open the prototype

```
cd ui
python -m http.server 8000
```

Open http://localhost:8000/ (phone view of the browser's developer tools, 360-430 px wide). Options: `?lang=pl`,
`?theme=system`, `?audit=1` (layout self-check). Opened straight from disk, the project list stays empty because
browsers block reading JSON from `file://`.

## Checks

```
python tools/check_ui.py            # what CI runs on every pull request
python tools/check_ui.py --selftest # the check still catches planted faults
python -m pip install pytest
python -m pytest -q tests           # deeper checks of the page
```

## Update

```
git pull
```

There are no releases yet; what changed is in `git log`. When the apps are released, the notes go to
`docs/releases/` and a CHANGELOG.

## Remove

Delete the folder. The prototype installs nothing and writes nothing outside it.

## A prompt to start with

Paste this into your coding agent, then add the task you picked:

```
Repository: https://github.com/AndriiShramko/shramko-goggles-link-mobile (fork it to my account first, ask me before
any push or pull request). Read AGENTS.md, CONTRIBUTING.md and docs/plan.md. Do only the task below, the smallest
change, touching only the files it names. Never connect to goggles or USB devices. Run `python tools/check_ui.py`
(must end with 0 faults) and `python -m pytest -q tests`, show me the diff and explain it in plain words, then commit
with `git commit -s`. Task: <paste the issue link and its "Done means" here>
```
