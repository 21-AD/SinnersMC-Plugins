#!/usr/bin/env bash
set -euo pipefail

branch="${1:?Usage: push-update-commit.sh <branch>}"
for attempt in 1 2 3 4 5; do
  if git push origin "HEAD:refs/heads/${branch}"; then
    exit 0
  fi
  if [[ "$attempt" -lt 5 ]]; then
    git fetch origin "refs/heads/${branch}"
    git rebase FETCH_HEAD
  fi
done

echo "::error::Could not publish the plugin update commit to ${branch} after five attempts." >&2
exit 1
