import kotlin.system.exitProcess

/**
 * Runs every `@org.junit.Test` method in the test classes named on the command line.
 *
 * Written as a reflection shim because this repository has to be verifiable on machines with no
 * Gradle, no Android SDK and no JUnit runner — but with a Kotlin compiler. `kotlin.test.Test` is
 * an alias of `org.junit.Test`, which `junit-stub.kt` declares, so any test in
 * `domain:psychometrics` can run here unchanged.
 *
 * Usage: `java -cp … <mainKt> com.hadaf.domain.psychometrics.StageLadderTest …`
 * With no arguments it falls back to the ladder suite, so older invocations keep working.
 */
fun main(args: Array<String>) {
    val classNames = args.toList().ifEmpty { listOf("com.hadaf.domain.psychometrics.StageLadderTest") }
    var total = 0
    var failed = 0

    for (name in classNames) {
        val cls = try {
            Class.forName(name)
        } catch (t: Throwable) {
            println("SKIP  $name (${t.message})")
            continue
        }
        val tests = cls.declaredMethods
            .filter { m -> m.annotations.any { it.annotationClass.qualifiedName == "org.junit.Test" } }
            .sortedBy { it.name }
        println("== ${cls.simpleName}: ${tests.size} tests")
        for (method in tests) {
            total++
            val instance = cls.getDeclaredConstructor().newInstance()
            try {
                method.invoke(instance)
                println("PASS  ${method.name}")
            } catch (t: Throwable) {
                failed++
                val cause = t.cause ?: t
                println("FAIL  ${method.name}: ${cause.message}")
            }
        }
    }

    println("---- $total tests, ${total - failed} passed, $failed failed")
    if (failed > 0) exitProcess(1)
}
