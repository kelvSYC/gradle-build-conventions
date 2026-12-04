package com.kelvsyc.internal.gradle

import org.gradle.api.Project
import org.jetbrains.kotlin.samWithReceiver.gradle.SamWithReceiverExtension

/** The Gradle property that turns off implicit receivers for the library kind: `true`, `false` or absent (`true`). */
internal const val SAM_WITH_RECEIVER_PROPERTY = "com.kelvsyc.gradle.samWithReceiver"

/** The annotation Gradle puts on `Action` and its other SAM interfaces whose argument is meant as the receiver. */
private const val HAS_IMPLICIT_RECEIVER = "org.gradle.api.HasImplicitReceiver"

/**
 * Lets a Kotlin lambda passed where a Gradle `Action` (or another SAM interface annotated `@HasImplicitReceiver`) is
 * expected take its argument as receiver (`this`) instead of `it`, as in build scripts: Kotlin's sam-with-receiver
 * compiler plugin, configured as `kotlin-dsl` configures it, for every compilation of the project (`main`, `test` and
 * any other test suite).
 *
 * The plugin kind always has it, from `kotlin-dsl` ([kotlinDsl]); the library kind has it unless the build sets
 * `com.kelvsyc.gradle.samWithReceiver=false`, an opt-out for builds whose lambdas still use `it` for their argument,
 * which no longer compiles with it. `true` is accepted too, for builds that turned it on while it was opt-in. The
 * published API does not change: an `Action` parameter stays an `Action`. The property is read in both kinds, so that
 * an invalid value fails either.
 */
internal fun Project.configureImplicitReceiver(kotlinDsl: Boolean) {
    val enabled = when (val value = providers.gradleProperty(SAM_WITH_RECEIVER_PROPERTY).orNull) {
        null, "true" -> true
        "false" -> false
        else -> error("$value is not a supported value for $SAM_WITH_RECEIVER_PROPERTY; use true or false")
    }
    if (!enabled || kotlinDsl) return

    pluginManager.apply("org.jetbrains.kotlin.plugin.sam.with.receiver")
    extensions.getByType(SamWithReceiverExtension::class.java).annotation(HAS_IMPLICIT_RECEIVER)
}
