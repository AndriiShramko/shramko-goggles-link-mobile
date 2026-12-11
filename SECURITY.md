# Security

## Report a problem privately

Use GitHub's private report: the **Security** tab of this repository, then **Report a vulnerability**. If that is not
possible, write to zmei116@gmail.com. Please do not open a public issue for a security problem, and do not post serial
numbers, keys or personal data anywhere.

## What is in scope

- Today: the prototype UI in `ui/` (a web page with no device access and no network requests) and the CI check.
- Later: the Android and iPhone apps, and above all any code that talks to goggles over USB. A fault there can leave
  goggles in a bad state; that is a security problem for us even without an attacker.

## What the apps will be allowed to do on goggles

The same as the main project, Shramko Goggles Link, and nothing more: see its
[SECURITY.md](https://github.com/AndriiShramko/shramko-goggles-link/blob/main/SECURITY.md) (what the program changes on
the goggles and the recovery order) and [docs/warnings.md](docs/warnings.md) here. Code that sends to goggles is
merged only after a separate goggles-safety review.

## Supply chain

No binaries from other projects in this repository. Reused code keeps its license header and is listed in
[NOTICE](NOTICE). CI has read-only permissions and no secrets.
