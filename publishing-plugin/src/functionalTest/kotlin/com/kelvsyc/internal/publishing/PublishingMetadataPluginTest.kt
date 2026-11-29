package com.kelvsyc.internal.publishing

import org.eclipse.jgit.api.Git
import org.eclipse.jgit.transport.URIish
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.w3c.dom.NodeList
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.xpath.XPathConstants
import javax.xml.xpath.XPathFactory

class PublishingMetadataPluginTest {

    @TempDir
    lateinit var dir: File

    private val conventionsVersion: String = System.getProperty("conventions.version")
        ?: error("System property conventions.version is not set")

    private fun settings(body: String = "") {
        File(dir, "settings.gradle.kts").writeText(
            """
            |pluginManagement {
            |    repositories {
            |        exclusiveContent {
            |            forRepository { mavenLocal() }
            |            filter {
            |                includeGroup("com.kelvsyc.internal")
            |                includeGroup("com.kelvsyc.internal.publishing-metadata")
            |            }
            |        }
            |        gradlePluginPortal()
            |    }
            |}
            |
            |dependencyResolutionManagement {
            |    repositories {
            |        exclusiveContent {
            |            forRepository { mavenLocal() }
            |            filter { includeGroup("com.kelvsyc.internal") }
            |        }
            |        mavenCentral()
            |    }
            |}
            |
            |rootProject.name = "consumer"
            |$body
            """.trimMargin(),
        )
    }

    private fun projectBuild(
        buildBody: String,
        extraPlugins: String,
        javaPublication: Boolean,
    ): String = """
        |plugins {
        |    `java-library`
        |    $extraPlugins
        |    id("com.kelvsyc.internal.publishing-metadata") version "$conventionsVersion"
        |}
        |
        |group = "com.example"
        |version = "1.0"
        |
        |${if (javaPublication) MAVEN_PUBLICATION else ""}
        |
        |$buildBody
    """.trimMargin()

    /** Initialises a git repository in [dir], committing everything, optionally with an `origin`. */
    private fun commit(origin: String?) {
        File(dir, ".gitignore").writeText(".gradle/\n.kotlin/\nbuild/\n")
        Git.init().setDirectory(dir).setInitialBranch("main").call().use { git ->
            git.add().addFilepattern(".").call()
            git.commit().setMessage("consumer").setSign(false).call()
            if (origin != null) git.remoteAdd().setName("origin").setUri(URIish(origin)).call()
        }
    }

    /**
     * Writes a `java-library` consumer build applying the plugin under test (and [extraPlugins]),
     * with a `maven` publication of the `java` component unless [javaPublication] is false, and
     * commits it to a fresh git repository.
     */
    private fun consumer(
        buildBody: String = "",
        origin: String? = null,
        gradleProperties: String = "",
        extraPlugins: String = "`maven-publish`",
        javaPublication: Boolean = true,
    ) {
        settings()
        File(dir, "build.gradle.kts").writeText(projectBuild(buildBody, extraPlugins, javaPublication))
        File(dir, "gradle.properties").writeText(gradleProperties)
        commit(origin)
    }

    private fun runner(vararg args: String): GradleRunner = GradleRunner.create()
        .withProjectDir(dir)
        .withArguments(*args, "--configuration-cache", "--stacktrace")
        .forwardOutput()

    private fun build(vararg args: String): BuildResult = runner(*args).build()

    private fun buildAndFail(vararg args: String): BuildResult = runner(*args).buildAndFail()

    private fun pomFile(publication: String, project: String = "."): File =
        File(dir, "$project/build/publications/$publication/pom-default.xml")

    /** The trimmed text of every node of the publication's POM matching [xpath]. */
    private fun pomValues(publication: String, xpath: String, project: String = "."): List<String> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(pomFile(publication, project))
        val nodes = XPathFactory.newInstance().newXPath().evaluate(xpath, document, XPathConstants.NODESET) as NodeList
        return (0 until nodes.length).map { nodes.item(it).textContent.trim() }
    }

    private fun generateMaven(): BuildResult = build("generatePomFileForMavenPublication")

    @Test
    fun metadataFromGitHubOrigin() {
        consumer(buildBody = """description = "A consumer"""", origin = RIFFLET)
        generateMaven()
        assertEquals(listOf("consumer"), pomValues("maven", "/project/name"))
        assertEquals(listOf("A consumer"), pomValues("maven", "/project/description"))
        assertEquals(listOf(RIFFLET_URL), pomValues("maven", "/project/url"))
        assertRiffletScm()
        assertEquals(listOf("kelvSYC"), pomValues("maven", "/project/developers/developer/id"))
        assertEquals(listOf("Kelvin Chung"), pomValues("maven", "/project/developers/developer/name"))
        assertEquals(emptyList<String>(), pomValues("maven", "/project/developers/developer/email"))
        assertEquals(emptyList<String>(), pomValues("maven", "/project/licenses"))
    }

    private fun assertRiffletScm() {
        assertEquals(listOf(RIFFLET_URL), pomValues("maven", "/project/scm/url"))
        assertEquals(listOf("scm:git:https://github.com/kelvSYC/rifflet.git"), pomValues("maven", "/project/scm/connection"))
        assertEquals(
            listOf("scm:git:ssh://git@github.com/kelvSYC/rifflet.git"),
            pomValues("maven", "/project/scm/developerConnection"),
        )
    }

    @Test
    fun sshOriginGivesHttpsUrls() {
        consumer(origin = "git@github.com:kelvSYC/rifflet.git")
        generateMaven()
        assertEquals(listOf(RIFFLET_URL), pomValues("maven", "/project/url"))
        assertRiffletScm()
    }

    @Test
    fun noOriginOmitsUrlAndScm() {
        consumer()
        generateMaven()
        assertEquals(emptyList<String>(), pomValues("maven", "/project/url"))
        assertEquals(emptyList<String>(), pomValues("maven", "/project/scm"))
        assertEquals(listOf("kelvSYC"), pomValues("maven", "/project/developers/developer/id"))
    }

    @Test
    fun nonGitHubOriginOmitsUrlAndScm() {
        consumer(origin = "https://gitlab.com/kelvSYC/rifflet.git")
        generateMaven()
        assertEquals(emptyList<String>(), pomValues("maven", "/project/url"))
        assertEquals(emptyList<String>(), pomValues("maven", "/project/scm"))
    }

    @Test
    fun extensionOverridesWithoutOrigin() {
        consumer(
            buildBody = """
                |kelvsycPublishing {
                |    url.set("https://example.com/x")
                |    scm {
                |        url.set("https://example.com/x.git")
                |        connection.set("scm:git:https://example.com/x.git")
                |    }
                |}
            """.trimMargin(),
        )
        generateMaven()
        assertEquals(listOf("https://example.com/x"), pomValues("maven", "/project/url"))
        assertEquals(listOf("https://example.com/x.git"), pomValues("maven", "/project/scm/url"))
        assertEquals(listOf("scm:git:https://example.com/x.git"), pomValues("maven", "/project/scm/connection"))
        assertEquals(emptyList<String>(), pomValues("maven", "/project/scm/developerConnection"))
    }

    @Test
    fun developersOverride() {
        consumer(
            buildBody = """
                |kelvsycPublishing.developers.set(
                |    listOf(com.kelvsyc.internal.publishing.Developer("someone", "Some One", "a@example.com")),
                |)
            """.trimMargin(),
            origin = RIFFLET,
        )
        generateMaven()
        assertEquals(listOf("someone"), pomValues("maven", "/project/developers/developer/id"))
        assertEquals(listOf("a@example.com"), pomValues("maven", "/project/developers/developer/email"))
    }

    @Test
    fun pomValuesInBuildScriptWin() {
        consumer(
            buildBody = """
                |kelvsycPublishing.url.set("https://example.com/ext")
                |publishing.publications.named<MavenPublication>("maven") {
                |    pom {
                |        name.set("Custom")
                |        url.set("https://example.com/pom")
                |    }
                |}
            """.trimMargin(),
            origin = RIFFLET,
        )
        generateMaven()
        assertEquals(listOf("Custom"), pomValues("maven", "/project/name"))
        assertEquals(listOf("https://example.com/pom"), pomValues("maven", "/project/url"))
    }

    @Test
    fun publicationDevelopersKept() {
        consumer(
            buildBody = """
                |publishing.publications.named<MavenPublication>("maven") {
                |    pom { developers { developer { id.set("own") } } }
                |}
            """.trimMargin(),
            origin = RIFFLET,
        )
        generateMaven()
        assertEquals(listOf("own"), pomValues("maven", "/project/developers/developer/id"))
    }

    @Test
    fun pluginMarkerAndPluginPublicationsGetMetadata() {
        File(dir, "src/main/java/example").mkdirs()
        File(dir, "src/main/java/example/ExamplePlugin.java").writeText(
            """
            |package example;
            |
            |public class ExamplePlugin implements org.gradle.api.Plugin<org.gradle.api.Project> {
            |    public void apply(org.gradle.api.Project project) {}
            |}
            """.trimMargin(),
        )
        consumer(
            buildBody = """
                |gradlePlugin {
                |    plugins.create("example") {
                |        id = "com.example.plugin"
                |        implementationClass = "example.ExamplePlugin"
                |    }
                |}
            """.trimMargin(),
            origin = RIFFLET,
            extraPlugins = "`java-gradle-plugin`\n    `maven-publish`",
            javaPublication = false,
        )
        build("generatePomFileForPluginMavenPublication", "generatePomFileForExamplePluginMarkerMavenPublication")
        for (publication in listOf("pluginMaven", "examplePluginMarkerMaven")) {
            assertEquals(listOf(RIFFLET_URL), pomValues(publication, "/project/url"), publication)
            assertEquals(listOf("kelvSYC"), pomValues(publication, "/project/developers/developer/id"), publication)
            val names = pomValues(publication, "/project/name")
            assertEquals(1, names.size, "$publication: $names")
            assertTrue(names.single().isNotBlank(), publication)
        }
    }

    @Test
    fun subprojectGetsMetadata() {
        settings(body = """include("lib")""")
        File(dir, "build.gradle.kts").writeText("")
        File(dir, "lib").mkdirs()
        File(dir, "lib/build.gradle.kts").writeText(projectBuild("", "`maven-publish`", javaPublication = true))
        commit(RIFFLET)
        build(":lib:generatePomFileForMavenPublication")
        assertEquals(listOf("lib"), pomValues("maven", "/project/name", project = "lib"))
        assertEquals(listOf(RIFFLET_URL), pomValues("maven", "/project/url", project = "lib"))
    }

    @Test
    fun configurationCacheReused() {
        consumer(origin = RIFFLET, gradleProperties = "$LICENSE=MIT OR Apache-2.0")
        val first = generateMaven()
        val firstPom = pomFile("maven").readText()
        val second = build("generatePomFileForMavenPublication", "--rerun-tasks")
        assertTrue(second.output.contains("Reusing configuration cache"), second.output)
        for (result in listOf(first, second)) {
            assertFalse(result.output.contains("incompatible", ignoreCase = true), result.output)
        }
        assertEquals(firstPom, pomFile("maven").readText())
        assertEquals(listOf("MIT", "Apache-2.0"), licenseNames())
    }

    private fun licenseNames(): List<String> = pomValues("maven", "/project/licenses/license/name")

    private fun licensed(buildBody: String = "", property: String? = "Apache-2.0") = consumer(
        buildBody = buildBody,
        origin = RIFFLET,
        gradleProperties = property?.let { "$LICENSE=$it" }.orEmpty(),
    )

    @Test
    fun licenseFromProperty() {
        licensed()
        generateMaven()
        assertEquals(listOf("Apache-2.0"), licenseNames())
        assertEquals(listOf("https://spdx.org/licenses/Apache-2.0.html"), pomValues("maven", "/project/licenses/license/url"))
        assertEquals(listOf("repo"), pomValues("maven", "/project/licenses/license/distribution"))
    }

    @Test
    fun dualLicenseFromPropertyInOrder() {
        licensed(property = "MIT OR Apache-2.0")
        generateMaven()
        assertEquals(listOf("MIT", "Apache-2.0"), licenseNames())
    }

    @Test
    fun projectLicenseReplacesProperty() {
        licensed(buildBody = """kelvsycPublishing.license("MIT")""")
        generateMaven()
        assertEquals(listOf("MIT"), licenseNames())
    }

    @Test
    fun projectLicensesAccumulate() {
        licensed(buildBody = "kelvsycPublishing.license(\"MIT\")\nkelvsycPublishing.license(\"Apache-2.0\")")
        generateMaven()
        assertEquals(listOf("MIT", "Apache-2.0"), licenseNames())
    }

    @Test
    fun projectLicensesSetReplacesProperty() {
        licensed(
            buildBody = """
                |kelvsycPublishing.licenses.set(listOf(com.kelvsyc.internal.publishing.Licenses.of("ISC")))
            """.trimMargin(),
        )
        generateMaven()
        assertEquals(listOf("ISC"), licenseNames())
    }

    @Test
    fun licenseSetAfterPublicationConfigured() {
        licensed(buildBody = """afterEvaluate { kelvsycPublishing.license("MIT") }""")
        generateMaven()
        assertEquals(listOf("MIT"), licenseNames())
    }

    @Test
    fun customLicense() {
        licensed(buildBody = """kelvsycPublishing.license("Proprietary", "https://example.com/license")""")
        generateMaven()
        assertEquals(listOf("Proprietary"), licenseNames())
        assertEquals(listOf("https://example.com/license"), pomValues("maven", "/project/licenses/license/url"))
    }

    @Test
    fun unknownPropertyIdFails() {
        licensed(property = "Apache2")
        val result = buildAndFail("help")
        assertTrue(result.output.contains(LICENSE), result.output)
        assertTrue(result.output.contains("Unknown SPDX license ID 'Apache2'"), result.output)
    }

    @Test
    fun malformedPropertyFails() {
        licensed(property = "MIT AND Apache-2.0")
        val result = buildAndFail("help")
        assertTrue(result.output.contains(LICENSE), result.output)
        assertTrue(result.output.contains("Invalid license expression 'MIT AND Apache-2.0'"), result.output)
    }

    @Test
    fun unknownProjectIdFails() {
        licensed(buildBody = """kelvsycPublishing.license("Apache2")""", property = null)
        val result = buildAndFail("help")
        assertTrue(result.output.contains("Unknown SPDX license ID 'Apache2'"), result.output)
    }

    @Test
    fun publicationLicensesKept() {
        licensed(
            buildBody = """
                |publishing.publications.named<MavenPublication>("maven") {
                |    pom { licenses { license { name.set("Own") } } }
                |}
            """.trimMargin(),
        )
        generateMaven()
        assertEquals(listOf("Own"), licenseNames())
    }

    @Test
    fun changedLicensePropertyInvalidatesConfigurationCache() {
        licensed()
        generateMaven()
        File(dir, "gradle.properties").writeText("$LICENSE=MIT")
        val second = generateMaven()
        assertFalse(second.output.contains("Reusing configuration cache"), second.output)
        assertEquals(listOf("MIT"), licenseNames())
    }

    private companion object {
        const val RIFFLET = "https://github.com/kelvSYC/rifflet.git"
        const val RIFFLET_URL = "https://github.com/kelvSYC/rifflet"
        const val LICENSE = "com.kelvsyc.publishing.license"

        const val MAVEN_PUBLICATION = """
publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
        }
    }
}
"""
    }
}
