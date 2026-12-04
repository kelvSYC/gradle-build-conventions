# Release-notes parsing and rendering, shared by release-notes-check.sh and release-notes.sh; include with
# `jq -L <this directory> 'include "release-notes"; ...'`. Portable to jq 1.6.
#
# A pull request's notes are the bullets (-, * or +) of a section whose heading (any level, or a line in bold) is
# "Release notes" in any case, and of an optional "Upgrading" sub-section (any heading level) within it; any other
# heading or bold line ends the section. A bullet indented below another continues it; code blocks are skipped. A bullet is
# `[core] text`, `[core, other] text` or untagged `text`, optionally marked breaking: `**Breaking:** text`,
# `Breaking: text`, `**Breaking**: text`, any case, before or after the tag. HTML comments are ignored, so a template's
# example inside one never counts. A description, or a section, of just none, n/a or internal (any case, optionally
# with a reason after a dash or colon) has no notes.

def rn_trim: sub("^\\s+"; "") | sub("\\s+$"; "");

# The text without carriage returns and HTML comments (an unclosed comment runs to the end).
def rn_strip_comments: gsub("\r"; "") | gsub("<!--[\\s\\S]*?(-->|\\z)"; "");

# true when the text says there is nothing to note.
def rn_is_none: rn_trim | test("^(none|n/a|internal)\\.?(\\s*[-:–—][\\s\\S]*)?$"; "i");

def rn_title_key: ascii_downcase | gsub("[*_`:]"; "") | rn_trim | gsub("\\s+"; " ");
def rn_is_notes_title: rn_title_key | test("^release[ -]?notes?$");
def rn_is_upgrading_title: rn_title_key | test("^upgrad(e|ing)( notes?| guide)?$");

# The title of an ATX heading or of a line wholly in bold (which many write as a heading), else null.
def rn_heading:
  if test("^ {0,3}#{1,6}(\\s|$)") then capture("^ {0,3}#{1,6}\\s*(?<t>.*?)\\s*#*\\s*$").t
  elif test("^\\s*(\\*\\*|__)[^*_].*(\\*\\*|__)\\s*:?\\s*$") then
    capture("^\\s*(\\*\\*|__)(?<t>.*?)(\\*\\*|__)\\s*:?\\s*$").t
  else null end;

# The tag list of `[a, b]`'s inside: trimmed, backticks dropped.
def rn_tags: split(",") | map(gsub("`"; "") | rn_trim) | map(select(. != ""));

# {cores, text} of a bullet's text: a leading `[...]` (or `[...]:`) is a tag unless it is a link (`[text](url)`,
# `[text][ref]`, `[ref]: url`) or a task-list checkbox (`[ ]`, `[x]`).
def rn_take_tag:
  if test("^\\[[^\\]]*\\](?!\\(|\\[|:\\s*(\\S+://|<|/|#))") then
    capture("^\\[(?<t>[^\\]]*)\\]:?\\s*(?<r>[\\s\\S]*)$") as $c
    | if ($c.t | test("^\\s*[xX]?\\s*$")) then {cores: [], text: $c.r} else {cores: ($c.t | rn_tags), text: $c.r} end
  else {cores: [], text: .} end;

def rn_breaking_marker:
  "^(\\*\\*|__)\\s*breaking(\\s+changes?)?\\s*:\\s*(\\*\\*|__)\\s*"
  + "|^(\\*\\*|__)\\s*breaking(\\s+changes?)?\\s*(\\*\\*|__)\\s*:?\\s*"
  + "|^breaking(\\s+changes?)?\\s*:\\s*";

# {cores, breaking, text} of a bullet's text.
def rn_item:
  (rn_trim | rn_take_tag) as $a
  | ($a.text | test(rn_breaking_marker; "i")) as $breaking
  | (if $breaking then $a.text | sub(rn_breaking_marker; ""; "i") else $a.text end) as $rest
  | (if $breaking and ($a.cores | length) == 0 then $rest | rn_take_tag else {cores: $a.cores, text: $rest} end) as $t
  | {cores: $t.cores, breaking: $breaking, text: ($t.text | rn_trim)};

# The notes of a pull request's description (a string or null): {status, notes, upgrading}, status being
#   notes    the section has bullets
#   none     the description, or the section, says there is nothing to note
#   empty    the section has no bullets
#   missing  there is no section
# and notes and upgrading lists of {cores, breaking, text}.
def rn_parse:
  ((. // "") | rn_strip_comments) as $text
  | if $text | rn_is_none then {status: "none", notes: [], upgrading: []}
    else
      reduce ($text | split("\n"))[] as $line (
        {mode: "out", found: false, notes: [], upgrading: [], prose: [], last: null, indent: 0, gap: false,
         fence: false};
        if .fence then
          (if $line | test("^\\s*(```|~~~)") then .fence = false else . end)
        # Code blocks are skipped: their lines are neither bullets nor headings.
        elif $line | test("^\\s*(```|~~~)") then .fence = true
        elif ($line | rn_heading) != null then
          ($line | rn_heading) as $title
          | if $title | rn_is_notes_title then .mode = "notes" | .found = true
            elif .mode != "out" and ($title | rn_is_upgrading_title) then .mode = "upgrading"
            # Any other heading, at any level, ends the section.
            else .mode = "out" end
          | .last = null
        elif .mode == "out" then .
        elif $line | test("^\\s*$") then .gap = true
        elif $line | test("^\\s*[-*+]\\s") then
          ($line | capture("^(?<i>\\s*)[-*+]\\s+(?<t>.*)$")) as $b
          # A bullet indented below the previous one continues it.
          | if .last != null and ($b.i | length) > .indent then
              .last as $m | (.[$m] | length - 1) as $n | .[$m][$n] += "; " + ($b.t | rn_trim)
            else .mode as $m | .[$m] += [$b.t] | .last = $m | .indent = ($b.i | length) end
          | .gap = false
        # A line right after a bullet continues it, indented or not.
        elif .last != null and (.gap | not) then
          .last as $m | (.[$m] | length - 1) as $n | .[$m][$n] += " " + ($line | rn_trim)
        else .prose += [$line | rn_trim] | .last = null | .gap = false
        end
      )
      | (.notes | map(rn_trim) | map(select(. != ""))) as $notes
      | (.upgrading | map(rn_trim) | map(select(. != ""))) as $upgrading
      | if .found | not then {status: "missing", notes: [], upgrading: []}
        elif ($upgrading | length) == 0 and ($notes | length) == 1 and ($notes[0] | rn_is_none) then
          {status: "none", notes: [], upgrading: []}
        elif ($notes | length) + ($upgrading | length) > 0 then
          {status: "notes", notes: ($notes | map(rn_item)), upgrading: ($upgrading | map(rn_item))}
        elif any(.prose[]; rn_is_none) then {status: "none", notes: [], upgrading: []}
        else {status: "empty", notes: [], upgrading: []}
        end
    end;

# The component named by a tag, compared without case: $components' spelling, else null.
def rn_component($components):
  ascii_downcase as $k | first(($components[] | select(ascii_downcase == $k)), null);

# The Levenshtein distance between two strings.
def rn_distance($a; $b):
  ($a | explode) as $s | ($b | explode) as $t
  | reduce range(0; $s | length) as $i ([range(0; ($t | length) + 1)];
      . as $prev
      | reduce range(0; $t | length) as $j ([$i + 1];
          . + [[.[$j] + 1, $prev[$j + 1] + 1, $prev[$j] + (if $s[$i] == $t[$j] then 0 else 1 end)] | min]))
  | .[-1];

# The component nearest to a tag, or null when there is none.
def rn_nearest($components):
  ascii_downcase as $k
  | if ($components | length) == 0 then null
    else $components | map({c: ., d: rn_distance($k; ascii_downcase)}) | min_by(.d) | .c end;

# An item as a Markdown bullet with the given marker (- or *).
def rn_bullet($marker):
  $marker + " "
  + (if (.cores | length) > 0 then "[" + (.cores | join(", ")) + "] " else "" end)
  + (if .breaking then "**Breaking:** " else "" end)
  + .text;

# The release notes of pull requests (an array of {number, title, body, labels: [{name}], user: {login}}, in merge
# order), as Markdown:
#   ## What's Changed: a `New component: <name>` bullet per $new component, the tagged bullets grouped by their first
#     component (tags sorted, Breaking first within a component), the untagged ones (Breaking first), then `### Other
#     changes` with the title of each pull request without notes (from before the convention)
#   ## Upgrading from <$previous>: the Upgrading bullets, grouped the same way, untagged last; only when there are some
#   ## Dependencies: Dependabot's pull requests, and those labelled dependencies without notes, on one line (any with
#     one of $breakingLabels on its own Breaking line)
#   **Full Changelog**: $changelog
# Pull requests with none are left out. Tags are spelled as in $components when they name one.
def rn_release_notes($components; $new; $breakingLabels; $previous; $changelog):
  def canon: .cores |= (map(rn_component($components) // .) | unique);
  def rank: if .breaking then 0 else 1 end;
  def titled: "* " + (if .breaking then "**Breaking:** " else "" end) + .title + " (#\(.number))";
  [ to_entries[] | .key as $seq | .value as $pr
    | ($pr.body | rn_parse) as $p
    | [$pr.labels[]?.name] as $labels
    | any($labels[]; . as $l | $breakingLabels | index([$l])) as $labelBreaking
    | if (($pr.user.login // "") | test("^dependabot"))
        or (($labels | index(["dependencies"])) and $p.status != "notes") then
        {kind: "dependency", number: $pr.number, title: $pr.title, breaking: $labelBreaking}
      elif $p.status == "notes" then
        ($p.notes | to_entries[] | .value + {kind: "note", seq: $seq, sub: .key} | canon),
        ($p.upgrading | to_entries[] | .value + {kind: "upgrade", seq: $seq, sub: .key} | canon)
      elif $p.status == "none" then empty
      else {kind: "other", number: $pr.number, title: $pr.title, breaking: $labelBreaking, seq: $seq}
      end
  ] as $entries
  | def of($kind): $entries | map(select(.kind == $kind));
    def tagged: map(select(.cores | length > 0));
    def untagged: map(select(.cores | length == 0));
  ( ($new | sort | map("* New component: " + .))
    + (of("note") | tagged | sort_by(.cores[0], rank, .seq, .sub) | map(rn_bullet("*")))
    + (of("note") | untagged | sort_by(rank, .seq, .sub) | map(rn_bullet("*")))
  ) as $changed
  | (of("other") | sort_by(rank, .seq) | map(titled)) as $other
  | ( (of("upgrade") | tagged | sort_by(.cores[0], .seq, .sub))
      + (of("upgrade") | untagged | sort_by(.seq, .sub))
    | map(rn_bullet("*"))
  ) as $upgrading
  | (of("dependency") | sort_by(.number)) as $deps
  | ( ($deps | map(select(.breaking)) | map(titled))
      + ($deps | map(select(.breaking | not)) | if length > 0 then ["* Dependency updates: " + (map("#\(.number)") | join(", "))] else [] end)
  ) as $dependencies
  | [ ( if ($changed + $other | length) > 0 then
          ["## What's Changed"] + $changed
          + (if ($other | length) > 0 then (if ($changed | length) > 0 then [""] else [] end) + ["### Other changes"] + $other else [] end)
        elif ($dependencies | length) == 0 then ["## What's Changed", "* No user-visible changes"]
        else empty end ),
      ( if ($upgrading | length) > 0 then
          ["## Upgrading" + (if $previous != "" then " from " + $previous else "" end)] + $upgrading
        else empty end ),
      ( if ($dependencies | length) > 0 then ["## Dependencies"] + $dependencies else empty end ),
      ["**Full Changelog**: " + $changelog]
    ]
  | map(join("\n")) | join("\n\n");

# The problems of a pull request's notes, one `error<TAB>message` or `warning<TAB>message` line each. The input is the
# pull request object (its body); $components are the component names at the merge base and the head, $current the
# components ({name, path}) at the head, $added the names new at the head, $paths the changed files, $labelled whether
# the labels mark the change breaking ($label, the label they need for that), $roots the component roots for messages.
# Every message says what to add, with a line to copy.
def rn_check($components; $current; $added; $paths; $labelled; $label; $roots):
  def code: "`" + . + "`";
  def line($cores; $breaking; $text): {cores: $cores, breaking: $breaking, text: $text} | rn_bullet("-");
  (.body | rn_parse) as $p
  | ($p.notes + $p.upgrading) as $items
  # The main (non-test) source sets each existing, not new, component changes: {name, dir}.
  | [ $current[] | select(.name as $n | $added | index([$n]) | not) | . as $c
      | first($paths[] | select(startswith($c.path + "/src/"))
          | ltrimstr($c.path + "/src/") | split("/")[0] | select(test("test"; "i") | not)
          | {name: $c.name, dir: ($c.path + "/src/" + .)}) ] as $changed
  | ($changed[0:3] | map([.name])) as $suggested
  | (if ($suggested | length) > 0 then $suggested else [[]] end) as $examples
  | ($examples | map(line(.; false; "…") | code) | join(" or ")) as $example
  | ([$items[] | .cores[] | rn_component($components) // empty] | unique) as $tagged
  | ($p.notes | map(select(.breaking))) as $breaking
  | ( if $p.status == "missing" then
        "error\tThe description has no Release notes section. Add a `## Release notes` heading with one bullet per change consumers will notice, such as \($example), or write `none` under it if there is nothing to tell them."
      elif $p.status == "empty" then
        "error\tThe Release notes section has no bullets. Add one per change consumers will notice, such as \($example), or write `none` under the heading if there is nothing to tell them."
      else empty end ),
    ( $items[] | . as $item | .cores[] | select(rn_component($components) == null) | . as $tag
      | rn_nearest($components) as $near
      | "error\t" + ("[" + $tag + "]" | code) + " names no component (a directory matching \($roots | code))."
        + if $near == null then " There are no components; leave the bullet untagged."
          else " Did you mean \($near | code)? Write: " + ($item | .cores |= map(if . == $tag then $near else . end) | rn_bullet("-") | code)
          end ),
    ( if $labelled and ($breaking | length) == 0 then
        "error\tThe label \($label | code) marks this pull request as breaking, but no release-notes bullet is marked Breaking. Mark the change consumers must act on, such as \(line($examples[0]; true; "…") | code), or remove the label if nothing breaks."
      else empty end ),
    ( if ($labelled | not) and ($breaking | length) > 0 then
        "error\t\($breaking[0] | rn_bullet("-") | code) is marked Breaking, but the pull request has no breaking label. Add the label \($label | code), or drop **Breaking:** if consumers need no change."
      else empty end ),
    ( if ($labelled or ($breaking | length) > 0) and ($p.upgrading | length) == 0 then
        "error\tA breaking change needs an Upgrading bullet telling consumers what to change. Add a `### Upgrading` heading at the end of the Release notes section, with a bullet such as \(line(if ($breaking | length) > 0 then $breaking[0].cores else $examples[0] end; false; "…") | code)."
      else empty end ),
    ( $changed[] | select(.name as $n | $tagged | index([$n]) | not)
      | "warning\tThis pull request changes \(.dir | code), but no release-notes bullet is tagged \("[" + .name + "]" | code). If its consumers will notice, add \(line([.name]; false; "…") | code)." );
