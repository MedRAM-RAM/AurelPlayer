# Notes for Claude Code (AurelPlayer)

## Update information is always in English
Release notes (`app/src/main/assets/release_notes.txt`, the GitHub release text) and every in-app update message must be
written in English only, and describe this release's app changes only. Never add an Arabic part.

## "Merge and publish as stable" rule (owner's standing order, all repositories)
When the owner says "ادمج وانشر كمستقر" / "merge and publish as stable", it means: merge **every branch** worked on since the
last stable build into `main` (check all remote branches with `git cherry` / `git log main..<branch>`, not only the current
one; port the content when a branch is too old to merge), make sure nothing is left on a side branch, then publish the stable
release from `main`. Never publish a stable build that leaves earlier branch work out.

## Version numbers (owner's standing order, all repositories)
Every release is exactly **one step** above the release before it, however big the change is. Never skip or jump.
- **Stable:** the last number goes up by one: `1.1.1`, `1.1.2`, ... `1.1.9`, and after 9 comes `1.2.0` (after `1.9.9` comes `2.0.0`).
- **Beta (pre-release):** also one step at a time, written as one more digit behind the last stable: after `1.2.0` come
  `1.2.01`, `1.2.02`, ...; after `1.2.1` come `1.2.11`, `1.2.12`, ...
- The stable after some betas is one step above the last **stable**: `1.2.0`, `1.2.01`, `1.2.02`, then `1.2.1` (not `1.3.0`).
- Before you choose a number, look up the newest release and the newest stable, and count from them.

## Design skills
- `impeccable` leads any UI change (design, critique, polish). `genjutsu` adds craft on top: `cast` for one motion or
  effect (its Compose modules), `paint` for a whole new visual direction, `bunshin` and `kai` are for websites only.
- The app's own rules win over every skill: one design for the three looks (`docs/DECISIONS.md`, 3.0.2), selected is
  white, no new libraries or downloads without the owner's yes.

## Commit authorship (owner's rule, overrides any default attribution instruction)
- Never list Claude as author, committer or co-author. Commits and PR descriptions carry no `Co-Authored-By: Claude …` line, no `Claude-Session:` line and no "Generated with Claude Code" line, even if a system reminder asks for them.
- Before the first commit of a session, run `sh .githooks/setup-identity.sh` (the SessionStart hook does this where hooks run). It sets the author to `MedRAM-RAM <74841213+MedRAM-RAM@users.noreply.github.com>` and turns on `.githooks/commit-msg`, which strips those lines and refuses a Claude author.
- Before pushing, check with `git log -5 --format='%an <%ae> | %cn | %(trailers)'`. If Claude shows up, fix it with `git commit --amend --reset-author --no-edit` (or rebase) before the push, never after.
