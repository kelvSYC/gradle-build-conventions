// Helpers shared by the Kotlin convention plugins (kotlin-plugin) and the Gradle-plugin convention plugins
// (kotlin-gradle-plugin-conventions): Dependency Analysis rules, the Kotlin toolchain checks, the dependency license
// check and the facts generated into the jar. It declares no plugin, so neither convention artifact carries the other's dependencies.

plugins {
    // Not `kotlin-dsl`, which brings `java-gradle-plugin`: this artifact has no plugins to describe. Without the Kotlin
    // DSL's SAM-with-receiver support, lambdas passed as `Action`s take their argument explicitly.
    `embedded-kotlin`
    `java-library`
    `maven-publish`
}

group = "com.kelvsyc.internal"

kotlin {
    jvmToolchain(21)
}

dependencies {
    compileOnly(gradleApi())
    // The applied Kotlin Gradle plugin is the compiler version, so it must be exactly the catalog's `kotlin` (Gradle's
    // embedded Kotlin): checkKotlinPluginVersion fails consumer builds otherwise.
    implementation("${libs.kotlin.plugin.get().module}:${libs.versions.kotlin.get()}")
    implementation(libs.dependency.analysis.plugin)
    // The dependency license check's plugin. `implementation`: consumers configure it only in build scripts, where the
    // kinds' application supplies the `licensee` accessor, so no consumer compiles against it.
    implementation(libs.licensee.plugin)
    constraints {
        // licensee reaches plexus-utils 3.6.0 through maven-model-builder, putting it on every consumer's build
        // script classpath, switch on or off. The constraint is published in the module metadata, so consumers resolve
        // the patched version.
        implementation(libs.plexus.utils) {
            because("CVE-2025-67030 (GHSA-6fmv-xxpf-w3cw): plexus-utils before 3.6.1 has a directory traversal in Expand")
        }
    }
}

// Embeds this build's version and the compiler Kotlin version, so the plugins need nothing from the consumer's catalog.
val generateKotlinConventionsProperties = tasks.register<WriteProperties>("generateKotlinConventionsProperties") {
    destinationFile = layout.buildDirectory.file(
        "generated/kotlinConventions/com/kelvsyc/internal/kotlin/kotlin-conventions.properties",
    )
    property("version", project.version.toString())
    property("kotlin", libs.versions.kotlin.get())
}

sourceSets.named("main") {
    resources.srcDir(
        files(layout.buildDirectory.dir("generated/kotlinConventions")).builtBy(generateKotlinConventionsProperties),
    )
}

publishing.publications.register<MavenPublication>("maven") {
    from(components["java"])
}
