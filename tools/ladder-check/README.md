# tools/ladder-check — اجرای تست‌های نردبان بدون Gradle

`domain:psychometrics` یک ماژولِ Kotlin/JVM خالص است (بدون Android). پس منطقِ نردبان ۳۶ مرحله‌ای را می‌شود روی هر JVM کامپایل و اجرا کرد، حتی جایی که `gradle` و Android SDK نصب نیست.

```bash
bash tools/ladder-check/run.sh          # java باید روی PATH باشد (JDK 17+)
JAVA_HOME=/path/to/jdk bash tools/ladder-check/run.sh
```

اسکریپت این کارها را می‌کند:

1. کامپایلرِ Kotlin را از npm (`kotlin-compiler`) در `.kotlin-check/` می‌گیرد (یک‌بار، ~۹۵ مگابایت، نیازمند شبکه).
2. همهٔ `domain/psychometrics/src/main/**/*.kt` را کامپایل می‌کند.
3. `StageLadderTest.kt` را همراه با `junit-stub.kt` (فقط `org.junit.Test`، چون `kotlin.test.Test` روی JVM به آن alias است) و `LadderTestRunner.kt` کامپایل می‌کند.
4. هر متدِ دارای `@Test` را با reflection اجرا می‌کند و در صورت شکست با کدِ خروجیِ ۱ بیرون می‌آید.

نتیجهٔ مرجع:

```
---- 81 tests, 81 passed, 0 failed
```

این ابزار جایگزینِ `./gradlew :domain:psychometrics:test` نیست؛ راهی برای دیدنِ سبز بودنِ منطق در محیطی است که Gradle ندارد.
