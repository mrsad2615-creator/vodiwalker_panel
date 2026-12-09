import kotlin.system.exitProcess

fun main() {
    val cls = Class.forName("com.hadaf.domain.psychometrics.StageLadderTest")
    val assertions = cls.declaredMethods
        .filter { m -> m.annotations.any { it.annotationClass.qualifiedName == "org.junit.Test" } }
        .sortedBy { it.name }
    var failed = 0
    for (m in assertions) {
        val instance = cls.getDeclaredConstructor().newInstance()
        try {
            m.invoke(instance)
            println("PASS  ${m.name}")
        } catch (t: Throwable) {
            failed++
            val cause = t.cause ?: t
            println("FAIL  ${m.name}: ${cause.message}")
        }
    }
    println("---- ${assertions.size} tests, ${assertions.size - failed} passed, $failed failed")
    if (failed > 0) exitProcess(1)
}
