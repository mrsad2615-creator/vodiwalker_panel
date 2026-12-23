package com.sukoon.dhikr.testing

/**
 * Tiny dependency-free test harness so the same suite can run
 *  (a) locally on a bare JVM (kotlinc + java, no jars needed), and
 *  (b) under JUnit on the Gradle CI build.
 */
object MiniTest {
    data class Failure(val suite: String, val name: String, val message: String)

    private val failures = ArrayList<Failure>()
    private var passed = 0
    private var currentSuite = ""

    fun suite(name: String, block: () -> Unit) {
        currentSuite = name
        println("== $name")
        block()
    }

    fun check(name: String, condition: Boolean, detail: String = "") {
        if (condition) {
            passed++
            println("   ok  $name")
        } else {
            failures.add(Failure(currentSuite, name, detail))
            println("FAIL  $name ${if (detail.isNotEmpty()) "— $detail" else ""}")
        }
    }

    fun <T> eq(name: String, expected: T, actual: T) {
        check(name, expected == actual, "expected <$expected> got <$actual>")
    }

    fun <T> eqSet(name: String, expected: Set<T>, actual: Set<T>) {
        check(name, expected == actual, "expected <$expected> got <$actual>")
    }

    inline fun <reified T : Throwable> throws(name: String, block: () -> Unit) {
        try {
            block()
            check(name, false, "expected ${T::class.simpleName} but nothing was thrown")
        } catch (t: Throwable) {
            if (t is T) check(name, true)
            else check(name, false, "expected ${T::class.simpleName} got ${t::class.simpleName}: ${t.message}")
        }
    }

    fun summaryAndExit(): Int {
        println()
        println("——————————————————————————————————————————")
        println("tests passed: $passed, failed: ${failures.size}")
        for (f in failures) {
            println("  FAIL [${f.suite}] ${f.name}: ${f.message}")
        }
        return if (failures.isEmpty()) 0 else 1
    }

    fun failures(): List<Failure> = failures.toList()
    fun passedCount(): Int = passed
}
