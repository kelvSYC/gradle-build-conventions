package com.kelvsyc.internal.publishing

import org.gradle.api.InvalidUserDataException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication

/**
 * Project plugin writing POM metadata into every Maven publication, wherever it is published.
 *
 * It creates the `kelvsycPublishing` extension ([KelvsycPublishingExtension]) and, once
 * `maven-publish` is applied, gives every [MavenPublication] (including plugin markers and Kotlin
 * Multiplatform target publications) a name (the project name), the project description, a url and
 * scm derived from the `origin` git remote, the developers and the licenses. The licenses default to
 * the `com.kelvsyc.publishing.license` Gradle property (an SPDX ID, or IDs joined by ` OR `); a
 * project's own licenses replace that default. Values the build
 * script sets on a publication's `pom` win; an absent value is left out of the POM.
 */
class PublishingMetadataPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension = project.extensions.create("kelvsycPublishing", KelvsycPublishingExtension::class.java)

        extension.licenses.convention(repositoryLicenses(project))

        project.gitHubOrigin()?.let { origin ->
            val path = "github.com/${origin.owner}/${origin.name}"
            extension.url.convention("https://$path")
            extension.scm.url.convention("https://$path")
            extension.scm.connection.convention("scm:git:https://$path.git")
            extension.scm.developerConnection.convention("scm:git:ssh://git@$path.git")
        }
        extension.developers.convention(listOf(Developer("kelvSYC", "Kelvin Chung")))

        project.pluginManager.withPlugin("maven-publish") {
            val licenses = extension.licenses
            val developers = extension.developers
            val projectName = project.name
            val description = project.provider { project.description }
            project.extensions.getByType(PublishingExtension::class.java)
                .publications.withType(MavenPublication::class.java).configureEach {
                    pom.name.convention(projectName)
                    pom.description.convention(description)
                    pom.url.convention(extension.url)
                    pom.scm {
                        url.convention(extension.scm.url)
                        connection.convention(extension.scm.connection)
                        developerConnection.convention(extension.scm.developerConnection)
                    }
                    pom.withXml {
                        PomMetadata.write(asNode(), projectName, licenses.get(), developers.get())
                    }
                }
        }
    }

    /**
     * The licenses of the `com.kelvsyc.publishing.license` Gradle property, or none.
     *
     * @throws InvalidUserDataException if the property is malformed or names an unknown ID
     */
    private fun repositoryLicenses(project: Project): List<License> {
        val expression = project.providers.gradleProperty(LICENSE_PROPERTY).orNull ?: return emptyList()
        return try {
            Licenses.parse(expression)
        } catch (e: InvalidUserDataException) {
            throw InvalidUserDataException("Gradle property $LICENSE_PROPERTY: ${e.message}", e)
        }
    }

    private companion object {
        const val LICENSE_PROPERTY = "com.kelvsyc.publishing.license"
    }
}
