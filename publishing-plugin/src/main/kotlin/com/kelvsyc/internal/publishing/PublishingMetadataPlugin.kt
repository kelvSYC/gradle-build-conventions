package com.kelvsyc.internal.publishing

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
 * scm derived from the `origin` git remote, the developers and the licenses. Values the build
 * script sets on a publication's `pom` win; an absent value is left out of the POM.
 */
class PublishingMetadataPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension = project.extensions.create("kelvsycPublishing", KelvsycPublishingExtension::class.java)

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
}
