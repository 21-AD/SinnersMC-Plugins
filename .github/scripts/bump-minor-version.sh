#!/usr/bin/env bash
set -euo pipefail

build_file="${1:?Usage: bump-minor-version.sh <build.gradle.kts>}"
if [[ ! -f "$build_file" ]]; then
  echo "Build file not found: $build_file" >&2
  exit 1
fi

version_count="$(grep -Ec '^version = "[0-9]+\.[0-9]+\.[0-9]+"$' "$build_file" || true)"
if [[ "$version_count" != "1" ]]; then
  echo "Expected exactly one semantic version in $build_file" >&2
  exit 1
fi

current_version="$(sed -nE 's/^version = "([0-9]+)\.([0-9]+)\.([0-9]+)"$/\1.\2.\3/p' "$build_file")"
IFS='.' read -r major minor patch <<< "$current_version"
next_version="${major}.$((10#$minor + 1)).0"

sed -i -E "s/^version = \"[0-9]+\.[0-9]+\.[0-9]+\"$/version = \"${next_version}\"/" "$build_file"
printf '%s\n' "$next_version"
