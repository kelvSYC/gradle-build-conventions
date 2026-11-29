package com.kelvsyc.internal.publishing

import org.gradle.api.InvalidUserDataException
import java.io.Serializable

/**
 * A license written into the `<licenses>` of a published POM.
 *
 * @property spdxId the SPDX license ID, or `null` for a custom license
 * @property name the POM `<name>`; the SPDX ID for a license from [Licenses]
 * @property url the POM `<url>`
 * @property distribution the POM `<distribution>`
 */
data class License(
    val spdxId: String?,
    val name: String,
    val url: String,
    val distribution: String = "repo",
) : Serializable

/**
 * The built-in licenses, keyed by SPDX ID, and the parser for the license expressions of the
 * `com.kelvsyc.publishing.license` Gradle property.
 */
object Licenses {
    /**
     * The built-in licenses by SPDX ID. Each has the SPDX ID as its name and
     * `https://spdx.org/licenses/<id>.html` as its URL.
     */
    val known: Map<String, License> =
        listOf("Apache-2.0", "MIT", "MIT-0", "BSD-2-Clause", "BSD-3-Clause", "EPL-2.0", "MPL-2.0", "ISC")
            .associateWith { License(it, it, "https://spdx.org/licenses/$it.html") }

    private val separator = Regex("\\s+OR\\s+")
    private val spdxId = Regex("[A-Za-z0-9.+-]+")

    /**
     * The built-in license with SPDX ID [spdxId].
     *
     * @throws InvalidUserDataException if [spdxId] is not a built-in ID
     */
    fun of(spdxId: String): License = known[spdxId] ?: throw InvalidUserDataException(
        "Unknown SPDX license ID '$spdxId'. Known IDs: ${known.keys.joinToString()}. " +
            "Declare any other license with kelvsycPublishing.license(name, url).",
    )

    /**
     * Parses a license expression: one SPDX ID, or several joined by ` OR ` (case-sensitive),
     * each listed once. Surrounding whitespace is ignored.
     *
     * @return the licenses, in the order of the expression
     * @throws InvalidUserDataException if [expression] is malformed or names an unknown ID
     */
    fun parse(expression: String): List<License> {
        val trimmed = expression.trim()
        val ids = if (trimmed.isEmpty()) emptyList() else trimmed.split(separator)
        if (ids.isEmpty() || ids.any { !spdxId.matches(it) } || ids.toSet().size != ids.size) {
            throw InvalidUserDataException(
                "Invalid license expression '$expression': expected an SPDX license ID, or IDs joined by ' OR ' " +
                    "(for example 'MIT OR Apache-2.0'), each listed once; AND, WITH and parentheses are not " +
                    "supported.",
            )
        }
        return ids.map(::of)
    }
}
