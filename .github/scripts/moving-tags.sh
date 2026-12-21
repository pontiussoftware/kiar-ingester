#!/usr/bin/env bash
#
# Prints the moving image tags a release may set, one per line (ADR-0021): "X.Y" when it is the highest release of
# X.Y, "X" when it is the highest release of X, and "latest" when it is the highest release overall. A patch for an
# older line therefore never takes over a newer line's tags.
#
# Usage: .github/scripts/moving-tags.sh vX.Y.Z
#
# Releases are the git tags of the form vX.Y.Z in the current repository; the given tag must be one of them.
set -euo pipefail

TAG="${1:?usage: $0 vX.Y.Z}"
if [[ ! "${TAG}" =~ ^v([0-9]+)\.([0-9]+)\.[0-9]+$ ]]; then
  echo "Not a release tag: ${TAG}" >&2
  exit 1
fi
MAJOR="${BASH_REMATCH[1]}"
MINOR="${BASH_REMATCH[2]}"

RELEASES="$(git tag --list 'v*' | grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' | sort -V || true)"
if ! grep -qxF "${TAG}" <<< "${RELEASES}"; then
  echo "Tag ${TAG} does not exist in this repository" >&2
  exit 1
fi

# The highest release among the lines matching the pattern $1 (an extended regular expression).
highest() {
  grep -E "$1" <<< "${RELEASES}" | tail -n 1
}

if [[ "$(highest "^v${MAJOR}\.${MINOR}\.")" == "${TAG}" ]]; then echo "${MAJOR}.${MINOR}"; fi
if [[ "$(highest "^v${MAJOR}\.")" == "${TAG}" ]]; then echo "${MAJOR}"; fi
if [[ "$(highest '.')" == "${TAG}" ]]; then echo "latest"; fi
