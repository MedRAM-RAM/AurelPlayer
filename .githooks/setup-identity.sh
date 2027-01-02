#!/bin/sh
# Runs at session start (see .claude/settings.json). Makes every commit in this
# clone use the owner's identity and turns on the commit-msg check.
NAME="MedRAM-RAM"
EMAIL="74841213+MedRAM-RAM@users.noreply.github.com"
cd "${CLAUDE_PROJECT_DIR:-.}" || exit 0
git config user.name "$NAME"
git config user.email "$EMAIL"
git config core.hooksPath .githooks
# Environment variables win over git config, so set them for later commands too.
if [ -n "$CLAUDE_ENV_FILE" ]; then
  {
    echo "export GIT_AUTHOR_NAME=\"$NAME\""
    echo "export GIT_AUTHOR_EMAIL=\"$EMAIL\""
    echo "export GIT_COMMITTER_NAME=\"$NAME\""
    echo "export GIT_COMMITTER_EMAIL=\"$EMAIL\""
  } >> "$CLAUDE_ENV_FILE"
fi
exit 0
