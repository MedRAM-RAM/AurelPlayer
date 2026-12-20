# Notes for Claude Code (AurelPlayer)

## "Merge and publish as stable" rule (owner's standing order, all repositories)
When the owner says "ادمج وانشر كمستقر" / "merge and publish as stable", it means: merge **every branch** worked on since the
last stable build into `main` (check all remote branches with `git cherry` / `git log main..<branch>`, not only the current
one; port the content when a branch is too old to merge), make sure nothing is left on a side branch, then publish the stable
release from `main`. Never publish a stable build that leaves earlier branch work out.
