package com.sukoon.dhikr.testing

/** Bare-JVM entry point used by tools/run-local-tests.sh. */
fun main() {
    println("SUKOON domain test suite (bare JVM)")
    DomainTests.runAll()
    val code = MiniTest.summaryAndExit()
    kotlin.system.exitProcess(code)
}
