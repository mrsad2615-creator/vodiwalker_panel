// Minimal JUnit4 surface for this sandbox.  The real junit.jar cannot be downloaded here
// (release-assets.githubusercontent.com and repo1.maven.org are blocked), so the project's
// own pure-JVM tests could never have been executed.  This makes them runnable.
//
// Shape note: the helpers are members of `object Assert`.  Kotlin resolves
// `import org.junit.Assert.assertEquals` against object members, which is what the tests
// use.  The star form (`import org.junit.Assert.*`) is NOT resolvable against an object in
// Kotlin, so the runner rewrites those three imports before compiling — see
// tools/jvm-tests/run.sh.  Nothing in the repo is modified by that rewrite.
@file:Suppress("unused")

package org.junit

@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION)
annotation class Test

@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION)
annotation class Before

@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION)
annotation class After

@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
annotation class Ignore(val value: String = "")

object Assert {
    fun fail(message: String? = null): Nothing = throw AssertionError(message ?: "fail")

    fun assertTrue(condition: Boolean) {
        if (!condition) throw AssertionError("expected true but was false")
    }
    fun assertTrue(message: String?, condition: Boolean) {
        if (!condition) throw AssertionError(message ?: "expected true but was false")
    }
    fun assertFalse(condition: Boolean) {
        if (condition) throw AssertionError("expected false but was true")
    }
    fun assertFalse(message: String?, condition: Boolean) {
        if (condition) throw AssertionError(message ?: "expected false but was true")
    }
    fun assertNull(value: Any?) {
        if (value != null) throw AssertionError("expected null but was <$value>")
    }
    fun assertNull(message: String?, value: Any?) {
        if (value != null) throw AssertionError("$message: expected null but was <$value>")
    }
    fun assertNotNull(value: Any?) {
        if (value == null) throw AssertionError("expected not null")
    }
    fun assertNotNull(message: String?, value: Any?) {
        if (value == null) throw AssertionError("$message: expected not null")
    }

    fun assertEquals(expected: Any?, actual: Any?) = assertEquals(null, expected, actual)
    fun assertEquals(message: String?, expected: Any?, actual: Any?) {
        if (expected != actual)
            throw AssertionError("${message ?: "assertEquals"}: expected <$expected> but was <$actual>")
    }
    fun assertEquals(expected: Long, actual: Long) = assertEquals(null, expected, actual)
    fun assertEquals(message: String?, expected: Long, actual: Long) {
        if (expected != actual)
            throw AssertionError("${message ?: "assertEquals"}: expected <$expected> but was <$actual>")
    }
    fun assertEquals(expected: Int, actual: Int) = assertEquals(null, expected, actual)
    fun assertEquals(message: String?, expected: Int, actual: Int) {
        if (expected != actual)
            throw AssertionError("${message ?: "assertEquals"}: expected <$expected> but was <$actual>")
    }
    fun assertEquals(expected: Double, actual: Double, delta: Double) =
        assertEquals(null, expected, actual, delta)
    fun assertEquals(message: String?, expected: Double, actual: Double, delta: Double) {
        if (Math.abs(expected - actual) > delta)
            throw AssertionError("${message ?: "assertEquals"}: expected <$expected> but was <$actual> (delta $delta)")
    }
    fun assertEquals(expected: Float, actual: Float, delta: Float) =
        assertEquals(null, expected.toDouble(), actual.toDouble(), delta.toDouble())
    fun assertEquals(message: String?, expected: Float, actual: Float, delta: Float) {
        if (Math.abs(expected - actual) > delta)
            throw AssertionError("${message ?: "assertEquals"}: expected <$expected> but was <$actual> (delta $delta)")
    }

    fun assertNotEquals(unexpected: Any?, actual: Any?) = assertNotEquals(null, unexpected, actual)
    fun assertNotEquals(message: String?, unexpected: Any?, actual: Any?) {
        if (unexpected == actual)
            throw AssertionError("${message ?: "assertNotEquals"}: both were <$actual>")
    }

    fun assertSame(expected: Any?, actual: Any?) = assertEquals(expected, actual)
    fun assertSame(message: String?, expected: Any?, actual: Any?) = assertEquals(message, expected, actual)
}
