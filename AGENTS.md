# Agent Guidance

Shared Gradle build conventions, published to GitHub Packages under group `com.kelvsyc.internal`.

This file is the agent guidance for this repository and is written to be model-neutral; `CLAUDE.md` only imports it. Keep tool- or vendor-specific instructions out of it.

## Modules

- `catalog` — publishes the shared version catalog, defined in `gradle/libs.versions.toml`: Gradle's standard location, which Dependabot requires to open update PRs, and which Gradle also registers as this build's own `libs`
- `platform` — platform BOM
- `settings-plugin` — settings plugin wiring repositories, the shared catalog (plus the platform as `libs.conventions.platform`; consumers declare the dependency themselves), the default group and versionless plugin requests into consumer builds; plugin IDs `com.kelvsyc.internal.settings` and `com.kelvsyc.internal.semver`. Only versionless requests in exactly the `com.kelvsyc.internal` namespace get the shared version: consumers' own plugins in longer namespaces (e.g. `com.kelvsyc.internal.kotlin-tools.*`) must resolve as the consumer declares them.
- `publishing-plugin` — GitHub Packages publishing convention; plugin ID `com.kelvsyc.internal.github-publishing`. `check` depends on `verifyPomDependencyVersions`, which parses the generated POMs (`GenerateMavenPom` tasks, after the internal-platform stripping) and fails on versionless dependencies; it must not depend on `GenerateModuleMetadata`, which builds every publication artifact (module metadata lists their sizes and checksums), pulling documentation jars into `check`. `RequireDependencyVersions` stays a `doLast` of module metadata generation, guarding `publish` and anything only module metadata expresses. `github-publishing` applies `com.kelvsyc.internal.publishing-metadata` (`PublishingMetadataPlugin`), which is destination-neutral, so a future destination plugin applies it the same way: it writes name, description, url, scm, developers and licenses into every `MavenPublication` (consumer guidance below). Unit tests (`test`) cover the license table and expression parser (`Licenses`).
- `kotlin-plugin` — Kotlin convention plugins: `com.kelvsyc.internal.kotlin-multiplatform-base`, `-library`, `-jvm`, `-js` and `-native` (the build host's native target only: each host publishes just its own), and `com.kelvsyc.internal.kotlin-jvm-library`, with the `kelvsycKotlin` extension holding the shared compatibility floors (language/API version, `coreLibrariesVersion`, JVM release, JDK toolchain, Node.js version). The compiler Kotlin version (the catalog's `kotlin`) and this build's version are generated into the plugin jar at build time, so the plugins read nothing from a consumer's catalog: the Kotlin Gradle plugin dependency is pinned to the catalog's `kotlin`, and the versionless Kotest coordinates the plugins add are versioned by the shared platform they also add. Every consumer's build script classpath carries this module's dependencies (Kotlin Gradle plugin, KSP, the Kotest Gradle plugin, the Dependency Analysis plugin), and the plugins fail a build where any `org.jetbrains.kotlin` artifact there differs from the Kotlin Gradle plugin version, so a dependency bump that raises one breaks every consumer; the functional tests apply the plugins and catch it first. `kotlin-multiplatform-library` and `kotlin-jvm-library` honour the public API validation and dependency license check switches (below).
- `kotlin-common` — no plugins: the helpers `kotlin-plugin` and `kotlin-gradle-plugin-conventions` share (the Dependency Analysis rules, the Kotlin toolchain checks, the public API validation switch, the dependency license check, and `KotlinConventions`, the conventions version and compiler Kotlin generated into its jar), so that neither convention artifact puts the other's dependencies on consumers' build script classpaths. Its `implementation` dependency on Cash App's licensee (`app.cash.licensee`) is therefore on every consumer's build script classpath, switch on or off. licensee brings `plexus-utils` 3.6.0 (CVE-2025-67030) through Maven's model builder, so `kotlin-common` constrains it to the catalog's patched `plexus-utils` (3.x: Maven 3.9 needs it, and Dependabot ignores its majors); check whether a licensee upgrade still resolves a vulnerable version before dropping the constraint. It applies `embedded-kotlin` rather than `kotlin-dsl`, which would bring `java-gradle-plugin` and warn about the missing plugin descriptors.
- `kotlin-gradle-plugin-conventions` — Gradle-plugin convention plugins for code that runs inside Gradle (gradle-tools' cores): `com.kelvsyc.internal.kotlin-gradle-library` (`java-library` and Kotlin JVM) and `com.kelvsyc.internal.kotlin-gradle-plugin` (`kotlin-dsl`, which brings `java-gradle-plugin`), with the `kelvsycGradle` extension exposing the read-only `tier` (`GradleTier`, from the `com.kelvsyc.gradle.minimumGradle` Gradle property of the build, read when the plugin is applied). The tier selects the `gradle-public-api` version and the Kotlin standard library and language version `main` compiles against, and the `org.gradle.plugin.api-version` attributes; `verifyGradleLinkage` checks `main` and its runtime classpath against the tier's Gradle. The tier table lives in `GradleTier`, so adding or dropping a tier is a release here. The `kotlin-dsl` plugin dependency is at the version the Gradle building this repository expects (`expectedKotlinDslPluginsVersion`, which follows the catalog's `gradle`), and `jspecify` is generated into the jar from the catalog. Both plugins honour the public API validation and dependency license check switches (below); the license check ignores what Gradle supplies at run time (the Kotlin standard library, `kotlin-reflect`, the Gradle API). Lambdas passed as a Gradle `Action` take its argument as receiver (Kotlin's sam-with-receiver compiler plugin for `org.gradle.api.HasImplicitReceiver`, every compilation): always in the plugin kind, where `kotlin-dsl` configures it, and by default in the library kind, which a switch turns off (below); the library kind applies `org.jetbrains.kotlin.plugin.sam.with.receiver` from `kotlin-sam-with-receiver`, a dependency at the catalog's `kotlin`. Its functional tests run their fixtures on a JDK 21 Gradle daemon (`org.gradle.java.home`), as gradle-tools does.
- `dokka-plugin` — Dokka convention plugin, `com.kelvsyc.internal.dokka`: HTML documentation built by `assemble`, JDK and Kotlin standard library links, source links derived from the `origin` git remote and `HEAD` (through settings-plugin's remote parsing), and a Dokka Javadoc javadoc jar for `java` projects that are not Kotlin Multiplatform (for Kotlin Multiplatform, the `kotlin-multiplatform-jvm` convention decides after evaluation: Dokka Javadoc, applying `org.jetbrains.dokka-javadoc`, when every target is JVM or common, else the HTML, since Dokka's Javadoc format rejects other platforms; adding a non-JVM target switches the jar to HTML). The JDK link follows the Kotlin conventions' `jvmRelease` or `compileJava`'s release; it is set, not a convention, because Dokka sets it from the Java toolchain itself. Dokka's `dokka*` configurations are forced to the catalog's `jackson`, `jsoup` and `freemarker` versions, generated into the plugin jar at build time; check whether a Dokka upgrade still resolves vulnerable versions of them before dropping that forcing.
- `jacoco-plugin` — JaCoCo convention plugin, `com.kelvsyc.internal.jacoco`: applies Gradle's `jacoco` plugin at the catalog's `jacoco` version (generated into the plugin jar at build time; the `jacoco-agent` catalog entry exists so Dependabot maintains it) and, with the `java` plugin, requires the XML and HTML reports of `jacocoTestReport` and makes it depend on `test`. It adds no tasks, checks or thresholds, and nothing is wired into `check`.
- `kover-plugin` — Kover convention plugin, `com.kelvsyc.internal.kover`: applies the Kover Gradle plugin at the catalog's `kover` version (a dependency of the plugin module, so consumers need no version) and sets `reports.total.verify.onCheck = false`, because Kover otherwise adds `koverVerify` and `koverCachedVerify` to `check`. It adds no rules, filters or report wiring. Kover measures common and JVM source sets only, so JS and native code is not covered and a JS-only project gets empty reports. `koverFindJar` remains a prerequisite of the JVM test task. Kover's reporter brings `freemarker` 2.3.32 (CVE-2026-84939) onto every consumer's build script classpath, so `kover-plugin` constrains it to the catalog's patched `freemarker`, a constraint published in its module metadata; check whether a Kover upgrade still resolves a vulnerable version before dropping it.

## Consumer guidance: shared versus local convention plugins

Do not mix a repository-local convention plugin with the shared ones in only some of a composite's builds. Gradle shares the shared plugins' classloader only between builds whose plugin classpaths are identical, so a local plugin applied in some builds gives those builds their own copies of the Kotlin Gradle plugin, KSP, Dokka, the Dependency Analysis plugin and Kotest. In kotlin-tools this raised daemon metaspace by about 70 MiB. Move such a convention into the shared plugins (as `kotlin-multiplatform-native` was), or apply local plugins in every build of the composite.

## Consumer guidance: public API validation

Setting the Gradle property `com.kelvsyc.kotlin.abiValidation=true` turns on the Kotlin Gradle plugin's ABI validation in projects applying `kotlin-multiplatform-library`, `kotlin-jvm-library`, `kotlin-gradle-library` or `kotlin-gradle-plugin`; `false` or no property leaves it off, and any other value fails the build. The base and target plugins never turn it on. The property belongs to the build, so set it in the root `gradle.properties` of every build of a composite.

With it on, `check` runs `checkKotlinAbi`, which compares the public API with the reference dumps in the project's `api/` directory (`<project>.api` for JVM, `<project>.klib.api` for JS and other klib targets) and fails when they differ or are missing. Commit the dumps; record an intended change by running `./gradlew updateKotlinAbi` and committing the diff. The dumps hold `public` and `protected` declarations and `@PublishedApi internal` ones, not `internal` or `private` ones. Configuring `kotlin { abiValidation { … } }` yourself (for filters, say), or even reading `kotlin.abiValidation`, turns validation on whatever the switch says, so do it only in projects where the switch is on and that have no native target.

Projects with a Kotlin/Native target are skipped (an info-level message says so): the native convention declares only the build host's target, and the klib dump records its targets, so a dump written on one host would fail on the others. Declaring every native target on every host would lift this, and is not planned yet. The switch is off by default while consumers record their dumps; a later release will turn it on by default.

## Consumer guidance: implicit receivers for Gradle actions

In projects applying `kotlin-gradle-library`, Kotlin lambdas passed where a Gradle `Action` (or another SAM interface annotated `org.gradle.api.HasImplicitReceiver`) is expected take the argument as receiver, as in build scripts: `providers.of(Source::class.java) { parameters.file.set(f) }` rather than `{ it.parameters.file.set(f) }`. It covers every compilation of the project (`main`, `test` and other test suites), the same as `kotlin-dsl` configures it, so `kotlin-gradle-plugin` projects get the same, whatever the property below says.

Setting the Gradle property `com.kelvsyc.gradle.samWithReceiver=false` turns it off in the library kind, so lambdas that use `it` for an `Action`'s argument keep compiling; `true` or no property leaves it on, and any other value fails the build in either kind. The property belongs to the build, so set it in the root `gradle.properties` of every build of a composite. The opt-out is for the transition: a build that has not converted sets `false` until it does, and a later release may remove it. `true` was the opt-in before the default changed; it is accepted, but no longer needed.

The published API does not change (an `Action` parameter stays an `Action`, and the ABI dumps are unaffected), but source does: with it on, a lambda that uses `it` for an `Action`'s argument no longer compiles, so converting means rewriting those lambdas (`it.x` to `x`), and shims such as `of(type.java) { configuration(it) }` become unnecessary. Passing a function value (`configure(action)` with `action: T.() -> Unit`) compiles either way.

## Consumer guidance: dependency license check

Setting the Gradle property `com.kelvsyc.licenseCheck=true` applies Cash App's licensee (`app.cash.licensee`) in projects applying `kotlin-multiplatform-library`, `kotlin-jvm-library`, `kotlin-gradle-library` or `kotlin-gradle-plugin`; `false` or no property leaves it off, and any other value fails the build. The base and target plugins never apply it. The property belongs to the build, so set it in the root `gradle.properties` of every build of a composite. It is off by default while consumers adopt it; a later release will turn it on by default.

With it on, `check` runs `licensee`, which fails when a runtime dependency (of every target, for Kotlin Multiplatform) has a license that is not allowed, or none. The shared policy, in `kotlin-common`'s `LicenseCheck.kt`, allows the common permissive licenses, maps license URLs licensee cannot map itself, accepts hand-verified artifacts without license metadata (pinned to the verified version) and ignores the internal platform BOM; every entry carries its verification as its reason. The Gradle-plugin kinds also ignore what Gradle supplies at run time: `kotlin-stdlib` (and `-jdk7`, `-jdk8`), `kotlin-reflect` and the Gradle API (group `org.gradle.experimental`), matching their publication exclusions. npm dependencies of Kotlin/JS targets are not checked.

A project's own exceptions go in its build script, with a reason for each: `licensee { allow("…"); allowUrl("…") { because("…") }; allowDependency("group", "module", "version") { because("…") }; ignoreDependencies("group", "module") { because("…") } }`. licensee's configuration is additive, so they join the shared policy. The `licensee { }` block exists only while the switch is on: a build script using it fails to compile with the switch off. Put exceptions in the project that needs them, not in a consumer's convention plugin, so no consumer compiles against licensee.

Unused shared entries are not reported, since most projects use few of them. A project's own entries are: `check` also runs `checkLicenseExceptions`, which fails on `allow`, `allowUrl` and `allowDependency` entries no checked dependency uses (in any target), so an exception is removed in the change that makes it stale instead of quietly allowing a future dependency. licensee does not report unused `ignoreDependencies`, so prefer `allowDependency` pinned to the verified version (a new version then fails rather than passing unverified), and give a temporary ignore a `because` naming the issue that tracks its removal. No consumer can tell when a shared entry goes stale; they are reviewed when the platform changes here. The msal4j overrides are pinned to the versions `azure-identity` brings, which the platform does not manage: once gradle-tools turns the check on in its `gradle.properties`, its canary fails an Azure bump that moves them, and the override is re-verified in that PR. Until then nothing catches such a move, including in the auto-merged grouped catalog PR, and the first consumer to opt in finds it.

## Consumer guidance: publishing metadata

`com.kelvsyc.internal.publishing-metadata`, applied by `github-publishing`, gives every Maven publication (plugin markers and Kotlin Multiplatform target publications included) a `<name>` (the project name), the project's `<description>`, `<url>` and `<scm>` from the `origin` git remote (`https://github.com/<owner>/<name>`; without a GitHub `origin` both are left out), one developer (`kelvSYC`, Kelvin Chung) and the licenses. Values set on a publication's own `pom { … }`, including its own `licenses` or `developers`, win.

Licenses:

- The Gradle property `com.kelvsyc.publishing.license` sets the default: an SPDX ID, or IDs joined by ` OR ` for dual licensing (`MIT OR Apache-2.0`). It is read per build, so set it in the root `gradle.properties` of every build of a composite; an included build can instead set its own to license just that build. Other expressions (`AND`, `WITH`, parentheses, lowercase `or`, an empty value, a repeated ID) and unknown IDs fail the build at configuration.
- A project's `kelvsycPublishing` extension overrides it: `license("MIT")` for a built-in ID, `license(name, url)` for any other license, or `licenses.set(…)`. A project's licenses **replace** the default rather than adding to it: the first `license(…)` drops the default, further calls add (`license("MIT"); license("Apache-2.0")` publishes both).
- Built-in IDs: `Apache-2.0`, `MIT`, `MIT-0`, `BSD-2-Clause`, `BSD-3-Clause`, `EPL-2.0`, `MPL-2.0`, `ISC`; each is published with the SPDX ID as its name and `https://spdx.org/licenses/<id>.html` as its URL.
- Without either, the POM has no `<licenses>`, and nothing warns.

The extension also overrides `url`, `scm { url; connection; developerConnection }` and `developers` (a list of `com.kelvsyc.internal.publishing.Developer`).

## Consumer guidance: release actions

Five composite actions automate consumers' release decisions and notes; each consumer keeps its own workflow files (triggers, permissions, gates, publishing) and calls them as steps. Reference them pinned to a full SHA with the release tag as a comment, `uses: kelvSYC/gradle-build-conventions/.github/actions/<name>@<sha> # vX.Y.Z`. They pass every input to their scripts through `env:`, take tokens only as inputs, and need `bash`, `git`, `jq`, `gh` and `curl` (all on `ubuntu-latest`). Every action that diffs the public API takes `api-dumps`, the dumps as a git `:(glob)` pathspec without the prefix (default `cores/*/api/*.api`, which matches `.api` and `.klib.api` dumps); a pathspec matching no file warns, since every change would then count as none.

- `release-label` (inputs `base-sha`, `head-sha`, `labels`, `api-dumps`): fails when the pull request's `release:*` labels are below the bump its own public-API change requires, measured from the merge base. While the latest `vX.Y.Z` tag is 0.x, an additive change needs no label and a breaking one `release:minor` (`release:major` counts as minor); from 1.0.0, additive needs `release:minor` and breaking `release:major`. `labels` is `${{ toJSON(github.event.pull_request.labels.*.name) }}`; anything but a JSON array of strings fails. Run it on `pull_request` to `main` (`opened`, `synchronize`, `reopened`, `labeled`, `unlabeled`) after `actions/checkout` with `fetch-depth: 0`, in a job named `release-label`, the required check.
- `release-plan` (inputs `sha`, `bump` = `auto`|`patch`|`minor`|`major`, `api-dumps`, `github-token` with pull-requests read; outputs `version`, `bump`, `latest`, `prs`, the merged pull requests' numbers oldest first): the next version after the latest `vX.Y.Z` tag, bumped by the largest of the labels of the pull requests merged since (first-parent commits) and of the API change over that range, or by `bump`, which may not be lower. It fails when there is nothing to release, the bump is too low or the version's tag exists, and writes the plan to the job summary. The consumer's `release.yml` keeps the `main` guard and build gate before it, and the tag, publish, tag push and `gh release create` after it (skipped for a dry run).
- `conventions-moves` (inputs `base-sha`, `pr-url`, `packages-user`, `packages-token` with packages read, `github-token` with pull-requests write; output `breaking`): on a gradle-build-conventions bump pull request, reads the old (at `base-sha`) and new (working tree) pins in `gradle/libs.versions.toml`, compares both releases' platform POM and catalog, and labels the pull request `release:minor` when a library moves across a breaking version (a major change, a minor change on 0.x or from a pre-release). Call it from the consumer's `conventions-bump.yml`, after checking out the pull request's head with `fetch-depth: 0`, before enabling auto-merge.
- `release-notes-check` (inputs `base-sha`, `head-sha`, `pr-number`, `github-token` with pull-requests read, `component-roots`): fails when the pull request's description breaks the release-notes convention (below), and warns on a component whose main sources change without a bullet tagging it. Run it on `pull_request` to `main` (`opened`, `synchronize`, `reopened`, `edited`, `labeled`, `unlabeled`) after `actions/checkout` with `fetch-depth: 0`, in a job named `release-notes`, a required check.
- `release-notes` (inputs `sha`, `version`, `previous-tag`, `prs`, `github-token` with pull-requests read, `component-roots`; output `path`): assembles the release's notes from the released pull requests' descriptions into a Markdown file, and writes them to the job summary. Call it after `release-plan`, from its `version`, `latest` and `prs`.

The scripts live in `.github/actions/release-lib/` with their tests; the `release-actions` job in `build.yml` runs the tests, and `release-actions-smoke` runs each action against a fixture repository without network. Both are required checks: a merge here releases, and consumers' action-pin bumps auto-merge on checks that cannot see a broken bump rule (a pin bump changes no API dumps), so these jobs are the only gate before a broken action reaches every consumer. A change to an action is a normal release (a patch, or `release:minor` for a behaviour change), so consumers get a pin bump from Dependabot's `github-actions` updates next to a no-op conventions bump. Consumers exempt `kelvSYC/gradle-build-conventions` from their `github-actions` cooldown (Dependabot may drop versions without a release date, and this repository creates tags, not GitHub Releases) and allow it in their `actions-bump.yml` so the pin bump auto-merges.

## Consumer guidance: release notes

A release's notes are assembled from the descriptions of the pull requests it releases, so each pull request says, in its description, what consumers will notice:

```markdown
## Release notes
- [git-core] `GitExport` no longer extracts the archive before it has been downloaded
- [pkl-extensions] **Breaking:** evaluation is confined to the module's directory
- Corrected the configuration-cache guidance in the README

### Upgrading
- [pkl-extensions] A module that imports over the network needs `allowedSchemes`
```

- The section is the one headed "Release notes" (any heading level, any case, or a line in bold); its "Upgrading" sub-section (any heading level, or "Upgrade") tells consumers what to change. Any other heading or bold line ends the section. Bullets start with `-`, `*` or `+`; a line right after a bullet, or a bullet indented below it, continues it; code blocks are skipped.
- A bullet names its component in brackets, the directory name under the component roots (`cores/*` by default): `[git-core] text` (or `[git-core]: text`), or several, `[git-core, pkl-extensions] text`. Case does not matter. A bullet without a tag is a general change.
- `**Breaking:**` (or `Breaking:`, `**Breaking**:`, any case, before or after the tag) marks a change consumers must act on.
- If nothing changes for consumers, the description (or the section) is just `none`, `n/a` or `internal`, optionally with a reason: `none: test-only refactoring`.
- HTML comments are ignored, so a template's example inside one never counts. New components need no bullet: the notes list every component added since the previous release.

`release-notes-check` fails only when:

- there is no Release notes section with a bullet, and no `none`;
- a tag names no component (it suggests the nearest one, with the corrected line);
- the labels mark the pull request breaking (`release:minor` or `release:major` while 0.x, `release:major` from 1.0.0) but no bullet is Breaking, or a bullet is Breaking without such a label;
- a breaking change has no Upgrading bullet.

Each message gives the line to add. A component whose main sources (`src/<set>`, any set not named like a test) change without a bullet tagging it only gets a warning, with a ready line, since not every change is visible to consumers. Dependabot's pull requests pass. The check reads the description and labels when it runs, so editing the description re-runs it (`edited`), and so does re-running the job.

`release-notes` writes, in order: `## What's Changed` with a `New component: <name>` bullet per new component (sorted), the tagged bullets grouped by their first component (sorted, Breaking first within each), the untagged bullets, and `### Other changes` with the title of each pull request without a Release notes section (from before the convention); `## Upgrading from <previous tag>` with the Upgrading bullets, grouped the same way, untagged last, when there are any; `## Dependencies`, Dependabot's pull requests and those labelled `dependencies` without notes on one line (a breaking-labelled one on its own Breaking line); then the Full Changelog link. Pull requests with `none` are left out.

A pull request template for consumers (`.github/pull_request_template.md`), to sit above or replace the release-label guidance:

```markdown
## Release notes
<!--
One bullet per change consumers will notice, tagged with its component (the directory name under cores/):
- [git-core] `GitExport` no longer extracts the archive before it has been downloaded
- [git-core] **Breaking:** `GitExport.target` is now a `DirectoryProperty`
A change that breaks consumers is marked **Breaking:**, needs the release:minor label (release:major from 1.0),
and needs an Upgrading bullet saying what to change:
### Upgrading
- [git-core] Set `target` with `layout.buildDirectory.dir(…)` instead of a `File`
Nothing for consumers to notice? Replace this section's content with: none (optionally ": reason").
-->
```

Wiring, as jobs of a consumer's workflows (pins as in the rest of this section). The check, next to `release-label` in its workflow, whose `types` gain `edited`:

```yaml
on:
  pull_request:
    branches: [main]
    types: [opened, synchronize, reopened, edited, labeled, unlabeled]

jobs:
  release-notes:
    runs-on: ubuntu-latest
    permissions:
      contents: read
      pull-requests: read
    steps:
      - uses: actions/checkout@<sha> # vX.Y.Z
        with:
          fetch-depth: 0
      - uses: kelvSYC/gradle-build-conventions/.github/actions/release-notes-check@<sha> # vX.Y.Z
        with:
          base-sha: ${{ github.event.pull_request.base.sha }}
          head-sha: ${{ github.event.pull_request.head.sha }}
          pr-number: ${{ github.event.pull_request.number }}
          github-token: ${{ secrets.GITHUB_TOKEN }}
```

In `release.yml`, after the `Plan` step (`id: plan`), not skipped for a dry run, so that a dry run shows the notes in its job summary:

```yaml
      - name: Release notes
        id: notes
        uses: kelvSYC/gradle-build-conventions/.github/actions/release-notes@<sha> # vX.Y.Z
        with:
          sha: ${{ steps.commit.outputs.sha }}
          version: ${{ steps.plan.outputs.version }}
          previous-tag: ${{ steps.plan.outputs.latest }}
          prs: ${{ steps.plan.outputs.prs }}
          github-token: ${{ secrets.GITHUB_TOKEN }}
```

and the GitHub Release takes them instead of `--generate-notes` (which also makes `.github/release.yml`'s categories unused):

```yaml
        env:
          NOTES: ${{ steps.notes.outputs.path }}
        run: gh release create "$VERSION" --verify-tag --title "$VERSION" --notes-file "$NOTES"
```

## Publishing

The root `build.gradle.kts` declares the single publishing repository, `GitHubPackages`, on every subproject that applies `maven-publish`. Never declare any other publishing repository: any extra repository joins the `publish` lifecycle, which must stay the GitHub Packages release path only. Tests consume artifacts through `publishToMavenLocal` instead.

Publishing credentials, here and in the `github-publishing` convention, are declared with `credentials(PasswordCredentials::class)`, so they come from the `GitHubPackagesUsername` and `GitHubPackagesPassword` Gradle properties (in CI, the `ORG_GRADLE_PROJECT_GitHubPackagesUsername`/`ORG_GRADLE_PROJECT_GitHubPackagesPassword` environment variables of the release workflow's publish step). Never set credentials explicitly (`credentials { username = ...; password = ... }`) on a publishing repository: Gradle then marks every publish task to it incompatible with the configuration cache and disables the cache for the whole run. Gradle resolves the properties only when the task graph has a task publishing to the repository, and fails before any task runs if one is missing; that is why the convention declares no credentials without a GitHub `origin`, so `requireGitHubOrigin` still reports the missing remote first. Resolution credentials (the settings plugin's `gpr.user`/`gpr.key`, else `GITHUB_ACTOR`/`GITHUB_TOKEN`) are separate and unaffected.

## Versioning and releases

Versions come from git tags via the semver settings plugin; on a tagged commit the version is the bare tag version. `.github/workflows/release.yml` runs on every push to `main` (skipped when only `.github/**` other than the shared actions in `.github/actions/**`, `**/*.md`, `docs/**` or the root `LICENSE` changed; the internal `.github/actions/canary/**` does not release either), and releases the pushed commit in this order:

1. Reuse a `vMAJOR.MINOR.PATCH` tag already on the commit (for instance one pushed by hand), or else compute the next version from the latest such tag and create an annotated tag **locally only**.
2. Run `./gradlew check`, then `./gradlew publish` as a separate invocation (with the configuration cache, tasks of one invocation run in parallel, so `check publish` would not hold publishing back until every check passed). Semver reads the local tag, so the bare release version is published.
3. Push the tag, only if step 1 created it.

The tag is pushed last so that a failed check or publish never leaves a remote tag without artifacts. If only the tag push fails, the release is published but the tag is missing from the repository, and the next release would compute the same version and fail to publish it. Recover by pushing the tag by hand: `git tag -a vX.Y.Z -m "Release vX.Y.Z" <released commit>` and `git push origin vX.Y.Z`, with the version from the failed run's log. Re-running the workflow instead would try to publish the same version again.

Next-version rules:

- no tag yet: `v0.1.0`
- default: patch bump
- label `release:minor` on the merged PR: minor bump
- label `release:major` on the merged PR: major bump

The labels must exist in the GitHub repository. They are read from the PR that produced the pushed commit (`gh api repos/{repo}/commits/{sha}/pulls`). Releases are serialized by `concurrency: release`.

## Dependencies and Dependabot

- Dependency repositories are declared only in the root `settings.gradle.kts` (`dependencyResolutionManagement`), with `RepositoriesMode.FAIL_ON_PROJECT_REPOS` so projects cannot add their own. Dependabot reads repositories from there (and from root `allprojects`/`subprojects` blocks), never from repositories a plugin adds; anything declared elsewhere makes its catalog lookups miss.
- The catalog's `gradle` version is the Gradle version these conventions are built and tested with; consumers' wrappers follow it. The catalog's `kotlin` is the compiler Kotlin and must equal Gradle's embedded Kotlin. `checkToolchainVersions` (part of `check`) fails if the wrapper is not a stable Gradle release, if `gradle` differs from it, or if `kotlin` differs from the embedded Kotlin.
- Dependabot groups routine Gradle updates (minor and patch) into one PR, because every merge to `main` is a release that each consumer then picks up. For the same reason it proposes a library release only once it is 3 days old (`cooldown`), so a release that is pulled or quickly superseded never ships to consumers. Majors, pre-1.0 libraries (where a "minor" can break) and the Gradle wrapper get their own PRs; extend `exclude-patterns` in `.github/dependabot.yml` when another library proves unreliable about semver. To drop one dependency from a grouped PR, comment `@dependabot ignore <dependency> minor version` (or `major version`, or just the name) on it; `@dependabot unignore <dependency>` restores it. Most catalog entries are used only by consumers, so this repository's own tests do not exercise them; the canary (below) does.
- The grouped catalog PR (`catalog-minor-and-patch`) merges itself: `.github/workflows/dependabot-auto-merge.yml` enables GitHub auto-merge on it, so it merges once the required checks (`build`, `release-actions`, `release-actions-smoke` and every `canary (<consumer>)` job) pass, and the merge releases. Every other Dependabot PR (majors, the excluded libraries, the Gradle wrapper) waits for a person, except the GitHub Actions bumps described next. Auto-merge is enabled with the `CONVENTIONS_TOKEN` personal access token, stored in both the Dependabot and Actions secrets (a run started by Dependabot sees only the former, one started by a person pushing to the PR only the latter), because a merge made with `GITHUB_TOKEN` triggers no workflows and would not release. Adding a consumer to the canary means adding its `canary (<repository>)` check to the required checks.
- GitHub Actions are pinned to a full commit SHA with the full version as a trailing comment (`uses: actions/checkout@<sha> # v7.0.1`), which lets Dependabot classify an update as minor or patch. `.github/workflows/actions-bump.yml` enables auto-merge on a Dependabot Actions PR when the update is minor or patch and every bumped action is from `actions/*`, `github/*`, `dependabot/*`, `gradle/actions` or `anthropics/claude-code-action`, so the PR merges once the required checks pass. Major bumps and other actions stay manual. It uses the same `CONVENTIONS_TOKEN`, which must be allowed to merge workflow-file changes (a classic token needs the `workflow` scope; a fine-grained token needs Workflows read/write).
- Gradle updates run weekly, and patch updates of the AWS SDK BOMs (`software.amazon.awssdk:bom`, `aws.sdk.kotlin:bom`) are ignored: they release almost daily, and every merge here becomes a release and a bump in each consumer. Their minor updates still come through.
- A Gradle upgrade is one change: the wrapper, the catalog's `gradle`, and the catalog's `kotlin` when the new Gradle embeds a different Kotlin. Dependabot ignores standalone Kotlin Gradle plugin bumps for that reason. Its Gradle wrapper PRs change only the wrapper, so they fail `checkToolchainVersions` as opened: complete them in place by setting the catalog's `gradle` to the new version (and `kotlin` to the new embedded Kotlin, from the Gradle release notes) on the same branch.

## Canary

The canary jobs in `.github/workflows/build.yml` build each consumer that has migrated to these conventions against the change under test, so a change that breaks a consumer fails here rather than after release. The local composite action `.github/actions/canary` (shared by every canary job) publishes this repository to Maven Local, checks the consumer out, and runs `.github/scripts/canary.sh <consumer-dir> <version> [tasks…]`: the script points the consumer's single pin (`gradle-build-conventions` in its `gradle/libs.versions.toml`) at that version and runs the consumer's build with `.github/canary/maven-local.init.gradle.kts`, which adds Maven Local (restricted to the `com.kelvsyc.internal` groups) to every build's plugin and dependency repositories. The canary action is internal to this repository's CI, so a change to it does not release.

The consumers are kotlin-tools (`:check`), rifflet (`:check consumerCompatibilityTest`: its fixture builds rifflet on the oldest supported Kotlin and Java, so a change to the shared floors that would break old consumers fails here) and gradle-tools. kotlin-tools and rifflet are entries of the `canary` job's `matrix.consumer`. gradle-tools is sharded because its `:check` is CPU-bound and slow on one runner: its root build honours `-Pcheck.shard=<index>/<count>`, a deterministic split of its cores, and the `canary-gradle-tools-shard` job runs `:check -Pcheck.shard=<i>/4` as four parallel matrix entries (checks `canary (kelvSYC/gradle-tools 1/4)` to `4/4`). Each shard is started from JDK 21 via the action's `jdk` input, because its Gradle daemon must run on JDK 21. To change the shard count, change the matrix's `shard` entries (`"1/4"`, `"2/4"`, …) together. The `canary-gradle-tools` job, named `canary (kelvSYC/gradle-tools)`, aggregates the shards: it needs only the shard job, runs even when a shard failed, and fails unless every shard succeeded (a cancelled or skipped shard fails it too), so the required checks stay `canary (kelvSYC/kotlin-tools)`, `canary (kelvSYC/rifflet)` and `canary (kelvSYC/gradle-tools)`, and the per-shard checks need not be required. Every plugin this repository publishes must therefore stay at bytecode 21 or lower; the modules build with `jvmToolchain(21)`. To cover a newly migrated consumer, add it to the `canary` job's `matrix.consumer` list with the tasks its own CI uses to verify a change, then add its `canary (<repository>)` check to the required checks. To reproduce a canary failure locally: `./gradlew publishToMavenLocal`, take the version from `./gradlew -q properties --property version`, then run `canary.sh` against a scratch checkout of the consumer (it edits the consumer's catalog); for a gradle-tools shard pass `:check -Pcheck.shard=<i>/4` as the tasks.

## Build Commands

```bash
./gradlew help
./gradlew build
./gradlew check
```
