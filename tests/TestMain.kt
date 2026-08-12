package tests

import tests.unit.application.runApplicationServiceTests
import tests.unit.presentation.runNotePresentationTests

fun main() {
    val failures = mutableListOf<String>()
    runNamedTest("application services", failures, ::runApplicationServiceTests)
    runNamedTest("presentation helpers", failures, ::runNotePresentationTests)

    if (failures.isNotEmpty()) {
        throw IllegalStateException(buildString {
            appendLine("${failures.size} test group(s) failed:")
            failures.forEach { appendLine("- $it") }
        })
    }

    println("All tests passed.")
}

private fun runNamedTest(name: String, failures: MutableList<String>, block: () -> Unit) {
    try {
        block()
        println("PASS: $name")
    } catch (error: Throwable) {
        failures += "$name: ${error.message}"
    }
}
