package com.sukoon.dhikr

import com.sukoon.dhikr.testing.MiniTest
import com.sukoon.dhikr.testing.DomainTests
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JUnit bridge so the same domain suites run under Gradle on CI
 * (`./gradlew :app:testDebugUnitTest`) in addition to the bare-JVM runner.
 */
class SukoonDomainJUnitTest {

    @Test
    fun allDomainSuitesPass() {
        DomainTests.runAll()
        val failures = MiniTest.failures()
        assertTrue(
            failures.joinToString("\n") { "[${it.suite}] ${it.name}: ${it.message}" },
            failures.isEmpty(),
        )
    }
}
