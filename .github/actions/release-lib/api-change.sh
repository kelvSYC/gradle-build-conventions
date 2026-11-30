#!/usr/bin/env bash
# Usage: api-change.sh <base-ref> <head-ref>
# Prints none|additive|breaking from the diff of the API dumps (API_DUMPS, default cores/*/api/*.api). Warns on stderr
# when no file at <head-ref> matches the dumps' pathspec.
set -euo pipefail

if [ "$#" -ne 2 ]; then
  echo "usage: $0 <base-ref> <head-ref>" >&2
  exit 2
fi

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=release-lib.sh
. "$here/release-lib.sh"
dumps="$(api_dumps)"

# Captured first so that a failing git diff (bad or unfetched ref) aborts under set -e.
# --no-renames makes a renamed dump a delete plus an add, hence breaking.
diff_output="$(git diff --unified=0 --no-renames "$1" "$2" -- ":(glob)$dumps")"
# A pathspec matching nothing would make every change count as none. (ls-tree takes no :(glob) pathspecs, so the files
# at <head-ref> are listed as a diff from the empty tree.)
empty_tree="$(git hash-object -t tree /dev/null)"
if [ -z "$(git diff --name-only "$empty_tree" "$2" -- ":(glob)$dumps")" ]; then
  echo "::warning::No file at $2 matches the API dump pathspec '$dumps'; every change counts as none." >&2
fi

result=none
in_header=0
while IFS= read -r line; do
  case "$line" in
    'diff --git '*) in_header=1 ;;
    '@@'*) in_header=0 ;;
    *)
      if [ "$in_header" = 0 ]; then
        case "$line" in
          -*) result=breaking; break ;;
          +*) result=additive ;;
          *) ;;
        esac
      fi
      ;;
  esac
done <<EOT
$diff_output
EOT

echo "$result"
