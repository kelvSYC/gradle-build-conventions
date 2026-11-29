package com.kelvsyc.internal.publishing

import com.kelvsyc.internal.settings.GitHubRepository
import com.kelvsyc.internal.settings.parseGitHubRemote
import com.kelvsyc.internal.settings.readOriginUrl
import org.gradle.api.Project
import org.gradle.api.provider.Property
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import java.io.File

/**
 * The GitHub repository named by the `origin` remote of the git repository containing this
 * project's build root directory.
 *
 * @return the repository, or `null` if there is no git repository, no `origin`, or `origin` is
 * not a GitHub repository
 */
internal fun Project.gitHubOrigin(): GitHubRepository? {
    val rootDir = rootDir
    return providers.of(OriginUrlValueSource::class.java) {
        parameters.directory.set(rootDir.absolutePath)
    }.orNull?.let(::parseGitHubRemote)
}

/**
 * Reads the `origin` remote URL via [readOriginUrl], so a changed `origin` invalidates the
 * configuration cache.
 */
internal abstract class OriginUrlValueSource : ValueSource<String, OriginUrlValueSource.Params> {
    interface Params : ValueSourceParameters {
        /** Directory from which the git repository is discovered. */
        val directory: Property<String>
    }

    override fun obtain(): String? = readOriginUrl(File(parameters.directory.get()))
}
