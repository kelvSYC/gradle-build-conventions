package com.kelvsyc.internal.publishing

import org.gradle.api.InvalidUserDataException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class LicensesTest {

    @Test
    fun knownIdsInSpecOrder() = assertEquals(
        listOf("Apache-2.0", "MIT", "MIT-0", "BSD-2-Clause", "BSD-3-Clause", "EPL-2.0", "MPL-2.0", "ISC"),
        Licenses.known.keys.toList(),
    )

    @Test
    fun ofKnownId() = assertEquals(
        License("MIT", "MIT", "https://spdx.org/licenses/MIT.html", "repo"),
        Licenses.of("MIT"),
    )

    @Test
    fun ofUnknownIdNamesKnownIdsAndCustomMethod() {
        val e = assertThrows<InvalidUserDataException> { Licenses.of("Apache2") }
        assertEquals(
            "Unknown SPDX license ID 'Apache2'. Known IDs: Apache-2.0, MIT, MIT-0, BSD-2-Clause, BSD-3-Clause, " +
                "EPL-2.0, MPL-2.0, ISC. Declare any other license with kelvsycPublishing.license(name, url).",
            e.message,
        )
    }

    @Test
    fun parsesSingleId() = assertEquals(listOf(Licenses.of("Apache-2.0")), Licenses.parse("  Apache-2.0 "))

    @Test
    fun parsesOrInOrder() = assertEquals(
        listOf(Licenses.of("MIT"), Licenses.of("Apache-2.0"), Licenses.of("ISC")),
        Licenses.parse("MIT OR Apache-2.0  OR ISC"),
    )

    @Test
    fun unknownIdInExpressionFailsWithUnknownIdMessage() {
        val e = assertThrows<InvalidUserDataException> { Licenses.parse("MIT OR Apache2") }
        assertTrue(e.message!!.startsWith("Unknown SPDX license ID 'Apache2'."), e.message)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "", "   ", "MIT AND Apache-2.0", "Apache-2.0 WITH LLVM-exception", "(MIT OR ISC)",
            "MIT or Apache-2.0", "MIT OR", "OR MIT", "MIT OR MIT",
        ],
    )
    fun rejectsMalformedExpressions(expression: String) {
        val e = assertThrows<InvalidUserDataException> { Licenses.parse(expression) }
        assertEquals(
            "Invalid license expression '$expression': expected an SPDX license ID, or IDs joined by ' OR ' " +
                "(for example 'MIT OR Apache-2.0'), each listed once; AND, WITH and parentheses are not supported.",
            e.message,
        )
    }
}
