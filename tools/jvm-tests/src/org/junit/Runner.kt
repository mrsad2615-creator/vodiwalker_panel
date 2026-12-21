// Reflective JUnit4-style runner. Discovers @Test methods on the named classes, runs
// @Before / @After around each, and reports a JUnit-shaped summary with an exit code.
package org.junit

import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Modifier

data class CaseResult(val cls: String, val name: String, val outcome: String, val detail: String?)

object Runner {
    @JvmStatic
    fun main(args: Array<String>) {
        if (args.isEmpty()) { println("usage: Runner <fqcn>..."); return }
        var pass = 0; var failed = 0; var skipped = 0
        val failures = mutableListOf<CaseResult>()

        for (className in args) {
            val cls = try { Class.forName(className) } catch (e: Throwable) {
                println("!! cannot load $className: ${e.message}"); failed++; continue
            }
            if (cls.isAnnotationPresent(Ignore::class.java)) { skipped++; continue }
            val methods = cls.declaredMethods
            val tests = methods.filter { it.isAnnotationPresent(Test::class.java) }
                .sortedBy { it.name }
            if (tests.isEmpty()) continue
            val befores = methods.filter { it.isAnnotationPresent(Before::class.java) }
            val afters = methods.filter { it.isAnnotationPresent(After::class.java) }

            for (t in tests) {
                if (t.isAnnotationPresent(Ignore::class.java)) { skipped++; continue }
                val label = "${cls.simpleName}.${t.name}"
                val instance = try { cls.getDeclaredConstructor().newInstance() } catch (e: Throwable) {
                    // object singletons have no public no-arg constructor
                    try { cls.getField("INSTANCE").get(null) } catch (_: Throwable) { null }
                }
                var outcome: String; var detail: String? = null
                try {
                    if (instance == null) throw IllegalStateException("no instantiable test class")
                    befores.forEach { invoke(it, instance) }
                    invoke(t, instance)
                    outcome = "PASS"; pass++
                } catch (e: InvocationTargetException) {
                    outcome = "FAIL"; detail = rootOf(e).let { "${it.javaClass.simpleName}: ${it.message}" }
                    failures += CaseResult(className, t.name, outcome, detail); failed++
                } catch (e: Throwable) {
                    outcome = "FAIL"; detail = "${e.javaClass.simpleName}: ${e.message}"
                    failures += CaseResult(className, t.name, outcome, detail); failed++
                } finally {
                    val t0 = instance
                    if (t0 != null) try { afters.forEach { invoke(it, t0) } } catch (_: Throwable) {}
                }
                println("${if (outcome == "PASS") "ok  " else "FAIL"} $label${detail?.let { "  — $it" } ?: ""}")
            }
        }
        println()
        println("tests=$pass passed, $failed failed, $skipped skipped  |  ${pass + failed + skipped} total")
        if (failures.isNotEmpty()) {
            println("\n---- failures ----")
            failures.forEach { println("${it.cls.split('.').last()}.${it.name}\n    ${it.detail}") }
        }
        if (failed > 0) System.exit(1)
    }

    private fun invoke(m: java.lang.reflect.Method, target: Any) {
        if (!Modifier.isPublic(m.modifiers)) m.isAccessible = true
        m.invoke(target)
    }
    private fun rootOf(e: Throwable): Throwable {
        var c: Throwable = e; while (c.cause != null && c.cause !== c) c = c.cause!!
        return c
    }
}
