package com.kelvsyc.internal.kotlin

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Fails on the project's own license exceptions that no checked dependency uses, so an exception is removed in the
 * change that makes it stale rather than lingering, still allowing whatever it named.
 *
 * licensee writes the allow entries (`allow`, `allowUrl`, `allowDependency`) it did not use to each report, whatever
 * its `unusedAction`. An entry is stale only when it is unused in every report of the project: a Kotlin Multiplatform
 * project has one report per target, and an exception one target needs is unused in the others. The [sharedEntries]
 * are left out, since the shared policy has entries most projects never use.
 *
 * This reads licensee's wording, which the functional tests pin, so a licensee release that rewords it fails them.
 * Unused `ignoreDependencies` cannot be checked: licensee does not report them.
 */
@CacheableTask
abstract class CheckLicenseExceptions : DefaultTask() {

    /** licensee's `validation.txt` reports of this project. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val validationReports: ConfigurableFileCollection

    /** The shared policy's allow entries, rendered as [unusedEntry] renders them. */
    @get:Input
    abstract val sharedEntries: SetProperty<String>

    /** The path of the project checked, for the failure message. */
    @get:Input
    abstract val projectPath: Property<String>

    /** Written when the check passes, so that the task can be up to date. */
    @get:OutputFile
    abstract val marker: RegularFileProperty

    @TaskAction
    fun check() {
        val stale = staleEntries(validationReports.files.filter { it.isFile }.map { it.readText() }, sharedEntries.get())
        if (stale.isNotEmpty()) {
            throw GradleException(
                "Stale license exceptions in ${projectPath.get()}; remove them from this project's licensee { } " +
                    "block:\n" + stale.joinToString("\n") { "  - $it" },
            )
        }
        marker.get().asFile.apply { parentFile.mkdirs() }.writeText("")
    }
}

/** The kinds of allow entry licensee reports as unused, by the words it uses for them. */
internal enum class UnusedKind(val words: String) {
    SPDX_IDENTIFIER("SPDX identifier"),
    LICENSE_URL("license URL"),
    DEPENDENCY("dependency"),
}

/** An unused allow entry of [kind] for [value], as [staleEntries] returns it: `<kind> '<value>'`. */
internal fun unusedEntry(kind: UnusedKind, value: String): String = "${kind.words} '$value'"

private val UNUSED_LINE = Regex(
    "^WARNING: Allowed (${UnusedKind.entries.joinToString("|") { Regex.escape(it.words) }}) '(.+)' is unused$",
)

/**
 * The entries unused in every one of the [reports] (the texts of licensee's `validation.txt`), minus [shared], sorted.
 * No reports means nothing is stale.
 */
internal fun staleEntries(reports: List<String>, shared: Set<String>): List<String> {
    if (reports.isEmpty()) return emptyList()
    val unusedPerReport = reports.map { report ->
        report.lineSequence().mapNotNull { UNUSED_LINE.matchEntire(it.trimEnd()) }
            .map { "${it.groupValues[1]} '${it.groupValues[2]}'" }
            .toSet()
    }
    return unusedPerReport.reduce { acc, unused -> acc intersect unused }.minus(shared).sorted()
}
