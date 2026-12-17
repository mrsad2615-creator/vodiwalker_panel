package com.hadaf.domain.psychometrics.goal

import com.hadaf.domain.psychometrics.ladder.StageLadder
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.LaboratoryId

/**
 * Every sentence the goal loop can say, written once, in both languages.
 *
 * The copy rules are the owner's, made mechanical:
 * - **Every claim carries its number.** "You are on track" without "2 of 5, 4 days left" is a
 *   sentiment, not a measurement.
 * - **No guilt.** A short week is described, never judged: "three sessions do not fit in two days"
 *   rather than "you failed to keep up".
 * - **Persian counts in Persian digits.** Bare ASCII numerals reverse inside a bidi paragraph, so the
 *   FA twin is built with [StageLadder.faDigits] and the EN twin keeps ASCII.
 * - **A comparison names what it compares.** The league says "your own median week" out loud, because
 *   there is no other player and it would be dishonest to imply one.
 */
object GoalCopy {

    private fun fa(value: Int): String = StageLadder.faDigits(value)

    private fun faPercent(value: Double): String = fa(value.toInt().coerceIn(0, 100))

    // ── why this protocol, today ───────────────────────────────────────────────────────────

    /**
     * The printed reason behind the today-card's one suggestion.
     *
     * A recommendation without a reason is an instruction; this product offers suggestions only when
     * it can show the arithmetic behind them.
     */
    fun actionReason(
        action: GoalEngine.Action,
        laboratory: LaboratoryId,
        daysSinceLastRun: Int?,
        meanAccuracyPct: Double?,
        scoredSessions: Int
    ): BilingualText {
        val labFa = laboratory.title.fa
        val labEn = laboratory.title.en
        return when (action.reason) {
            GoalEngine.Reason.PLAN_AND_GOAL -> BilingualText(
                "هم از برنامهٔ امروز است و هم از آزمایشگاه هدف تو.",
                "It is both today's plan item and from the laboratory you chose as your goal."
            )
            GoalEngine.Reason.PLAN -> BilingualText(
                "برنامهٔ امروز این را خواسته است.",
                "Today's plan asks for exactly this."
            )
            GoalEngine.Reason.GOAL_LAB -> BilingualText(
                "از آزمایشگاه هدفت ($labFa) است و هنوز روی این مرحله کار نکرده‌ای.",
                "It is from your goal laboratory ($labEn), on a stage you have not worked yet."
            )
            GoalEngine.Reason.STALE -> BilingualText(
                "مدت‌هاست این را اجرا نکرده‌ای" +
                    (daysSinceLastRun?.let { " (${fa(it)} روز)" } ?: "") +
                    "؛ مهارتی که تمرین نشود، آرام‌آرام خوانده نمی‌شود.",
                "You have not run this in a while" +
                    (daysSinceLastRun?.let { " ($it days)" } ?: "") +
                    "; an unexercised skill stops being readable."
            )
            GoalEngine.Reason.WEAKEST -> BilingualText(
                "در سنجه‌های ثبت‌شده، این پایین‌ترین دقت توست" +
                    (meanAccuracyPct?.let { " (${faPercent(it)}٪ در ${fa(scoredSessions)} جلسه)" } ?: "") +
                    " و تمرین روی ضعیف‌ترین نقطه بیشترین بازده را دارد.",
                "Across your recorded sessions this is your lowest accuracy" +
                    (meanAccuracyPct?.let { " (${it.toInt()}% over $scoredSessions sessions)" } ?: "") +
                    ", and training the weakest point buys the most."
            )
            GoalEngine.Reason.DEFAULT -> BilingualText(
                "بهترین گزینهٔ موجود از $labFa در شرایط امروز؛ اگر ترجیح می‌دهی، خودت یکی دیگر انتخاب کن.",
                "The best available option from $labEn under today's conditions; pick another yourself if you prefer."
            )
        }
    }

    // ── the week ────────────────────────────────────────────────────────────────────────────

    /** One sentence for the week: where the target stands, and what that does and does not mean. */
    fun weekPace(progress: GoalEngine.WeekProgress): BilingualText = when (progress.status) {
        GoalEngine.Status.NOT_STARTED -> BilingualText(
            "هفته تازه شروع شده: ${fa(progress.doneSessions)} از ${fa(progress.targetSessions)} جلسه." +
                " هنوز ${fa(progress.daysLeftInclusive)} روز مانده — این تأخیر نیست.",
            "The week has just started: ${progress.doneSessions} of ${progress.targetSessions} sessions." +
                " ${progress.daysLeftInclusive} days left — this is not a delay."
        )
        GoalEngine.Status.BEHIND -> BilingualText(
            "${fa(progress.remaining)} جلسهٔ باقی‌مانده در ${fa(progress.daysLeftInclusive)} روز جا نمی‌شود." +
                " هدف هفته ${fa(progress.targetSessions)} است و ${fa(progress.doneSessions)} انجام شده.",
            "${progress.remaining} remaining sessions do not fit in ${progress.daysLeftInclusive} days." +
                " The week's target is ${progress.targetSessions} and ${progress.doneSessions} are done."
        )
        GoalEngine.Status.ON_TRACK -> BilingualText(
            "${fa(progress.doneSessions)} از ${fa(progress.targetSessions)} جلسه انجام شده و" +
                " ${fa(progress.daysLeftInclusive)} روز مانده؛ با همین آهنگ می‌رسی.",
            "${progress.doneSessions} of ${progress.targetSessions} sessions done and" +
                " ${progress.daysLeftInclusive} days left; at this pace you will make it."
        )
        GoalEngine.Status.COMPLETE -> BilingualText(
            "هدف این هفته کامل شد: ${fa(progress.doneSessions)} از ${fa(progress.targetSessions)}.",
            "This week's target is complete: ${progress.doneSessions} of ${progress.targetSessions}."
        )
        GoalEngine.Status.UNMEASURABLE -> BilingualText(
            "${fa(progress.doneSessions)} از ${fa(progress.targetSessions)} جلسه انجام شده، ولی" +
                " ${fa(progress.scoredSessions)} جلسهٔ سنجیده کمتر از ${fa(GoalEngine.MIN_SCORED_SESSIONS_FOR_WEEK_TREND)}" +
                " است؛ تا آن حد، «در مسیر بودن» یک حدس است نه اندازه‌گیری.",
            "${progress.doneSessions} of ${progress.targetSessions} sessions done, but only" +
                " ${progress.scoredSessions} scored sessions against the" +
                " ${GoalEngine.MIN_SCORED_SESSIONS_FOR_WEEK_TREND} needed; below that, \"on track\"" +
                " is a guess rather than a measurement."
        )
    }

    /** The rule itself, printed so a green week is never mistaken for a lucky one. */
    fun scoredGateNote(): BilingualText = BilingualText(
        "برای سبز شدن، ${fa(GoalEngine.MIN_SCORED_SESSIONS_FOR_WEEK_TREND)} جلسهٔ سنجیده در هفته لازم است." +
            " تمرین آزاد شمرده می‌شود ولی سنجیده نمی‌شود.",
        "Turning the week green takes ${GoalEngine.MIN_SCORED_SESSIONS_FOR_WEEK_TREND} scored sessions." +
            " Free practice counts as practice, not as a measurement."
    )

    // ── momentum ────────────────────────────────────────────────────────────────────────────

    fun levelLine(level: Momentum.Level): BilingualText = BilingualText(
        "سطح ${fa(level.index)} · ${fa(level.intoLevelXp)} از ${fa(level.levelSpanXp)} امتیاز این سطح",
        "Level ${level.index} · ${level.intoLevelXp} of ${level.levelSpanXp} XP this level"
    )

    /**
     * What XP is, said plainly, because a number nobody can explain is a number nobody should trust.
     */
    fun xpDefinition(): BilingualText = BilingualText(
        "امتیاز فقط با رویداد داده می‌شود: هر جلسهٔ سنجیده ${fa(Momentum.XP_SCORED_SESSION)}،" +
            " هر مرحلهٔ پاک‌شده ${fa(Momentum.XP_STAGE_CLEAR)}، هر دروازه ${fa(Momentum.XP_GATE_CLEAR)}." +
            " دقت و سرعت هرگز ضریب امتیاز نیستند.",
        "XP is paid per event: ${Momentum.XP_SCORED_SESSION} per scored session," +
            " ${Momentum.XP_STAGE_CLEAR} per cleared stage, ${Momentum.XP_GATE_CLEAR} per gate." +
            " Accuracy and speed are never multipliers."
    )

    fun practicePaysNothing(): BilingualText = BilingualText(
        "تمرین آزاد صفر امتیاز دارد — به تعریف، نه با تنظیم.",
        "Free practice pays zero XP — by definition, not by tuning."
    )

    /** The receipt, written out. Practice is named as practice, not as a run that paid nothing. */
    fun receipt(receipt: Momentum.Receipt): BilingualText {
        if (!receipt.scored) {
            return BilingualText(
                "تمرین آزاد: صفر امتیاز — به تعریف. آنچه در این جلسه دیدی، سنجیده نمی‌شود.",
                "Practice: zero XP — by definition. What you saw in this run is not a measurement."
            )
        }
        val parts = receipt.lines.joinToString(" · ") { line ->
            val label = when (line.event) {
                Momentum.Receipt.Event.SCORED_SESSION -> "جلسهٔ سنجیده"
                Momentum.Receipt.Event.FRONTIER -> "مرحلهٔ باز"
                Momentum.Receipt.Event.STAGE_CLEARED -> "مرحلهٔ پاک‌شده"
                Momentum.Receipt.Event.GATE_CLEARED -> "دروازه"
            }
            "$label +${fa(line.xp)}"
        }
        val partsEn = receipt.lines.joinToString(" · ") { line ->
            val label = when (line.event) {
                Momentum.Receipt.Event.SCORED_SESSION -> "scored session"
                Momentum.Receipt.Event.FRONTIER -> "open stage"
                Momentum.Receipt.Event.STAGE_CLEARED -> "stage cleared"
                Momentum.Receipt.Event.GATE_CLEARED -> "gate"
            }
            "$label +${line.xp}"
        }
        return BilingualText(
            "امتیاز این جلسه: $parts — جمع ${fa(receipt.total)}",
            "XP this session: $parts — total ${receipt.total}"
        )
    }

    fun league(league: Momentum.PersonalLeague): BilingualText = when (league.band) {
        Momentum.LeagueBand.BASELINE -> BilingualText(
            "لیگ شخصی پس از ${fa(Momentum.MIN_WEEKS_FOR_LEAGUE)} هفتهٔ ثبت‌شده باز می‌شود" +
                " (اکنون ${fa(league.weeksOfHistory)} هفته). این لیگ فقط با هفته‌های خودت مقایسه می‌شود.",
            "The personal league opens after ${Momentum.MIN_WEEKS_FOR_LEAGUE} recorded weeks" +
                " (${league.weeksOfHistory} so far). It compares you only with your own past weeks."
        )
        Momentum.LeagueBand.QUIET -> BilingualText(
            "این هفته ${fa(league.thisWeekXp)} امتیاز در برابر میانهٔ ${fa(league.medianXp)} امتیاز" +
                " هفته‌های خودت: هفتهٔ آرام‌تری است، و هفتهٔ آرام هم بخشی از برنامه است.",
            "This week ${league.thisWeekXp} XP against your own median week of ${league.medianXp}:" +
                " a quieter week, and a quieter week is part of the plan too."
        )
        Momentum.LeagueBand.USUAL -> BilingualText(
            "این هفته ${fa(league.thisWeekXp)} امتیاز در برابر میانهٔ ${fa(league.medianXp)} امتیاز" +
                " هفته‌های خودت: همان آهنگ همیشگی.",
            "This week ${league.thisWeekXp} XP against your own median week of ${league.medianXp}:" +
                " your usual pace."
        )
        Momentum.LeagueBand.STRONG -> BilingualText(
            "این هفته ${fa(league.thisWeekXp)} امتیاز، بالاتر از میانهٔ ${fa(league.medianXp)} امتیاز" +
                " هفته‌های خودت.",
            "This week ${league.thisWeekXp} XP, above your own median week of ${league.medianXp}."
        )
        Momentum.LeagueBand.RECORD -> BilingualText(
            "این هفته ${fa(league.thisWeekXp)} امتیاز — بهترین هفتهٔ ثبت‌شده تا امروز",
            "This week ${league.thisWeekXp} XP — your best recorded week so far"
        )
    }

    fun leagueFooter(): BilingualText = BilingualText(
        "بدون سرور، بدون بازیکن دیگر: مقایسه فقط با هفته‌های گذشتهٔ خودت است.",
        "No server, no other players: the comparison is only with your own previous weeks."
    )

    fun badgeTitle(badge: Momentum.Badge): BilingualText = when (badge) {
        Momentum.Badge.FIRST_SCORED_SESSION -> BilingualText("نخستین جلسهٔ سنجیده", "First scored session")
        Momentum.Badge.FIRST_CLEAR -> BilingualText("نخستین مرحلهٔ پاک‌شده", "First stage cleared")
        Momentum.Badge.FIRST_GATE -> BilingualText("نخستین دروازه", "First gate")
        Momentum.Badge.TEN_SCORED_SESSIONS -> BilingualText("ده جلسهٔ سنجیده", "Ten scored sessions")
        Momentum.Badge.TWENTY_FIVE_SCORED_SESSIONS -> BilingualText("بیست‌وپنج جلسهٔ سنجیده", "Twenty-five scored sessions")
        Momentum.Badge.ONE_PHASE_COMPLETE -> BilingualText("یک فاز کامل", "One phase complete")
        Momentum.Badge.HALF_THE_PATH -> BilingualText("نیمهٔ مسیر", "Half the path")
        Momentum.Badge.FULL_PATH -> BilingualText("تمام مسیر ۳۶ مرحله", "The full 36-stage path")
        Momentum.Badge.A_WEEK_ON_PLAN -> BilingualText("یک هفته روی برنامه", "A week on plan")
    }
}
