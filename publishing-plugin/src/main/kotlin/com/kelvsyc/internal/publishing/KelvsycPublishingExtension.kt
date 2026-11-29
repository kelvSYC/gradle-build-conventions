package com.kelvsyc.internal.publishing

import org.gradle.api.Action
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Nested
import java.io.Serializable

/**
 * A developer written into the `<developers>` of a published POM.
 *
 * @property id the POM `<id>`
 * @property name the POM `<name>`
 * @property email the POM `<email>`, left out when `null`
 */
data class Developer(val id: String, val name: String, val email: String? = null) : Serializable

/**
 * The source control coordinates written into the `<scm>` of a published POM. An absent value is
 * left out.
 */
interface ScmCoordinates {
    /** The POM `<scm><url>`. */
    val url: Property<String>

    /** The POM `<scm><connection>`. */
    val connection: Property<String>

    /** The POM `<scm><developerConnection>`. */
    val developerConnection: Property<String>
}

/**
 * The `kelvsycPublishing` extension: the metadata `com.kelvsyc.internal.publishing-metadata`
 * writes into every Maven publication of the project.
 *
 * A publication's own `pom { … }` values win over these.
 */
abstract class KelvsycPublishingExtension {
    /**
     * The licenses of the project's publications. Convention: the licenses of the
     * `com.kelvsyc.publishing.license` Gradle property, or none.
     *
     * [license], `add` and `set` replace that default. Gradle's `append` keeps it instead, adding to
     * the repository default rather than replacing it.
     */
    abstract val licenses: ListProperty<License>

    /**
     * Adds the built-in license with SPDX ID [spdxId] (see [Licenses.known]).
     *
     * The project's licenses replace the repository default from the `com.kelvsyc.publishing.license`
     * Gradle property: the first call drops the default, later calls add to the project's list.
     *
     * @throws org.gradle.api.InvalidUserDataException if [spdxId] is not a built-in ID
     */
    fun license(spdxId: String) {
        // `add` (unlike `append`) discards the convention, so the default is replaced.
        licenses.add(Licenses.of(spdxId))
    }

    /**
     * Adds a custom license, one without an SPDX ID or not built in. Like `license(spdxId)`, it
     * replaces the repository default.
     */
    fun license(name: String, url: String) {
        licenses.add(License(null, name, url))
    }

    /** The POM `<url>`. Convention: the GitHub repository named by the `origin` git remote. */
    abstract val url: Property<String>

    /** The POM `<scm>`. Conventions: from the GitHub repository named by the `origin` git remote. */
    @get:Nested
    abstract val scm: ScmCoordinates

    /** Configures [scm]. */
    fun scm(action: Action<in ScmCoordinates>) = action.execute(scm)

    /** The POM `<developers>`. Convention: one developer, `kelvSYC` (Kelvin Chung). */
    abstract val developers: ListProperty<Developer>
}
