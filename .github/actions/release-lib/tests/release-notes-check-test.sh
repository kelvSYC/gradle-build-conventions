#!/usr/bin/env bash
# Tests for release-notes-check.sh, with PR bodies from fixtures/release-notes. Portable to bash 3.2.
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
script="$here/../release-notes-check.sh"
fixtures="$here/fixtures/release-notes"
failures=0
assert_eq() {
  if [ "$1" = "$2" ]; then echo "ok   $3"; else echo "FAIL $3: expected '$1', got '$2'"; failures=$((failures + 1)); fi
}
contains() {
  case "$out" in *"$1"*) echo "ok   $2" ;; *) echo "FAIL $2: '$1' not in: $out"; failures=$((failures + 1)) ;; esac
}
lacks() {
  case "$out" in *"$1"*) echo "FAIL $2: '$1' in: $out"; failures=$((failures + 1)) ;; *) echo "ok   $2" ;; esac
}
count() { printf '%s\n' "$out" | grep -c "^::$1::" || true; }

tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

# pr_json <fixture|-> <login> [label...]: writes the PR object to $tmp/pr.json (- for a null body).
pr_json() {
  local source="$1" login="$2" body=""
  shift 2
  [ "$source" = - ] || body="$(cat "$fixtures/$source")"
  jq -n --arg login "$login" --arg body "$body" \
    '{body: (if $body == "" then null else $body end), user: {login: $login},
      labels: ($ARGS.positional | map({name: .}))}' --args "$@" > "$tmp/pr.json"
}
# run <expected exit code> <description> <head> <fixture|-> [label...]: checks the PR from $base to <head>.
run() {
  local want="$1" desc="$2" head="$3" source="$4" rc=0
  shift 4
  pr_json "$source" kelvSYC "$@"
  out="$("$script" "$base" "$head" "$tmp/pr.json" 2>&1)" || rc=$?
  assert_eq "$want" "$rc" "$desc (exit code)"
}

mkdir "$tmp/repo"
cd "$tmp/repo"
git init -q .
g() { git -c user.name=t -c user.email=t@example.invalid "$@"; }
commit() { g add -A; g commit -q -m "$1"; git rev-parse HEAD; }
for c in git-core pkl-extensions dotenv-extensions old-core; do
  mkdir -p "cores/$c/src/main" "cores/$c/src/test"
  echo x > "cores/$c/src/main/A.kt"
  echo x > "cores/$c/src/test/T.kt"
done
base="$(commit base)"

# A change to git-core's main sources and to pkl-extensions' tests only.
echo y > cores/git-core/src/main/A.kt
echo y > cores/pkl-extensions/src/test/T.kt
change="$(commit change)"

run 0 "tagged notes" "$change" tagged.md
assert_eq 0 "$(count warning)" "tagged notes: no warning"
pr_json - 'dependabot[bot]'
rc=0; out="$("$script" "$base" "$change" "$tmp/pr.json" 2>&1)" || rc=$?
assert_eq 0 "$rc" "Dependabot without notes (exit code)"
contains "Dependabot" "Dependabot exemption is reported"

# Missing or empty notes.
run 1 "no section" "$change" legacy.md
contains "::error::" "no section is an error"
contains '`## Release notes`' "no section: names the heading to add"
contains '`- [git-core] …`' "no section: suggests a line for the changed component"
contains '`none`' "no section: mentions none"
run 1 "a null body" "$change" -
run 1 "only the template's comment" "$change" template-only.md
contains "no bullets" "empty section reason"
contains '`- [git-core] …`' "empty section: suggests a line"
run 0 "none" "$change" none.md
contains "::warning::" "none with a changed component warns"
contains '`- [git-core] …`' "the warning suggests a line"
run 0 "N/A section" "$change" none-section.md

# A tag naming no component.
run 1 "typo" "$change" typo.md
contains '`[gti-core]`' "typo: names the tag"
contains '`git-core`' "typo: suggests the nearest component"
contains '`- [git-core] Faster exports`' "typo: gives the corrected line"
assert_eq 1 "$(count error)" "typo: one error"
contains "::warning::" "typo: git-core is changed but untagged"

# Breaking: label and bullet must agree, and an Upgrading bullet is needed.
run 0 "breaking with label and Upgrading" "$change" breaking.md release:minor
contains "::warning::" "git-core changed but only pkl-extensions is tagged"
lacks "[pkl-extensions] …" "a component with only test changes is not suggested"
run 0 "release:major counts as breaking on 0.x" "$change" breaking.md release:major
run 1 "Breaking bullet without a label" "$change" breaking.md
contains 'label `release:minor`' "names the label to add"
contains 'evaluation is confined' "names the Breaking bullet"
run 1 "label without a Breaking bullet" "$change" tagged.md release:minor
contains '`- [git-core] **Breaking:** …`' "suggests a Breaking line for the changed component"
contains "Upgrading" "a breaking label also needs an Upgrading bullet"
assert_eq 2 "$(count error)" "label without Breaking or Upgrading: two errors"
run 1 "none with a breaking label" "$change" none.md release:minor
contains "**Breaking:**" "none with a breaking label asks for a Breaking bullet"
cat > "$tmp/no-upgrade.md" <<'EOF'
## Release notes
- [git-core] **Breaking:** `GitExport` is gone
EOF
fixtures_saved="$fixtures"
fixtures="$tmp"
run 1 "Breaking without Upgrading" "$change" no-upgrade.md release:minor
contains '`### Upgrading`' "names the heading to add"
contains '`- [git-core] …`' "suggests an Upgrading line for the broken component"
assert_eq 1 "$(count error)" "Breaking without Upgrading: one error"
fixtures="$fixtures_saved"
run 0 "breaking variants, with the label" "$change" breaking-variants.md release:minor

# Multiple cores and a backticked tag; dotenv-extensions is known though unchanged.
run 0 "multi-core tags" "$change" multi-core.md
assert_eq 0 "$(count warning)" "multi-core: git-core is tagged"

# From 1.0: release:minor is not a breaking label.
g tag v1.0.0 "$base"
run 1 "1.x: Breaking bullet with release:minor" "$change" breaking.md release:minor
contains 'label `release:major`' "1.x names release:major"
run 0 "1.x: Breaking bullet with release:major" "$change" breaking.md release:major
run 0 "1.x: release:minor without a Breaking bullet" "$change" tagged.md release:minor
git tag -d v1.0.0 >/dev/null

# A deleted component can still be tagged; a new one needs no bullet.
git reset -q --hard "$change"
git rm -q -r cores/old-core
mkdir -p cores/jdbc/src/main && echo x > cores/jdbc/src/main/A.kt
reshaped="$(commit reshape)"
cat > "$tmp/reshape.md" <<'EOF'
## Release notes
- [old-core] **Breaking:** removed; use git-core
- [git-core] faster
### Upgrading
- [old-core] Depend on git-core instead
EOF
fixtures="$tmp"
run 0 "deleted and new components" "$reshaped" reshape.md release:minor
assert_eq 0 "$(count warning)" "no warning for a new component"
fixtures="$fixtures_saved"

# Other component roots, from COMPONENT_ROOTS.
mkdir -p plugins/alpha/src/main && echo x > plugins/alpha/src/main/A.kt
alpha="$(commit alpha)"
cat > "$tmp/alpha.md" <<'EOF'
## Release notes
- [alpha] New plugin
EOF
fixtures="$tmp"
pr_json alpha.md kelvSYC
rc=0; out="$(COMPONENT_ROOTS='cores/* plugins/*' "$script" "$base" "$alpha" "$tmp/pr.json" 2>&1)" || rc=$?
assert_eq 0 "$rc" "COMPONENT_ROOTS: a component in another root (exit code)"
run 1 "default roots: alpha is no component" "$alpha" alpha.md
fixtures="$fixtures_saved"

# Bad input.
rc=0; "$script" "$base" >/dev/null 2>&1 || rc=$?
assert_eq 2 "$rc" "missing arguments"
echo '[]' > "$tmp/bad.json"
rc=0; "$script" "$base" "$change" "$tmp/bad.json" >/dev/null 2>&1 || rc=$?
assert_eq 2 "$rc" "a PR that is not an object"
pr_json tagged.md kelvSYC
rc=0; "$script" nonexistent "$change" "$tmp/pr.json" >/dev/null 2>&1 || rc=$?
assert_eq 2 "$rc" "a bad ref"

if [ "$failures" -ne 0 ]; then echo "$failures failure(s)"; exit 1; fi
echo "all passed"
