package com.kelvsyc.internal.kotlin

import app.cash.licensee.LicenseeExtension
import app.cash.licensee.LicenseeTask
import app.cash.licensee.UnusedAction
import org.gradle.api.Project
import java.util.concurrent.Callable

/**
 * The Gradle property that turns on the dependency license check in the library conventions: `true` turns it on,
 * `false` or an absent property leaves it off.
 */
const val LICENSE_CHECK_PROPERTY: String = "com.kelvsyc.licenseCheck"

/**
 * Turns on the dependency license check when the build sets [LICENSE_CHECK_PROPERTY] to `true`: applies Cash App's
 * licensee (`app.cash.licensee`), which makes `check` run `licensee`, with the shared policy below, and registers
 * [CheckLicenseExceptions] as `checkLicenseExceptions`, also part of `check`.
 *
 * licensee is applied while the kind is applied, not after evaluation, so that a project's build script gets the
 * `licensee { }` accessor and can add its own exceptions (`allow`, `allowUrl`, `allowDependency`,
 * `ignoreDependencies`); licensee's configuration is additive, so they join the shared policy.
 *
 * The shared policy allows the [ALLOWED_LICENSES], maps the [ALLOWED_URLS] that licensee cannot map to an SPDX ID,
 * accepts the [ALLOWED_DEPENDENCIES] that have no license metadata, and ignores the internal platform BOM. The msal4j
 * versions are hard transitive versions of `azure-identity`, not managed by the shared platform. Once gradle-tools,
 * which uses Azure, turns the check on in its own `gradle.properties`, an Azure bump that moves them fails its canary
 * here, and the override is re-verified in that change. Until then nothing here notices such a move: an Azure bump
 * should be checked by hand against these versions.
 *
 * With [runsInsideGradle] (the Gradle-plugin kinds), what Gradle supplies at run time is ignored too: the Kotlin
 * standard library, `kotlin-reflect` and the Gradle API, matching those kinds' publication exclusions.
 *
 * Unused entries are not logged: the shared policy has entries most projects never use. licensee still writes them to
 * its reports, from which [CheckLicenseExceptions] fails on the project's own stale exceptions.
 */
fun Project.configureLicenseCheck(runsInsideGradle: Boolean) {
    when (val value = providers.gradleProperty(LICENSE_CHECK_PROPERTY).orNull) {
        null, "false" -> return
        "true" -> Unit
        else -> error("$value is not a supported value for $LICENSE_CHECK_PROPERTY; use true or false")
    }

    pluginManager.apply("app.cash.licensee")
    extensions.configure(LicenseeExtension::class.java) { licensee ->
        ALLOWED_LICENSES.forEach { licensee.allow(it) }
        ALLOWED_URLS.forEach { (url, reason) -> licensee.allowUrl(url) { it.because(reason) } }
        ALLOWED_DEPENDENCIES.forEach { dependency ->
            licensee.allowDependency(dependency.group, dependency.module, dependency.version) {
                it.because(dependency.reason)
            }
        }
        licensee.ignoreDependencies("com.kelvsyc.internal", "platform") {
            it.because("Internal platform BOM, stripped from publications")
        }
        if (runsInsideGradle) {
            SUPPLIED_BY_GRADLE_KOTLIN.forEach { module ->
                licensee.ignoreDependencies("org.jetbrains.kotlin", module) { it.because("Supplied by Gradle") }
            }
            licensee.ignoreDependencies("org.gradle.experimental") {
                it.because("The Gradle API is supplied by Gradle")
            }
        }
        licensee.unusedAction(UnusedAction.IGNORE)
    }

    val checkExceptions = tasks.register("checkLicenseExceptions", CheckLicenseExceptions::class.java) { task ->
        task.description = "Fails on this project's license exceptions that no checked dependency uses."
        task.group = "verification"
        // Each licensee task's own report (one per Kotlin Multiplatform target), which also makes this task run after
        // them; a report left behind by a removed target is not read.
        task.validationReports.from(Callable { tasks.withType(LicenseeTask::class.java).map { it.validationOutput } })
        task.sharedEntries.set(SHARED_ENTRIES)
        task.projectPath.set(path)
        task.marker.set(layout.buildDirectory.file("licensee-exceptions/ok"))
    }
    tasks.named("check") { it.dependsOn(checkExceptions) }
}

/** An artifact without license metadata whose license was verified by hand, at the verified [version]. */
private class AllowedDependency(val group: String, val module: String, val version: String, val reason: String)

private val ALLOWED_LICENSES = listOf(
    "Apache-2.0",
    "MIT",
    "MIT-0",
    "BSD-2-Clause",
    "BSD-3-Clause",
    "EPL-2.0",
    "CDDL-1.0",
    "CDDL-1.1",
    "Unicode-3.0",
    "Unicode-DFS-2016",
    "UPL-1.0",
)

/** License URLs licensee cannot map to an SPDX ID, each with its verification; one entry per line. */
private val ALLOWED_URLS = mapOf(
    "https://aws.amazon.com/apache2.0" to "Apache-2.0, verified by hand: the AWS SDK for Java v2 is Apache-2.0 (github.com/aws/aws-sdk-java-v2/blob/master/LICENSE.txt)",
    "https://github.com/googleapis/google-cloud-java/blob/main/LICENSE" to "Apache-2.0, verified by hand: the repository LICENSE of google-cloud-java",
    "https://www.antlr.org/license.html" to "BSD-3-Clause, verified by hand: the URL is the ANTLR 4 license, the three-clause BSD text; the antlr4-master POM (parent of antlr4-runtime) names it BSD-3-Clause, as does the repository LICENSE.txt of ANTLR 4",
    "https://golang.org/LICENSE" to "BSD-3-Clause, verified by hand: re2j carries the Go project's BSD-3-Clause license",
    "https://github.com/jopenlibs/vault-java-driver/blob/master/README.md#license" to "MIT, verified by hand: the license section of the vault-java-driver README",
    "https://github.com/javaee/javax.annotation/blob/master/LICENSE" to "CDDL-1.1, verified by hand: javax.annotation-api is dual-licensed, CDDL-1.1 elected (the other option is GPLv2 with Classpath Exception)",
    "http://opensource.org/licenses/UPL" to "UPL-1.0, verified by hand: the URL is the OSI UPL-1.0 text; GraalVM SDK artifacts are UPL-1.0",
    "https://spdx.org/licenses/MIT.txt" to "MIT, verified by hand: the URL is the SPDX MIT text",
    "https://opensource.org/license/mit" to "MIT, verified by hand: the URL is the OSI MIT text",
    "https://github.com/apple/pkl/blob/main/LICENSE.txt" to "Apache-2.0, verified by hand: the repository LICENSE of Pkl",
    "https://raw.githubusercontent.com/ThreeTen/threeten-extra/main/LICENSE.txt" to "BSD-3-Clause, verified by hand: the repository LICENSE of threeten-extra",
    "https://raw.githubusercontent.com/ThreeTen/threetenbp/main/LICENSE.txt" to "BSD-3-Clause, verified by hand: the repository LICENSE of threetenbp",
)

private const val MSAL4J_REASON = "MIT, verified by hand: the POM names 'MIT License' without a URL"

private val ALLOWED_DEPENDENCIES = listOf(
    AllowedDependency("com.microsoft.azure", "msal4j", "1.26.0", MSAL4J_REASON),
    AllowedDependency("com.microsoft.azure", "msal4j-persistence-extension", "1.3.0", MSAL4J_REASON),
)

/** The `org.jetbrains.kotlin` modules Gradle supplies to the code of the Gradle-plugin kinds. */
private val SUPPLIED_BY_GRADLE_KOTLIN = listOf("kotlin-stdlib", "kotlin-stdlib-jdk7", "kotlin-stdlib-jdk8", "kotlin-reflect")

/** The shared policy's allow entries, as [CheckLicenseExceptions] renders licensee's unused entries. */
private val SHARED_ENTRIES: Set<String> =
    ALLOWED_LICENSES.map { unusedEntry(UnusedKind.SPDX_IDENTIFIER, it) }.toSet() +
        ALLOWED_URLS.keys.map { unusedEntry(UnusedKind.LICENSE_URL, it) } +
        ALLOWED_DEPENDENCIES.map { unusedEntry(UnusedKind.DEPENDENCY, "${it.group}:${it.module}:${it.version}") }
