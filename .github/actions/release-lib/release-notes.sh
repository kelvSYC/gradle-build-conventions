#!/usr/bin/env bash
# Usage: release-notes.sh <sha> <previous-tag|""> <version> <prs.json>
# Prints the release notes of <version> (released at <sha>, following <previous-tag>, empty for a first release) as
# Markdown, from the pull requests in <prs.json>: a JSON array of GitHub pull request objects (number, title, body,
# labels, user), in merge order. A component (a directory matching COMPONENT_ROOTS, default cores/*) at <sha> but not
# at <previous-tag> gets a `New component` bullet. GITHUB_REPOSITORY (owner/repo) and GITHUB_SERVER_URL (default
# https://github.com) make the Full Changelog link. See release-notes.jq for the format. Exits 2 on bad input.
set -euo pipefail

if [ "$#" -ne 4 ]; then
  echo "usage: $0 <sha> <previous-tag|\"\"> <version> <prs.json>" >&2
  exit 2
fi

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=release-lib.sh
. "$here/release-lib.sh"

previous="$2" version="$3" prs="$4"
sha="$(git rev-parse --verify --quiet "$1^{commit}")" || { echo "Not a commit: $1" >&2; exit 2; }
if [ -n "$previous" ] && ! git rev-parse --verify --quiet "refs/tags/$previous" >/dev/null; then
  echo "No tag $previous." >&2
  exit 2
fi
if ! jq -e 'type == "array" and all(.[]; type == "object")' "$prs" >/dev/null 2>&1; then
  echo "$prs is not a JSON array of pull request objects." >&2
  exit 2
fi
repo="${GITHUB_REPOSITORY:?GITHUB_REPOSITORY (owner/repo) is required}"
server="${GITHUB_SERVER_URL:-https://github.com}"

# names <ref>: the components' names at <ref>, as a JSON array.
names() {
  components "$1" | sed 's|.*/||' | jq -R . | jq -s 'unique'
}
now="$(names "$sha")"
if [ -n "$previous" ]; then
  before="$(names "$previous")"
  changelog="$server/$repo/compare/$previous...$version"
else
  before='[]'
  changelog="$server/$repo/commits/$version"
fi
major="$(major_of "$previous")"
breaking_labels="$(for label in release:minor release:major; do
  if breaking_labelled "$major" "$label"; then echo "$label"; fi
done | jq -R . | jq -s .)"

jq -r -L "$here" \
  --argjson now "$now" --argjson before "$before" --argjson breaking "$breaking_labels" \
  --arg previous "$previous" --arg changelog "$changelog" \
  'include "release-notes";
   rn_release_notes($now + $before | unique; $now - $before; $breaking; $previous; $changelog)' "$prs"
