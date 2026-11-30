package com.hadaf.app.ui

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.os.SystemClock
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.content.Context
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.hadaf.app.data.HistoryStore
import com.hadaf.app.domain.Metrics
import com.hadaf.app.domain.ReadingMaterials
import com.hadaf.app.domain.ScientificRegistry
import com.hadaf.app.domain.Progress
import java.text.DateFormat
import java.util.Date
import java.util.Calendar
import java.util.Locale
import kotlin.random.Random

class MainActivity : Activity() {
    private lateinit var store: HistoryStore
    private lateinit var root: LinearLayout
    private var fa = false
    private var light = false
    private var taskActive = false
    private var startTime = 0L
    private lateinit var backup: BackupController
    private val bg get() = if (light) Color.rgb(248, 246, 241) else Color.rgb(9, 9, 17)
    private val fg get() = if (light) Color.rgb(32, 25, 45) else Color.rgb(241, 232, 214)
    private val muted get() = if (light) Color.rgb(87, 79, 98) else Color.rgb(190, 181, 204)
    private val purple = Color.rgb(117, 70, 245)
    private fun t(en: String, persian: String) = if (fa) persian else en

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = HistoryStore(this)
        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        fa = prefs.getBoolean("fa", true)
        light = prefs.getBoolean("light", false)
        backup = BackupController(this, store, fa)
        home()
    }
    @Deprecated("Storage Access Framework compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        backup.onResult(requestCode, resultCode, data)
    }
    override fun onDestroy() { store.close(); super.onDestroy() }
    override fun onStop() {
        super.onStop()
        // An interruption invalidates the current elapsed interval; do not save it as completed.
        if (taskActive) { taskActive = false; home() }
    }
    @Deprecated("Android compatibility")
    override fun onBackPressed() { taskActive = false; home() }

    private fun screen(title: String, subtitle: String = "") {
        val scroller = ScrollView(this).apply { setBackgroundColor(bg); isFillViewport = true }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(32), dp(24), dp(32))
            layoutDirection = if (fa) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }
        scroller.addView(root)
        setContentView(scroller)
        label(title, 30f, fg, true)
        if (subtitle.isNotEmpty()) label(subtitle, 15f, muted)
    }
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun label(text: String, size: Float = 17f, color: Int = fg, bold: Boolean = false): TextView {
        val v = TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(8), 0, dp(8)); setLineSpacing(dp(3).toFloat(), 1f)
        }
        root.addView(v); return v
    }
    private fun button(text: String, action: () -> Unit): Button {
        val b = Button(this).apply {
            this.text = text; isAllCaps = false; textSize = 16f; minHeight = dp(52)
            setTextColor(Color.WHITE); setBackgroundColor(purple)
            setOnClickListener { action() }
        }
        val params = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(9) }
        root.addView(b, params); return b
    }
    private fun input(hintText: String, numeric: Boolean = false): EditText {
        val e = EditText(this).apply {
            hint = hintText; setTextColor(fg); setHintTextColor(muted); textSize = 18f
            minHeight = dp(56)
            if (numeric) inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        root.addView(e, LinearLayout.LayoutParams(-1, -2)); return e
    }
    private fun backButton() = button(t("Back to home", "بازگشت به خانه")) { taskActive = false; home() }
    private fun home() {
        taskActive = false
        screen("HADAF  /  هدف", t("TRAIN YOUR POTENTIAL", "تمرین برای رشد مهارت‌ها"))
        label(t("Four laboratories. One step at a time.", "چهار آزمایشگاه، هر بار یک قدم."), 19f, fg, true)
        label(t("Practice results describe these tasks only. They are not a diagnosis or a measure of general intelligence.", "نتایج فقط عملکرد شما در همین تمرین‌ها را نشان می‌دهند؛ تشخیص پزشکی یا سنجش هوش عمومی نیستند."), 14f, muted)
        button(t("VISION  ·  Visual search", "بینایی  ·  جست‌وجوی دیداری")) { instructions("VISION") }
        button(t("TYPE  ·  Copy text", "تایپ  ·  رونویسی متن")) { instructions("TYPE") }
        button(t("READ  ·  Read and answer", "خواندن  ·  متن و پرسش")) { instructions("READ") }
        button(t("BRAIN  ·  Mental arithmetic", "مغز  ·  محاسبه ذهنی")) { instructions("BRAIN") }
        button(t("Performance and daily goal", "عملکرد و هدف روزانه")) { progress() }
        button(t("Scientific library", "کتابخانه علمی")) { science() }
        button(t("Local history", "تاریخچه محلی")) { history() }
        button(t("Settings", "تنظیمات")) { settings() }
    }
    private fun settings() {
        screen(t("Settings", "تنظیمات"), t("Stored on this device only.", "فقط در همین دستگاه ذخیره می‌شود."))
        button(if (fa) "Language: فارسی / English" else "Language: English / فارسی") {
            fa = !fa; getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("fa", fa).apply(); backup = BackupController(this, store, fa); settings()
        }
        button(if (light) t("Theme: light", "پوسته: روشن") else t("Theme: dark", "پوسته: تیره")) {
            light = !light; getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("light", light).apply(); settings()
        }
        button(t("Encrypted backup", "پشتیبان رمزگذاری‌شده")) { backup.export() }
        button(t("Restore backup", "بازیابی پشتیبان")) { backup.import() }
        label(t("No account or network permission. Uninstalling removes local history.", "بدون حساب کاربری و مجوز اینترنت. با حذف برنامه، تاریخچه محلی پاک می‌شود."), 14f, muted)
        backButton()
    }
    private fun instructions(lab: String) {
        val description = when (lab) {
            "VISION" -> t("Find the diamond among circles. Complete five rounds.", "لوزی را میان دایره‌ها پیدا کنید. پنج دور انجام می‌شود.")
            "TYPE" -> t("Copy the displayed text, then finish. The timer begins when the text appears.", "متن نمایش‌داده‌شده را تایپ کنید و پایان را بزنید. زمان با نمایش متن آغاز می‌شود.")
            "READ" -> t("Read a short original passage and answer one question. Time includes reading and answering.", "متن کوتاه را بخوانید و به یک پرسش پاسخ دهید. زمان شامل خواندن و پاسخ‌دادن است.")
            else -> t("Answer five addition questions. Accuracy and total time are recorded.", "به پنج پرسش جمع پاسخ دهید. دقت و زمان کل ثبت می‌شوند.")
        }
        screen(lab, description)
        label(t("Leaving the app or going back cancels this session; incomplete sessions are not saved.", "خروج از برنامه یا بازگشت، این نوبت را لغو می‌کند؛ نوبت ناتمام ذخیره نمی‌شود."), 14f, muted)
        button(t("Start", "شروع")) {
            startTime = SystemClock.elapsedRealtime(); taskActive = true
            when (lab) { "VISION" -> visual(0, 0); "TYPE" -> typing(); "READ" -> reading(); else -> arithmetic(0, 0) }
        }
        backButton()
    }
    private fun visual(round: Int, correct: Int) {
        if (!taskActive) return
        if (round == 5) { finish("VISION", correct, 5, ""); return }
        screen(t("Visual search", "جست‌وجوی دیداری"), t("Round ${round + 1} of 5 · Select the diamond", "دور ${round + 1} از ۵ · لوزی را انتخاب کنید"))
        val target = Random.nextInt(9)
        repeat(3) { row ->
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            root.addView(line)
            repeat(3) { col ->
                val isTarget = row * 3 + col == target
                val b = Button(this).apply {
                    text = if (isTarget) "◆" else "●"; textSize = 25f; isAllCaps = false
                    contentDescription = if (isTarget) t("Diamond", "لوزی") else t("Circle", "دایره")
                    setOnClickListener { visual(round + 1, correct + if (isTarget) 1 else 0) }
                }
                line.addView(b, LinearLayout.LayoutParams(0, dp(72), 1f))
            }
        }
        backButton()
    }
    private fun arithmetic(round: Int, correct: Int) {
        if (!taskActive) return
        if (round == 5) { finish("BRAIN", correct, 5, ""); return }
        val a = Random.nextInt(2, 20); val b = Random.nextInt(2, 20)
        screen(t("Mental arithmetic", "محاسبه ذهنی"), t("Question ${round + 1} of 5", "پرسش ${round + 1} از ۵"))
        label("$a + $b = ?", 30f, fg, true).gravity = Gravity.CENTER
        val answer = input(t("Answer", "پاسخ"), true)
        button(t("Submit answer", "ثبت پاسخ")) {
            val number = answer.text.toString().toIntOrNull()
            if (number == null) { answer.error = t("Enter a number", "یک عدد وارد کنید"); return@button }
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(answer.windowToken, 0)
            arithmetic(round + 1, correct + if (number == a + b) 1 else 0)
        }
        backButton()
    }
    private fun typing() {
        val prompts = listOf(
            t("Small steps create lasting habits.", "قدم‌های کوچک عادت‌های ماندگار می‌سازند."),
            t("A quiet morning can help us focus.", "یک صبح آرام به تمرکز ما کمک می‌کند."),
            t("Practice is a journey, not a race.", "تمرین یک مسیر است، نه مسابقه.")
        )
        val prompt = prompts.random()
        screen(t("Copy text", "رونویسی متن"), t("Type the sentence exactly as shown.", "جمله را دقیقاً مانند متن بنویسید."))
        label(prompt, 22f, fg, true)
        val answer = input(t("Type here", "اینجا تایپ کنید"))
        button(t("Finish", "پایان")) {
            val actual = answer.text.toString()
            if (actual.isEmpty()) { answer.error = t("Enter some text", "متنی وارد کنید"); return@button }
            val elapsed = SystemClock.elapsedRealtime() - startTime
            val distance = Metrics.editDistance(prompt, actual)
            val speed = Metrics.typingWpm(actual, elapsed)
            val detail = if (speed == null) "" else t("WPM (five characters per word)", "کلمه در دقیقه (هر کلمه پنج نویسه)") + ": " + String.format(Locale.ROOT, "%.1f", speed) + "\n" + t("Edit distance", "فاصله ویرایشی") + ": $distance"
            finish("TYPE", null, null, detail)
        }
        backButton()
    }
    private fun reading() {
        val material = ReadingMaterials.items.random()
        screen(t("Read and answer", "خواندن و پاسخ"))
        label(t(material.passageEn, material.passageFa), 20f)
        label(t(material.questionEn, material.questionFa), 19f, fg, true)
        val choices = if (fa) material.choicesFa else material.choicesEn
        choices.forEachIndexed { index, choice ->
            button(choice) { finish("READ", if (index == material.correctIndex) 1 else 0, 1, "") }
        }
        backButton()
    }
    private fun progress() {
        screen(t("Performance", "عملکرد"), t("Based only on completed sessions on this device", "فقط بر پایه تمرین‌های تکمیل‌شده در این دستگاه"))
        try {
            val records = store.all().map { Progress.Record(it.lab, it.createdAt, it.correct, it.total) }
            if (records.isEmpty()) label(t("Complete a session to see your history here.", "برای دیدن عملکرد، یک تمرین را کامل کنید."), 15f, muted)
            listOf("VISION", "TYPE", "READ", "BRAIN").forEach { lab ->
                val count = Progress.byLab(records, lab)
                val score = if (count.trials > 0) " · ${count.correct}/${count.trials}" else ""
                label("$lab  ·  " + t("sessions", "تمرین") + ": ${count.sessions}$score", 16f)
            }
            label(t("Scores are task-specific; do not compare different laboratories. Reading scores are based on one question per session.",
                "امتیازها مخصوص هر تمرین‌اند؛ آزمایشگاه‌ها را با هم مقایسه نکنید. امتیاز خواندن بر پایه یک پرسش در هر نوبت است."), 14f, muted)
            val start = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
            val end = (start.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
            val today = Progress.inPeriod(records, start.timeInMillis, end.timeInMillis)
            val goal = getSharedPreferences("settings", MODE_PRIVATE).getInt("daily_goal", 1).coerceIn(1, 10)
            label(t("Today's completed sessions", "تمرین‌های تکمیل‌شده امروز") + ": $today / $goal", 19f, fg, true)
            label(t("Your goal is a reminder, not a medical recommendation.", "این هدف یادآور شخصی است و توصیه پزشکی نیست."), 14f, muted)
            val goalInput = input(t("Daily goal: 1 to 10", "هدف روزانه: از ۱ تا ۱۰"), true).apply { setText(goal.toString()) }
            button(t("Save goal", "ذخیره هدف")) {
                val newGoal = goalInput.text.toString().toIntOrNull()
                if (newGoal == null || newGoal !in 1..10) {
                    goalInput.error = t("Choose a number from 1 to 10", "عدد بین ۱ تا ۱۰ وارد کنید")
                } else {
                    getSharedPreferences("settings", MODE_PRIVATE).edit().putInt("daily_goal", newGoal).apply()
                    (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(goalInput.windowToken, 0)
                    progress()
                }
            }
            if (records.isNotEmpty()) label(t("Milestone: first completed session", "دستاورد: اولین تمرین تکمیل‌شده"), 15f)
            if (records.size >= 10) label(t("Milestone: ten completed sessions", "دستاورد: ده تمرین تکمیل‌شده"), 15f)
        } catch (_: Exception) { label(t("Progress could not be loaded.", "عملکرد بارگذاری نشد.")) }
        backButton()
    }
    private fun science() {
        screen(t("Scientific library", "کتابخانه علمی"), t("Offline references and limitations", "منابع آفلاین و محدودیت‌ها"))
        label(t("These summaries are not medical advice. The app's practice exercises have not been clinically validated. Sources describe their own tasks, not necessarily the exercises in HADAF.",
            "این خلاصه‌ها توصیه پزشکی نیستند. تمرین‌های برنامه اعتبارسنجی بالینی نشده‌اند. منابع به تکالیف پژوهشی خود می‌پردازند و لزوماً تمرین‌های هدف را بررسی نکرده‌اند."), 15f, muted)
        ScientificRegistry.references.forEach { ref ->
            label(ref.lab, 18f, fg, true)
            label(ref.citation + "\nDOI: " + ref.doi, 14f)
            label(t(ref.summaryEn, ref.summaryFa), 15f, muted)
        }
        backButton()
    }
    private fun finish(lab: String, correct: Int?, total: Int?, detail: String) {
        if (!taskActive) return
        val elapsed = SystemClock.elapsedRealtime() - startTime
        taskActive = false
        try { store.save(lab, elapsed, correct, total, detail) } catch (_: Exception) {
            screen(t("Could not save", "ذخیره نشد"), t("The result could not be saved. Please try again.", "نتیجه ذخیره نشد. دوباره تلاش کنید.")); backButton(); return
        }
        screen(t("Session complete", "تمرین پایان یافت"), lab)
        label(t("Elapsed time", "زمان سپری‌شده") + ": " + String.format(Locale.ROOT, "%.1f", elapsed / 1000.0) + " s")
        if (correct != null && total != null) label(t("Correct answers", "پاسخ‌های درست") + ": $correct / $total")
        if (detail.isNotEmpty()) label(detail)
        label(t("Task results do not establish real-world transfer.", "نتیجه تمرین به‌معنای انتقال مهارت به فعالیت‌های دیگر نیست."), 14f, muted)
        backButton()
    }
    private fun history() {
        screen(t("Local history", "تاریخچه محلی"), t("Most recent 100 completed sessions", "۱۰۰ تمرین تکمیل‌شده اخیر"))
        try {
            val entries = store.latest()
            if (entries.isEmpty()) label(t("No completed sessions yet.", "هنوز تمرین تکمیل‌شده‌ای ندارید."))
            entries.forEach {
                label("${it.lab}  ·  ${DateFormat.getDateTimeInstance().format(Date(it.createdAt))}\n" +
                    t("Time", "زمان") + ": " + String.format(Locale.ROOT, "%.1f", it.elapsedMs / 1000.0) + " s" +
                    (if (it.correct != null) "  ·  ${it.correct}/${it.total}" else "") +
                    (if (it.detail.isNotEmpty()) "\n${it.detail}" else ""), 15f)
            }
        } catch (_: Exception) { label(t("History could not be loaded.", "تاریخچه بارگذاری نشد.")) }
        backButton()
    }
}
