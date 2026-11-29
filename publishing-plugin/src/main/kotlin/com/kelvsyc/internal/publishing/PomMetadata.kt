package com.kelvsyc.internal.publishing

import groovy.util.Node

/**
 * Writes the list metadata of a [KelvsycPublishingExtension] into a generated POM, and removes an
 * `<scm>` left empty because none of its values is present.
 */
object PomMetadata {
    /**
     * Appends `<licenses>` and `<developers>` to [root], each unless the publication declared its own, removes an empty
     * `<scm>`, and adds `<name>` = [name] when the POM has none (Gradle's plugin marker
     * publications set their name from the plugin's display name, overriding the name convention
     * even when there is none).
     */
    fun write(root: Node, name: String, licenses: List<License>, developers: List<Developer>) {
        if (root.childNamed("name") == null) root.appendNode("name", name)
        if (root.childNamed("licenses") == null && licenses.isNotEmpty()) {
            val element = root.appendNode("licenses")
            for (license in licenses) {
                element.appendNode("license").apply {
                    appendNode("name", license.name)
                    appendNode("url", license.url)
                    appendNode("distribution", license.distribution)
                }
            }
        }
        if (root.childNamed("developers") == null && developers.isNotEmpty()) {
            val element = root.appendNode("developers")
            for (developer in developers) {
                element.appendNode("developer").apply {
                    appendNode("id", developer.id)
                    appendNode("name", developer.name)
                    developer.email?.let { appendNode("email", it) }
                }
            }
        }
        root.childNamed("scm")?.takeIf { scm -> scm.children().none { it is Node } }?.let(root::remove)
    }

    private fun Node.childNamed(name: String): Node? =
        children().find { it is Node && it.name().toString().substringAfter('}') == name } as? Node
}
