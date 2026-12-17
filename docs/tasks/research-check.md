<!-- title: [Research] Check the 2026-12-13 research: are the sources still right, is there anything newer? | labels: help wanted, research, level: 20$-chat | repo: mobile -->

**Level:** `level: 20$-chat` · **Part of:** [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1),
every stage of [the route](../plan.md#route-to-the-first-android-picture-in-goggles) · **Needs:** a browser and a
chat AI. **No phone, no goggles, no programming.**

## Goal

The route of this project rests on [the research of 2026-12-13](../research/android-to-goggles-2026-12-13.md) and its
data file [android-to-goggles-2026-12-13.json](../research/android-to-goggles-2026-12-13.json): about 40 facts, each
with a source link, the date it was read and a confidence. Facts about young projects go stale in days. We need
people who open the sources and tell us what is wrong, outdated or missing.

## Steps

1. Pick 5 to 10 facts from the JSON (`facts`, each has an `id` such as `A-F1`). Facts with `confidence` "medium" or
   "low" first.
2. Open each `source`. Does the source still say that? Has the project changed (new commits, a release, a new
   license, an archived repository)?
3. Search for anything newer: Android apps or code that send video into DJI Goggles 2, Integra, Goggles 3 or N3 over
   USB; reports of a phone as USB host to Goggles 3 or N3. Good places: GitHub search, the fpv-wtf community, Reddit
   r/fpv and r/dji, YouTube.
4. Report in one comment in [#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1) or, if you
   can, a pull request that edits the JSON: change `read` to the date you checked, correct the claim, add the new
   source. One line per fact: `id`, still true / changed / wrong, link.

## Rules

- Public sources only. Never post serial numbers, keys, or anything from a private chat.
- Say what you saw, not what you think a project can do. "Its README says X" is a fact; "X works" is not, unless
  someone shows it.
- Do not download or run other people's programs for this task; reading is enough.
- No numbers for delay or frame rate in public texts of this project (see [AGENTS.md](../../AGENTS.md)).

## Give this to your AI chat

```
Help me check facts of an open source research file:
https://github.com/AndriiShramko/shramko-goggles-link-mobile/blob/main/docs/research/android-to-goggles-2026-12-13.json
Take the facts with confidence "medium" or "low" first. For each, open its source link with me and tell me whether
the source still says exactly that, quoting at most one short sentence. Then search for anything newer: open source
Android apps or code that send video into DJI Goggles 2, Integra, Goggles 3 or N3 over USB. Give me one line per
fact (id, still true / changed / wrong, link) that I can paste into a GitHub comment. Do not guess: if a page does
not open, say so.
```

**Take it:** just do it; no need to ask. You will be credited in CONTRIBUTORS.md.
