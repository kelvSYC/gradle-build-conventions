#!/usr/bin/env bash
# Usage: release-notes-check.sh <base-ref> <head-ref> <pr.json>
# Checks the release notes of the pull request in <pr.json> (a GitHub pull request object: body, labels, user) whose
# change is from the merge base of the refs to <head-ref>. See release-notes.jq for the convention. Prints an
# ::error:: line per problem and a ::warning:: line per main source set of a component (a directory matching
# COMPONENT_ROOTS, default cores/*) changed without a bullet tagging it. Exits 1 on errors, 2 on bad input; Dependabot's
# pull requests pass.
set -euo pipefail

if [ "$#" -ne 3 ]; then
  echo "usage: $0 <base-ref> <head-ref> <pr.json>" >&2
  exit 2
fi

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=release-lib.sh
. "$here/release-lib.sh"

head="$2" pr="$3"
if ! jq -e 'type == "object"' "$pr" >/dev/null 2>&1; then
  echo "$pr is not a JSON pull request object." >&2
  exit 2
fi
fork="$(git merge-base "$1" "$head")" || exit 2

if jq -e '(.user.login // "") | test("^dependabot")' "$pr" >/dev/null; then
  echo "Dependabot pull request: no release notes needed."
  exit 0
fi

labels=()
while IFS= read -r label; do
  labels+=("$label")
done < <(jq -r '.labels[]?.name' "$pr")
major="$(major_of "$(latest_release_tag)")"
labelled=false
if breaking_labelled "$major" ${labels[@]+"${labels[@]}"}; then labelled=true; fi
label="$(required_label "$major" breaking)"
# A breaking label present (release:major also counts on 0.x) is named rather than the one required.
for l in ${labels[@]+"${labels[@]}"}; do
  if breaking_labelled "$major" "$l"; then label="$l"; break; fi
done

# as_json: stdin lines as a JSON array of strings.
as_json() { jq -R . | jq -s .; }
current="$(components "$head" | jq -R '{name: (split("/") | last), path: .}' | jq -s .)"
before="$(components "$fork" | sed 's|.*/||' | as_json)"
now="$(jq '[.[].name]' <<<"$current")"
paths="$(git diff --name-only --no-renames "$fork" "$head" | as_json)"

problems="$(jq -r -L "$here" \
  --argjson now "$now" --argjson before "$before" --argjson current "$current" --argjson paths "$paths" \
  --argjson labelled "$labelled" --arg label "$label" --arg roots "$(component_roots)" \
  'include "release-notes";
   rn_check($now + $before | unique; $current; $now - $before; $paths; $labelled; $label; $roots)' "$pr" \
  | awk '!seen[$0]++')"

errors=0
while IFS="$(printf '\t')" read -r kind message; do
  [ -n "$kind" ] || continue
  echo "::$kind::$message"
  if [ "$kind" = error ]; then errors=$((errors + 1)); fi
done <<<"$problems"

if [ "$errors" -gt 0 ]; then
  echo "$errors problem(s) with the release notes; the messages above say what to add to the pull request's description."
  exit 1
fi
echo "Release notes OK."
