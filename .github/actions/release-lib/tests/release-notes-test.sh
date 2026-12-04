#!/usr/bin/env bash
# Tests for release-notes.jq's parser and for release-notes.sh, with PR bodies from fixtures/release-notes. Portable to
# bash 3.2.
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
lib="$here/.."
script="$lib/release-notes.sh"
fixtures="$here/fixtures/release-notes"
failures=0
assert_eq() {
  if [ "$1" = "$2" ]; then
    echo "ok   $3"
  else
    printf 'FAIL %s:\n--- expected\n%s\n--- got\n%s\n' "$3" "$1" "$2"
    failures=$((failures + 1))
  fi
}
# parse <fixture>: the parse of the fixture's body, as compact JSON.
parse() {
  jq -c -R -s -L "$lib" 'include "release-notes"; rn_parse' "$fixtures/$1"
}
# items <fixture> <notes|upgrading>: one `cores|breaking|text` line per item.
items() {
  parse "$1" | jq -r --arg k "$2" '.[$k][] | "\(.cores | join(","))|\(.breaking)|\(.text)"'
}
status() { parse "$1" | jq -r .status; }
# expect <<EOF: sets $expected from stdin (a heredoc inside $(...) breaks bash 3.2 on an apostrophe).
expect() { expected="$(cat)"; }

# The parser.
assert_eq notes "$(status tagged.md)" "tagged: status"
assert_eq "git-core|false|\`GitExport\` no longer extracts the archive before it has been downloaded
|false|Corrected configuration-cache guidance in the README" "$(items tagged.md notes)" \
  "tagged: the comment's example and other sections are ignored; a wrapped bullet is joined"
assert_eq "pkl-extensions|true|evaluation is confined to the module's directory
pkl-extensions|false|New \`allowedSchemes\` property" "$(items breaking.md notes)" "breaking: notes"
assert_eq "pkl-extensions|false|A module that imports over the network needs \`allowedSchemes\`" \
  "$(items breaking.md upgrading)" "breaking: an Upgrading sub-heading at a deeper level"
assert_eq "git-core|true|plain marker
git-core|true|bold marker with the colon outside
pkl-extensions|true|marker before the tag
pkl-extensions|true|underscore marker
|true|untagged marker
git-core|false|Breaking up large archives is faster" "$(items breaking-variants.md notes)" \
  "breaking variants (a level-1 heading with a colon; 'Breaking up' is no marker)"
assert_eq "git-core|false|Rename the task" "$(items breaking-variants.md upgrading)" "a bold Upgrading line"
assert_eq "git-core|false|Added \`foo()\`; takes a Duration; throws on negative values
|false|[ref]: https://example.invalid is a link definition, not a tag
pkl-extensions|false|A second section is read too" "$(items structure.md notes)" \
  "a bold section, [core]: tags, sub-bullets joined to their parent, a link definition"
assert_eq "git-core|false|Rename \`foo\` to \`bar\`:
git-core|false|Recompile" "$(items structure.md upgrading)" \
  "a fenced block is skipped; any other heading or bold line ends the section"
assert_eq none "$(status none.md)" "a body of none with a reason"
assert_eq none "$(status none-section.md)" "a section of N/A with a reason"
assert_eq none "$(status none-bullet.md)" "a section of one internal bullet"
assert_eq empty "$(status template-only.md)" "a section with only the template's comment (an unclosed comment too)"
assert_eq missing "$(status legacy.md)" "no section"
assert_eq "pkl-extensions,git-core|false|Shared retry policy for network access
dotenv-extensions|false|\`dotenvFile\` resolves relative paths against the project directory
|false|[Link text](https://example.invalid) is not a tag" "$(items multi-core.md notes)" \
  "several cores in one tag, a backticked tag, a leading link"
assert_eq "none,none,none,missing" \
  "$(for b in 'NONE' 'n/a — docs only' 'Internal: refactoring' 'None of the above'; do
       printf '%s' "$b" | jq -r -R -s -L "$lib" 'include "release-notes"; rn_parse | .status'
     done | paste -s -d , -)" "none, n/a and internal in any case; 'None of the above' is not none"
assert_eq missing "$(jq -n -r -L "$lib" 'include "release-notes"; null | rn_parse | .status')" "a null body"

# The assembler, in a repository where v0.2.0 has git-core and pkl-extensions and the release adds jdbc.
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
cd "$tmp"
git init -q .
g() { git -c user.name=t -c user.email=t@example.invalid "$@"; }
for c in git-core pkl-extensions dotenv-extensions; do mkdir -p "cores/$c/src/main"; echo x > "cores/$c/src/main/A.kt"; done
mkdir -p docs/notacomponent && echo x > docs/notacomponent/x
g add -A && g commit -q -m base && g tag -a v0.2.0 -m v0.2.0
mkdir -p cores/jdbc/src/main && echo x > cores/jdbc/src/main/A.kt
g add -A && g commit -q -m jdbc
sha="$(git rev-parse HEAD)"

# pr <number> <login> <fixture|title:...> [label...]: one PR object.
pr() {
  local number="$1" login="$2" source="$3" title="PR $1" body=""
  shift 3
  case "$source" in
    title:*) title="${source#title:}" ;;
    *) body="$(cat "$fixtures/$source")" ;;
  esac
  jq -n --argjson n "$number" --arg login "$login" --arg title "$title" --arg body "$body" \
    '{number: $n, title: $title, body: (if $body == "" then null else $body end), user: {login: $login},
      labels: ($ARGS.positional | map({name: .}))}' --args "$@"
}
{
  pr 821 kelvSYC tagged.md
  pr 822 'dependabot[bot]' "title:Bump jackson from 2.20 to 2.21" dependencies
  pr 823 kelvSYC breaking.md release:minor
  pr 824 kelvSYC none.md
  pr 825 'dependabot[bot]' "title:Bump pkl from 0.29 to 0.30" dependencies release:minor
  pr 826 kelvSYC multi-core.md
  pr 827 kelvSYC "title:Speed up the build" release:minor
  pr 828 kelvSYC "title:Document the canary"
  pr 829 kelvSYC "title:Bump kotlin-tools by hand" dependencies
  pr 830 kelvSYC template-only.md
  pr 831 'dependabot[bot]' "title:Bump guava" dependencies
} | jq -s . > "$tmp/prs.json"

expect <<'EOF'
## What's Changed
* New component: jdbc
* [dotenv-extensions] `dotenvFile` resolves relative paths against the project directory
* [git-core] `GitExport` no longer extracts the archive before it has been downloaded
* [git-core, pkl-extensions] Shared retry policy for network access
* [pkl-extensions] **Breaking:** evaluation is confined to the module's directory
* [pkl-extensions] New `allowedSchemes` property
* Corrected configuration-cache guidance in the README
* [Link text](https://example.invalid) is not a tag

### Other changes
* **Breaking:** Speed up the build (#827)
* Document the canary (#828)
* PR 830 (#830)

## Upgrading from v0.2.0
* [pkl-extensions] A module that imports over the network needs `allowedSchemes`

## Dependencies
* **Breaking:** Bump pkl from 0.29 to 0.30 (#825)
* Dependency updates: #822, #829, #831

**Full Changelog**: https://github.com/owner/repo/compare/v0.2.0...v0.3.0
EOF
out="$(GITHUB_REPOSITORY=owner/repo "$script" "$sha" v0.2.0 v0.3.0 "$tmp/prs.json")"
assert_eq "$expected" "$out" "assembled notes: order, groups, legacy fallback, dependencies, new component"

# From 1.0, release:minor is not breaking; a server URL other than github.com is honoured.
g tag -a v1.0.0 -m v1.0.0 HEAD~1 2>/dev/null
jq '[.[] | select(.number == 827 or .number == 825)]' "$tmp/prs.json" > "$tmp/one.json"
expect <<'EOF'
## What's Changed
* New component: jdbc

### Other changes
* Speed up the build (#827)

## Dependencies
* Dependency updates: #825

**Full Changelog**: https://ghe.example/owner/repo/compare/v1.0.0...v1.1.0
EOF
out="$(GITHUB_SERVER_URL=https://ghe.example GITHUB_REPOSITORY=owner/repo "$script" "$sha" v1.0.0 v1.1.0 "$tmp/one.json")"
assert_eq "$expected" "$out" "1.x: release:minor is no breaking label"
git tag -d v1.0.0 >/dev/null

# No previous tag: every component is new, and the changelog links the release's commits.
expect <<'EOF'
## What's Changed
* New component: dotenv-extensions
* New component: git-core
* New component: jdbc
* New component: pkl-extensions

**Full Changelog**: https://github.com/owner/repo/commits/v0.1.0
EOF
echo '[]' > "$tmp/none.json"
out="$(GITHUB_REPOSITORY=owner/repo "$script" "$sha" "" v0.1.0 "$tmp/none.json")"
assert_eq "$expected" "$out" "first release"

# Nothing to tell: only none PRs.
jq '[.[] | select(.number == 824)]' "$tmp/prs.json" > "$tmp/quiet.json"
out="$(GITHUB_REPOSITORY=owner/repo "$script" "$sha~1" v0.2.0 v0.2.1 "$tmp/quiet.json")"
assert_eq "## What's Changed
* No user-visible changes

**Full Changelog**: https://github.com/owner/repo/compare/v0.2.0...v0.2.1" "$out" "only none PRs"

# Other component roots, from COMPONENT_ROOTS.
mkdir -p plugins/alpha && echo x > plugins/alpha/x
g add -A && g commit -q -m alpha
out="$(COMPONENT_ROOTS='cores/* plugins/*' GITHUB_REPOSITORY=owner/repo "$script" HEAD v0.2.0 v0.3.0 "$tmp/none.json")"
assert_eq "## What's Changed
* New component: alpha
* New component: jdbc

**Full Changelog**: https://github.com/owner/repo/compare/v0.2.0...v0.3.0" "$out" "COMPONENT_ROOTS"

# Bad input.
rc=0; "$script" HEAD v0.2.0 >/dev/null 2>&1 || rc=$?
assert_eq 2 "$rc" "missing arguments"
rc=0; echo '{}' > "$tmp/bad.json"; GITHUB_REPOSITORY=owner/repo "$script" HEAD v0.2.0 v0.3.0 "$tmp/bad.json" >/dev/null 2>&1 || rc=$?
assert_eq 2 "$rc" "PRs that are not a JSON array"
rc=0; GITHUB_REPOSITORY=owner/repo "$script" HEAD v9.9.9 v0.3.0 "$tmp/none.json" >/dev/null 2>&1 || rc=$?
assert_eq 2 "$rc" "an unknown previous tag"

if [ "$failures" -ne 0 ]; then echo "$failures failure(s)"; exit 1; fi
echo "all passed"
