package ir.hadaf.domain.metrics

import ir.hadaf.domain.model.EvidenceLevel
import ir.hadaf.domain.model.EvidenceLevel.E1
import ir.hadaf.domain.model.EvidenceLevel.E2
import ir.hadaf.domain.model.EvidenceLevel.E3
import ir.hadaf.domain.model.EvidenceLevel.E4

/**
 * The single source of truth for every number that HADAF shows.
 *
 * A screen asks the registry for a definition and prints the label, the unit, and the limitation
 * note from it. No composable hard-codes a unit or a "better/worse" arrow.
 */
object MetricRegistry {

    private val definitions: Map<MetricId, MetricDefinition> = buildMap {
        // ---------------------------------------------------------------- shared metrics

        put(
            MetricId.ACCURACY,
            MetricDefinition(
                id = MetricId.ACCURACY,
                definitionEn = "The share of scored trials in which the response was correct.",
                definitionFa = "سهم تلاش‌های امتیازدار که پاسخ در آن‌ها درست بوده است.",
                unit = MetricUnit.PERCENT,
                direction = MetricDirection.HIGHER_IS_BETTER,
                calculation = "accuracy = correct_trials / scored_trials * 100",
                dataSource = "TrialEvent.isCorrect over trials with status = VALID",
                minimumValidSamples = 10,
                limitationsEn = "A high value with a very fast response time can mean guessing. " +
                    "Read it together with the response time and the error count.",
                evidenceLevel = E1,
            ),
        )

        put(
            MetricId.MEDIAN_RESPONSE_TIME,
            MetricDefinition(
                id = MetricId.MEDIAN_RESPONSE_TIME,
                definitionEn = "The median time from stimulus onset to the first scored response.",
                definitionFa = "میانهٔ زمان از نمایش محرک تا نخستین پاسخ امتیازدار.",
                unit = MetricUnit.MILLISECOND,
                direction = MetricDirection.LOWER_IS_BETTER,
                calculation = "median(stimulusOnsetToResponseMicros) / 1000, over correct trials only",
                dataSource = "TrialEvent.responseMicros - TrialEvent.stimulusMicros",
                minimumValidSamples = 8,
                limitationsEn = "Display refresh rate, touch sampling rate, and Android scheduling " +
                    "add tens of milliseconds of error. HADAF does not claim laboratory timing accuracy.",
                evidenceLevel = E2,
            ),
        )

        put(
            MetricId.RESPONSE_TIME_CONSISTENCY,
            MetricDefinition(
                id = MetricId.RESPONSE_TIME_CONSISTENCY,
                definitionEn = "The spread of response times, as a coefficient of variation.",
                definitionFa = "پراکندگی زمان‌های پاسخ، به‌صورت ضریب تغییرات.",
                unit = MetricUnit.PERCENT,
                direction = MetricDirection.LOWER_IS_BETTER,
                calculation = "cv = standard_deviation(response_times) / mean(response_times) * 100",
                dataSource = "TrialEvent.responseMicros for correct trials",
                minimumValidSamples = 8,
                limitationsEn = "A low value is not always good: a rushed, uniformly wrong responder " +
                    "can also be consistent. Compare with accuracy.",
                evidenceLevel = E3,
            ),
        )

        put(
            MetricId.VALID_TRIALS,
            MetricDefinition(
                id = MetricId.VALID_TRIALS,
                definitionEn = "The number of trials that passed every data check.",
                definitionFa = "شمار تلاش‌هایی که همهٔ بررسی‌های داده را گذراندند.",
                unit = MetricUnit.COUNT,
                direction = MetricDirection.NEUTRAL,
                calculation = "count(trials where status = VALID)",
                dataSource = "TrialEvent.status",
                minimumValidSamples = 0,
                limitationsEn = "Excluded trials are reported separately. HADAF never deletes them " +
                    "from the raw store, so a user can inspect why a trial was excluded.",
                evidenceLevel = E1,
            ),
        )

        put(
            MetricId.EXCLUDED_TRIALS,
            MetricDefinition(
                id = MetricId.EXCLUDED_TRIALS,
                definitionEn = "The number of trials that were recorded but not scored.",
                definitionFa = "شمار تلاش‌هایی که ثبت شدند ولی امتیاز نگرفتند.",
                unit = MetricUnit.COUNT,
                direction = MetricDirection.NEUTRAL,
                calculation = "count(trials where status != VALID)",
                dataSource = "TrialEvent.status and TrialEvent.exclusionReason",
                minimumValidSamples = 0,
                limitationsEn = "A session with many excluded trials gives a less trustworthy result. " +
                    "The results screen warns when the exclusion rate passes 20 percent.",
                evidenceLevel = E1,
            ),
        )

        put(
            MetricId.SESSION_DURATION,
            MetricDefinition(
                id = MetricId.SESSION_DURATION,
                definitionEn = "The time from session start to the last recorded event.",
                definitionFa = "زمان از آغاز جلسه تا آخرین رویداد ثبت‌شده.",
                unit = MetricUnit.SECOND,
                direction = MetricDirection.NEUTRAL,
                calculation = "lastEventMicros - sessionStartMicros, pauses subtracted",
                dataSource = "TrialEvent.eventMicros",
                minimumValidSamples = 0,
                limitationsEn = "Interrupted sessions report the duration of the valid part only.",
                evidenceLevel = E1,
            ),
        )

        put(
            MetricId.DIFFICULTY_LEVEL,
            MetricDefinition(
                id = MetricId.DIFFICULTY_LEVEL,
                definitionEn = "The difficulty level that the session ran at.",
                definitionFa = "سطح دشواری که جلسه در آن اجرا شد.",
                unit = MetricUnit.STANDARD_UNIT,
                direction = MetricDirection.NEUTRAL,
                calculation = "ExerciseSession.difficultyLevel, set before the first trial",
                dataSource = "ExerciseSession.difficultyLevel",
                minimumValidSamples = 0,
                limitationsEn = "Levels are ordered but not equally spaced. Level 4 is not " +
                    "twice as hard as level 2. Do not average levels across exercises.",
                evidenceLevel = E1,
            ),
        )

        // ---------------------------------------------------------------- VISION

        put(
            MetricId.D_PRIME,
            MetricDefinition(
                id = MetricId.D_PRIME,
                definitionEn = "Sensitivity: the separation between the signal and the noise responses.",
                definitionFa = "حساسیت: فاصلهٔ پاسخ به سیگنال از پاسخ به نوفه.",
                unit = MetricUnit.STANDARD_UNIT,
                direction = MetricDirection.HIGHER_IS_BETTER,
                calculation = "d' = z(hit_rate) - z(false_alarm_rate), with a log-linear 0.5 correction",
                dataSource = "TrialEvent outcome counts (hit, miss, false alarm, correct rejection)",
                minimumValidSamples = 20,
                limitationsEn = "The value depends on the task design and the target prevalence. " +
                    "Values from different exercises are not comparable.",
                evidenceLevel = E2,
            ),
        )

        put(
            MetricId.CRITERION,
            MetricDefinition(
                id = MetricId.CRITERION,
                definitionEn = "Response bias: where the person placed the yes/no boundary.",
                definitionFa = "سوگیری پاسخ: جای مرز بله/نه در تصمیم فرد.",
                unit = MetricUnit.STANDARD_UNIT,
                direction = MetricDirection.NEUTRAL,
                calculation = "c = -0.5 * (z(hit_rate) + z(false_alarm_rate))",
                dataSource = "TrialEvent outcome counts",
                minimumValidSamples = 20,
                limitationsEn = "A negative value means a liberal responder. Neither direction is " +
                    "better on its own; it depends on the cost of a miss in the task.",
                evidenceLevel = E2,
            ),
        )

        put(
            MetricId.MISSED_TARGETS,
            MetricDefinition(
                id = MetricId.MISSED_TARGETS,
                definitionEn = "Trials where a target was present and the user did not select it.",
                definitionFa = "تلاش‌هایی که هدف حاضر بود و کاربر آن را انتخاب نکرد.",
                unit = MetricUnit.COUNT,
                direction = MetricDirection.LOWER_IS_BETTER,
                calculation = "count(trials where targetPresent = true and selected = false)",
                dataSource = "TrialEvent.targetPresent, TrialEvent.selected",
                minimumValidSamples = 10,
                limitationsEn = "Under a response deadline, some misses are caused by the deadline " +
                    "and not by a failure to see the target.",
                evidenceLevel = E1,
            ),
        )

        put(
            MetricId.FALSE_ALARMS,
            MetricDefinition(
                id = MetricId.FALSE_ALARMS,
                definitionEn = "Trials where no target was present and the user selected something.",
                definitionFa = "تلاش‌هایی که هدفی حاضر نبود و کاربر چیزی را انتخاب کرد.",
                unit = MetricUnit.COUNT,
                direction = MetricDirection.LOWER_IS_BETTER,
                calculation = "count(trials where targetPresent = false and selected = true)",
                dataSource = "TrialEvent.targetPresent, TrialEvent.selected",
                minimumValidSamples = 10,
                limitationsEn = "A false alarm within a multi-item display can also be a mis-touch. " +
                    "HADAF records the touched item, so the pattern can be inspected.",
                evidenceLevel = E1,
            ),
        )

        put(
            MetricId.SEARCH_SLOPE,
            MetricDefinition(
                id = MetricId.SEARCH_SLOPE,
                definitionEn = "The growth of response time per additional display item.",
                definitionFa = "افزایش زمان پاسخ به‌ازای هر آیتم بیشتر در نمایش.",
                unit = MetricUnit.MILLISECOND,
                direction = MetricDirection.LOWER_IS_BETTER,
                calculation = "slope of a least-squares line: response_time ~ set_size",
                dataSource = "TrialEvent.setSize and TrialEvent.responseMicros",
                minimumValidSamples = 24,
                limitationsEn = "Needs at least three set sizes with several trials each. HADAF hides " +
                    "the value when the fit is too weak, instead of printing a noisy number.",
                evidenceLevel = E3,
            ),
        )

        // ---------------------------------------------------------------- TYPE

        put(
            MetricId.GROSS_WPM,
            MetricDefinition(
                id = MetricId.GROSS_WPM,
                definitionEn = "Typing speed including every character, right or wrong.",
                definitionFa = "سرعت تایپ با احتساب همهٔ نویسه‌ها، درست یا نادرست.",
                unit = MetricUnit.WORDS_PER_MINUTE,
                direction = MetricDirection.HIGHER_IS_BETTER,
                calculation = "(typed_characters / 5) / (active_seconds / 60)",
                dataSource = "KeyboardEvent stream and session active time",
                minimumValidSamples = 20,
                limitationsEn = "A gross value can be inflated by fast, wrong typing. HADAF always " +
                    "shows it next to character accuracy.",
                evidenceLevel = E2,
            ),
        )

        put(
            MetricId.NET_WPM,
            MetricDefinition(
                id = MetricId.NET_WPM,
                definitionEn = "Typing speed after uncorrected errors are subtracted.",
                definitionFa = "سرعت تایپ پس از کسر خطاهای اصلاح‌نشده.",
                unit = MetricUnit.WORDS_PER_MINUTE,
                direction = MetricDirection.HIGHER_IS_BETTER,
                calculation = "(correct_characters / 5) / (active_seconds / 60)",
                dataSource = "Final aligned text comparison",
                minimumValidSamples = 20,
                limitationsEn = "Uses the final text, so a correction made at the end of the session " +
                    "still costs the time it took.",
                evidenceLevel = E2,
            ),
        )

        put(
            MetricId.CHARACTERS_PER_MINUTE,
            MetricDefinition(
                id = MetricId.CHARACTERS_PER_MINUTE,
                definitionEn = "Characters typed per minute of active time.",
                definitionFa = "نویسه‌های تایپ‌شده در هر دقیقهٔ زمان فعال.",
                unit = MetricUnit.CHARACTERS_PER_MINUTE,
                direction = MetricDirection.HIGHER_IS_BETTER,
                calculation = "typed_characters / (active_seconds / 60)",
                dataSource = "KeyboardEvent stream",
                minimumValidSamples = 20,
                limitationsEn = "Longer for Persian than for English at the same word speed, because " +
                    "Persian words contain more characters. Never compare across languages.",
                evidenceLevel = E2,
            ),
        )

        put(
            MetricId.CHARACTER_ACCURACY,
            MetricDefinition(
                id = MetricId.CHARACTER_ACCURACY,
                definitionEn = "Correct characters divided by the characters of the target text.",
                definitionFa = "نویسه‌های درست تقسیم بر نویسه‌های متن هدف.",
                unit = MetricUnit.PERCENT,
                direction = MetricDirection.HIGHER_IS_BETTER,
                calculation = "correct_aligned_characters / target_characters * 100",
                dataSource = "Levenshtein alignment of final text against target text",
                minimumValidSamples = 20,
                limitationsEn = "Counts the final text only. Corrected errors do not reduce this " +
                    "value, but they do reduce speed.",
                evidenceLevel = E1,
            ),
        )

        put(
            MetricId.CORRECT_CHARACTERS,
            MetricDefinition(
                id = MetricId.CORRECT_CHARACTERS,
                definitionEn = "Characters that match the target after alignment.",
                definitionFa = "نویسه‌هایی که پس از هم‌ترازی با متن هدف مطابق‌اند.",
                unit = MetricUnit.COUNT,
                direction = MetricDirection.HIGHER_IS_BETTER,
                calculation = "count(alignment operations of type MATCH)",
                dataSource = "Levenshtein alignment",
                minimumValidSamples = 20,
                limitationsEn = "Uses normalized text, so a cosmetic difference does not count as an error.",
                evidenceLevel = E1,
            ),
        )

        put(
            MetricId.INCORRECT_CHARACTERS,
            MetricDefinition(
                id = MetricId.INCORRECT_CHARACTERS,
                definitionEn = "Characters present in the final text that do not match the target.",
                definitionFa = "نویسه‌هایی در متن نهایی که با متن هدف نمی‌خوانند.",
                unit = MetricUnit.COUNT,
                direction = MetricDirection.LOWER_IS_BETTER,
                calculation = "count(SUBSTITUTE) + count(INSERT) in the alignment",
                dataSource = "Levenshtein alignment",
                minimumValidSamples = 20,
                limitationsEn = "A single extra character shifts the alignment of a long word. " +
                    "HADAF reports the alignment so the user can see where it happened.",
                evidenceLevel = E1,
            ),
        )

        put(
            MetricId.CORRECTED_ERRORS,
            MetricDefinition(
                id = MetricId.CORRECTED_ERRORS,
                definitionEn = "Wrong keystrokes that the user removed with backspace.",
                definitionFa = "کلیدهای نادرستی که کاربر با پاک‌کردن حذف کرد.",
                unit = MetricUnit.COUNT,
                direction = MetricDirection.LOWER_IS_BETTER,
                calculation = "count(error events followed by a delete event within the same word)",
                dataSource = "KeyboardEvent stream",
                minimumValidSamples = 20,
                limitationsEn = "Depends on the keyboard application that the user installed. A " +
                    "keyboard with autocorrect can hide errors from HADAF.",
                evidenceLevel = E3,
            ),
        )

        put(
            MetricId.UNCORRECTED_ERRORS,
            MetricDefinition(
                id = MetricId.UNCORRECTED_ERRORS,
                definitionEn = "Errors that remain in the final text.",
                definitionFa = "خطاهایی که در متن نهایی باقی مانده‌اند.",
                unit = MetricUnit.COUNT,
                direction = MetricDirection.LOWER_IS_BETTER,
                calculation = "count(SUBSTITUTE) + count(INSERT) + count(DELETE) in final alignment",
                dataSource = "Levenshtein alignment",
                minimumValidSamples = 20,
                limitationsEn = "Counts edit operations, not misspelled words. One missing letter " +
                    "is one uncorrected error.",
                evidenceLevel = E1,
            ),
        )

        put(
            MetricId.RHYTHM_CONSISTENCY,
            MetricDefinition(
                id = MetricId.RHYTHM_CONSISTENCY,
                definitionEn = "Steadiness of the inter-keystroke interval.",
                definitionFa = "یکدستی فاصلهٔ زمانی میان کلیدها.",
                unit = MetricUnit.PERCENT,
                direction = MetricDirection.LOWER_IS_BETTER,
                calculation = "cv = sd(inter_keystroke_ms) / mean(inter_keystroke_ms) * 100",
                dataSource = "KeyboardEvent.eventMicros",
                minimumValidSamples = 30,
                limitationsEn = "Word boundaries create natural pauses. HADAF excludes the pause at a " +
                    "space from the calculation.",
                evidenceLevel = E3,
            ),
        )

        // ---------------------------------------------------------------- READ

        put(
            MetricId.READING_SPEED_WPM,
            MetricDefinition(
                id = MetricId.READING_SPEED_WPM,
                definitionEn = "Words read per minute of measured reading time.",
                definitionFa = "واژه‌های خوانده‌شده در هر دقیقهٔ زمان اندازه‌گیری‌شدهٔ خواندن.",
                unit = MetricUnit.WORDS_PER_MINUTE,
                direction = MetricDirection.HIGHER_IS_BETTER,
                calculation = "text_words / (reading_seconds / 60)",
                dataSource = "Reading start and reading end timestamps",
                minimumValidSamples = 1,
                limitationsEn = "Reported alone this value is not progress. Read it with comprehension: " +
                    "HADAF does not mark a faster session as better when comprehension falls.",
                evidenceLevel = E2,
            ),
        )

        put(
            MetricId.COMPREHENSION_ACCURACY,
            MetricDefinition(
                id = MetricId.COMPREHENSION_ACCURACY,
                definitionEn = "The share of comprehension questions answered correctly.",
                definitionFa = "سهم پرسش‌های درک مطلب که درست پاسخ داده شده‌اند.",
                unit = MetricUnit.PERCENT,
                direction = MetricDirection.HIGHER_IS_BETTER,
                calculation = "correct_answers / questions_asked * 100",
                dataSource = "ReadingQuestion responses",
                minimumValidSamples = 4,
                limitationsEn = "Four questions carry a large sampling error: one wrong answer is " +
                    "25 percentage points. HADAF shows the count of questions.",
                evidenceLevel = E2,
            ),
        )

        put(
            MetricId.RECALL_ACCURACY,
            MetricDefinition(
                id = MetricId.RECALL_ACCURACY,
                definitionEn = "The share of key ideas that the user reproduced without the text.",
                definitionFa = "سهم ایده‌های کلیدی که کاربر بدون متن بازگفت.",
                unit = MetricUnit.PERCENT,
                direction = MetricDirection.HIGHER_IS_BETTER,
                calculation = "matched_key_points / key_points * 100, matched by keyword sets",
                dataSource = "Recall response text and ReadingContent.keyPoints",
                minimumValidSamples = 3,
                limitationsEn = "Keyword matching measures whether an idea was mentioned, not how " +
                    "well it was expressed. HADAF does not score style.",
                evidenceLevel = E3,
            ),
        )

        put(
            MetricId.ALIGNED_READING_INDEX,
            MetricDefinition(
                id = MetricId.ALIGNED_READING_INDEX,
                definitionEn = "Reading speed multiplied by comprehension, as one honest number.",
                definitionFa = "سرعت خواندن ضربدر درک مطلب، به‌عنوان یک عدد صادقانه.",
                unit = MetricUnit.STANDARD_UNIT,
                direction = MetricDirection.HIGHER_IS_BETTER,
                calculation = "reading_wpm * comprehension_accuracy / 100",
                dataSource = "READING_SPEED_WPM and COMPREHENSION_ACCURACY of the same session",
                minimumValidSamples = 1,
                limitationsEn = "A derived index, not a validated psychometric score. It exists so " +
                    "that speed cannot rise while comprehension falls without the screen showing it.",
                evidenceLevel = E4,
            ),
        )

        // ---------------------------------------------------------------- BRAIN

        put(
            MetricId.SWITCH_COST,
            MetricDefinition(
                id = MetricId.SWITCH_COST,
                definitionEn = "The extra response time on trials where the task rule changed.",
                definitionFa = "زمان پاسخ اضافی در تلاش‌هایی که قاعدهٔ تکلیف عوض شد.",
                unit = MetricUnit.MILLISECOND,
                direction = MetricDirection.LOWER_IS_BETTER,
                calculation = "median_rt(switch trials) - median_rt(repeat trials)",
                dataSource = "TrialEvent.condition and TrialEvent.responseMicros",
                minimumValidSamples = 20,
                limitationsEn = "Depends on how predictable the switch is. HADAF uses a fixed " +
                    "proportion of switch trials per level and reports that proportion.",
                evidenceLevel = E2,
            ),
        )

        put(
            MetricId.FLANKER_COST,
            MetricDefinition(
                id = MetricId.FLANKER_COST,
                definitionEn = "The extra time needed when surrounding items conflict with the target.",
                definitionFa = "زمان اضافی لازم وقتی آیتم‌های اطراف با هدف تضاد دارند.",
                unit = MetricUnit.MILLISECOND,
                direction = MetricDirection.LOWER_IS_BETTER,
                calculation = "median_rt(incongruent) - median_rt(congruent), correct trials only",
                dataSource = "TrialEvent.condition and TrialEvent.responseMicros",
                minimumValidSamples = 16,
                limitationsEn = "A negative value is possible after a session with few trials. " +
                    "HADAF shows it as a negative number instead of hiding it, because hiding it " +
                    "would make the distribution look better than it is.",
                evidenceLevel = E2,
            ),
        )

        put(
            MetricId.WORKING_MEMORY_SPAN,
            MetricDefinition(
                id = MetricId.WORKING_MEMORY_SPAN,
                definitionEn = "The longest list that the user reproduced correctly.",
                definitionFa = "بلندترین فهرستی که کاربر درست بازتولید کرد.",
                unit = MetricUnit.COUNT,
                direction = MetricDirection.HIGHER_IS_BETTER,
                calculation = "max(sequence_length) over sequences with zero errors, stops after 2 failures",
                dataSource = "Sequence trials",
                minimumValidSamples = 6,
                limitationsEn = "A span measured with one modality, usually visual, does not transfer " +
                    "to the span of another modality.",
                evidenceLevel = E2,
            ),
        )

        put(
            MetricId.CALCULATION_ACCURACY,
            MetricDefinition(
                id = MetricId.CALCULATION_ACCURACY,
                definitionEn = "The share of mental arithmetic items answered correctly.",
                definitionFa = "سهم محاسبه‌های ذهنی که درست پاسخ داده شده‌اند.",
                unit = MetricUnit.PERCENT,
                direction = MetricDirection.HIGHER_IS_BETTER,
                calculation = "correct_items / items * 100",
                dataSource = "Arithmetic trials",
                minimumValidSamples = 10,
                limitationsEn = "Measuring arithmetic fluency is not measuring mathematical reasoning.",
                evidenceLevel = E3,
            ),
        )

        put(
            MetricId.SEQUENCE_LENGTH,
            MetricDefinition(
                id = MetricId.SEQUENCE_LENGTH,
                definitionEn = "The number of items in the longest correctly reproduced sequence.",
                definitionFa = "شمار آیتم‌های بلندترین دنبالهٔ درست بازتولیدشده.",
                unit = MetricUnit.COUNT,
                direction = MetricDirection.HIGHER_IS_BETTER,
                calculation = "length of the longest sequence with a perfect reproduction",
                dataSource = "Sequence trials",
                minimumValidSamples = 6,
                limitationsEn = "Serial order errors and item errors are different failures. HADAF " +
                    "records both, so a swapped pair is not reported as a lost item.",
                evidenceLevel = E2,
            ),
        )
    }

    fun definition(metric: MetricId): MetricDefinition =
        definitions[metric] ?: error("Metric ${metric.id} has no definition. Add it to MetricRegistry.")

    fun all(): List<MetricDefinition> = definitions.values.toList()

    fun forLaboratory(laboratory: ir.hadaf.domain.model.Laboratory): List<MetricDefinition> = when (laboratory) {
        ir.hadaf.domain.model.Laboratory.VISION -> listOf(
            MetricId.ACCURACY, MetricId.MEDIAN_RESPONSE_TIME, MetricId.D_PRIME, MetricId.CRITERION,
            MetricId.MISSED_TARGETS, MetricId.FALSE_ALARMS, MetricId.SEARCH_SLOPE,
        )

        ir.hadaf.domain.model.Laboratory.TYPE -> listOf(
            MetricId.GROSS_WPM, MetricId.NET_WPM, MetricId.CHARACTERS_PER_MINUTE,
            MetricId.CHARACTER_ACCURACY, MetricId.CORRECTED_ERRORS, MetricId.UNCORRECTED_ERRORS,
            MetricId.RHYTHM_CONSISTENCY,
        )

        ir.hadaf.domain.model.Laboratory.READ -> listOf(
            MetricId.READING_SPEED_WPM, MetricId.COMPREHENSION_ACCURACY, MetricId.RECALL_ACCURACY,
            MetricId.ALIGNED_READING_INDEX,
        )

        ir.hadaf.domain.model.Laboratory.BRAIN -> listOf(
            MetricId.ACCURACY, MetricId.MEDIAN_RESPONSE_TIME, MetricId.WORKING_MEMORY_SPAN,
            MetricId.SEQUENCE_LENGTH, MetricId.SWITCH_COST, MetricId.CALCULATION_ACCURACY,
        )
    }.map { definition(it) }
}
