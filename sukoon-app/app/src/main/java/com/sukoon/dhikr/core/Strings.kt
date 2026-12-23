package com.sukoon.dhikr.core

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.LayoutDirection

/**
 * All user-facing text lives here so language switching is deterministic,
 * offline, and fully testable (no runtime locale machinery).
 */
interface SukoonStrings {
    val languageCode: String
    val layoutDirection: LayoutDirection

    // App
    val appName: String
    val tagline: String

    // Navigation
    val navHome: String
    val navTasbih: String
    val navLibrary: String
    val navHistory: String
    val navSettings: String

    // Home
    val greetingMorning: String
    val greetingAfternoon: String
    val greetingEvening: String
    val greetingNight: String
    val todayCount: String
    val todayTime: String
    val currentStreak: String
    val streakDays: String
    val quickStart: String
    val quickStartHint: String
    val continueDhikr: String
    val activeGoals: String
    val noGoalsYet: String
    val createGoal: String
    val goalDone: String
    val weekTotal: String
    val monthTotal: String
    val allTime: String

    // Tasbih
    val tapToCount: String
    val targetLabel: String
    val roundLabel: String
    val roundsOf: String
    val freeCounting: String
    val undo: String
    val reset: String
    val resetConfirmTitle: String
    val resetConfirmBody: String
    val cancel: String
    val confirm: String
    val close: String
    val save: String
    val delete: String
    val edit: String
    val done: String
    val targetReachedTitle: String
    val targetReachedBody: String
    val roundComplete: String
    val sessionSaved: String
    val sessionRestored: String
    val chooseDhikr: String
    val customize: String
    val targetValue: String
    val roundsValue: String
    val noTarget: String
    val apply: String

    // Library
    val libraryTitle: String
    val searchHint: String
    val favorites: String
    val categoryAll: String
    val addCustom: String
    val customBadge: String
    val recommendedCount: String
    val noCount: String
    val source: String
    val meaning: String
    val translation: String
    val transliteration: String
    val deleteDhikrTitle: String
    val deleteDhikrBody: String
    val emptyLibrary: String
    val emptySearch: String
    val titleField: String
    val arabicField: String
    val requiredField: String
    val savedOk: String
    val deletedOk: String
    val startCounting: String

    // History
    val historyTitle: String
    val dailyTotals: String
    val last7: String
    val last30: String
    val sessions: String
    val perDhikr: String
    val goalHistory: String
    val clearHistory: String
    val clearHistoryTitle: String
    val clearHistoryBody: String
    val emptyHistory: String
    val count: String
    val duration: String
    val date: String
    val completedOn: String

    // Goals
    val goalsTitle: String
    val goalTitleField: String
    val goalTargetField: String
    val goalPeriod: String
    val periodDaily: String
    val periodWeekly: String
    val goalDhikrAny: String
    val goalEdit: String
    val goalNew: String
    val goalDeleteTitle: String
    val goalDeleteBody: String
    val goalProgressOf: String

    // Settings
    val settingsTitle: String
    val sectionAppearance: String
    val sectionFeedback: String
    val sectionCounter: String
    val sectionReminders: String
    val sectionData: String
    val sectionAbout: String
    val language: String
    val languageFa: String
    val languageEn: String
    val beadStyle: String
    val beadPearl: String
    val beadAmber: String
    val beadTeal: String
    val motionLevel: String
    val motionFull: String
    val motionSubtle: String
    val motionReduced: String
    val haptics: String
    val hapticsOff: String
    val hapticsLight: String
    val hapticsMedium: String
    val sound: String
    val soundOff: String
    val soundSoft: String
    val soundWood: String
    val volumeKeysCount: String
    val volumeKeysCountHint: String
    val reminders: String
    val remindersHint: String
    val quietHours: String
    val quietHoursHint: String
    val reminderPermissionNeeded: String
    val reminderGrant: String
    val addReminder: String
    val editReminder: String
    val reminderLabelField: String
    val reminderTimeField: String
    val reminderDays: String
    val daySun: String
    val dayMon: String
    val dayTue: String
    val dayWed: String
    val dayThu: String
    val dayFri: String
    val daySat: String
    val everyDay: String
    val reminderDeleteTitle: String
    val reminderDeleteBody: String
    val exportData: String
    val importData: String
    val importModeTitle: String
    val importMerge: String
    val importReplace: String
    val exportDone: String
    val importDone: String
    val importFailed: String
    val clearAllData: String
    val clearAllTitle: String
    val clearAllBody: String
    val clearAllDone: String
    val privacyTitle: String
    val privacyBody: String
    val versionLabel: String
    val diagnostics: String
    val offlineBadge: String

    // Common
    val ok: String
    val back: String
    val min: String
    val sec: String
    val hourShort: String
    val minuteShort: String
    val countUnit: String
    val totalLabel: String
}

class FaStrings : SukoonStrings {
    override val languageCode = "fa"
    override val layoutDirection = LayoutDirection.Rtl

    override val appName = "سکون"
    override val tagline = "تجربهٔ ناب ذکر و تسبیح"

    override val navHome = "خانه"
    override val navTasbih = "تسبیح"
    override val navLibrary = "کتابخانه"
    override val navHistory = "تاریخچه"
    override val navSettings = "تنظیمات"

    override val greetingMorning = "بامداد روشن"
    override val greetingAfternoon = "روز روشن"
    override val greetingEvening = "شامگاه آرام"
    override val greetingNight = "شب به‌خیر"
    override val todayCount = "ذکرهای امروز"
    override val todayTime = "زمان امروز"
    override val currentStreak = "پیوستگی"
    override val streakDays = "روز"
    override val quickStart = "شروع سریع"
    override val quickStartHint = "ذکر دلخواهت را برگزین و آغاز کن"
    override val continueDhikr = "ادامه"
    override val activeGoals = "اهداف فعال"
    override val noGoalsYet = "هنوز هدفی ثبت نشده است"
    override val createGoal = "هدف تازه"
    override val goalDone = "کامل شد"
    override val weekTotal = "این هفته"
    override val monthTotal = "این ماه"
    override val allTime = "در مجموع"

    override val tapToCount = "برای شمارش بزن"
    override val targetLabel = "هدف"
    override val roundLabel = "دور"
    override val roundsOf = "دور {n} از {total}"
    override val freeCounting = "شمارش آزاد"
    override val undo = "واگردان"
    override val reset = "پاک‌سازی"
    override val resetConfirmTitle = "شمارنده پاک شود؟"
    override val resetConfirmBody = "شمارش کنونی به صفر بازمی‌گردد. تاریخچهٔ تو دست‌نخورده می‌ماند."
    override val cancel = "انصراف"
    override val confirm = "تأیید"
    override val close = "بستن"
    override val save = "ذخیره"
    override val delete = "حذف"
    override val edit = "ویرایش"
    override val done = "تمام"
    override val targetReachedTitle = "هدف کامل شد"
    override val targetReachedBody = "ماشاءالله — ذکر امروزت به پایان رسید."
    override val roundComplete = "دور کامل شد"
    override val sessionSaved = "نشست ذخیره شد"
    override val sessionRestored = "شمارش پیشین بازیابی شد"
    override val chooseDhikr = "انتخاب ذکر"
    override val customize = "سفارشی‌سازی"
    override val targetValue = "مقدار هدف"
    override val roundsValue = "تعداد دور"
    override val noTarget = "بدون هدف"
    override val apply = "اعمال"

    override val libraryTitle = "کتابخانهٔ ذکر"
    override val searchHint = "جستجو در ذکرها…"
    override val favorites = "برگزیده‌ها"
    override val categoryAll = "همه"
    override val addCustom = "ذکر تازه"
    override val customBadge = "سفارشی"
    override val recommendedCount = "شمار پیشنهادی"
    override val noCount = "آزاد"
    override val source = "منبع"
    override val meaning = "معنی"
    override val translation = "ترجمه"
    override val transliteration = "آوانگاری"
    override val deleteDhikrTitle = "این ذکر حذف شود؟"
    override val deleteDhikrBody = "ذکرهای سفارشی برای همیشه حذف می‌شوند."
    override val emptyLibrary = "کتابخانه خالی است"
    override val emptySearch = "چیزی یافت نشد"
    override val titleField = "عنوان"
    override val arabicField = "متن عربی"
    override val requiredField = "این بخش لازم است"
    override val savedOk = "ذخیره شد"
    override val deletedOk = "حذف شد"
    override val startCounting = "شروع شمارش"

    override val historyTitle = "تاریخچه"
    override val dailyTotals = "مجموع روزانه"
    override val last7 = "۷ روز"
    override val last30 = "۳۰ روز"
    override val sessions = "نشست‌ها"
    override val perDhikr = "به تفکیک ذکر"
    override val goalHistory = "پیشینهٔ اهداف"
    override val clearHistory = "پاک‌کردن تاریخچه"
    override val clearHistoryTitle = "تاریخچه پاک شود؟"
    override val clearHistoryBody = "همهٔ نشست‌ها و آمار حذف می‌شوند. این کار بازگشت‌پذیر نیست."
    override val emptyHistory = "هنوز نشستی ثبت نشده است"
    override val count = "تعداد"
    override val duration = "مدت"
    override val date = "تاریخ"
    override val completedOn = "تکمیل در"

    override val goalsTitle = "اهداف"
    override val goalTitleField = "عنوان هدف"
    override val goalTargetField = "تعداد هدف"
    override val goalPeriod = "بازه"
    override val periodDaily = "روزانه"
    override val periodWeekly = "هفتگی"
    override val goalDhikrAny = "همهٔ ذکرها"
    override val goalEdit = "ویرایش هدف"
    override val goalNew = "هدف تازه"
    override val goalDeleteTitle = "هدف حذف شود؟"
    override val goalDeleteBody = "پیشینهٔ این هدف نیز پاک می‌شود."
    override val goalProgressOf = "{done} از {total}"

    override val settingsTitle = "تنظیمات"
    override val sectionAppearance = "نمای ظاهری"
    override val sectionFeedback = "بازخورد"
    override val sectionCounter = "شمارنده"
    override val sectionReminders = "یادآورها"
    override val sectionData = "داده‌ها"
    override val sectionAbout = "درباره"
    override val language = "زبان"
    override val languageFa = "فارسی"
    override val languageEn = "English"
    override val beadStyle = "جنس دانه‌ها"
    override val beadPearl = "مرواریدی"
    override val beadAmber = "کهربایی"
    override val beadTeal = "فیروزه‌ای"
    override val motionLevel = "شدت پویانمایی"
    override val motionFull = "کامل"
    override val motionSubtle = "ملایم"
    override val motionReduced = "کاهش‌یافته"
    override val haptics = "لرزش"
    override val hapticsOff = "خاموش"
    override val hapticsLight = "سبک"
    override val hapticsMedium = "متوسط"
    override val sound = "صدا"
    override val soundOff = "خاموش"
    override val soundSoft = "نرم"
    override val soundWood = "چوبی"
    override val volumeKeysCount = "شمارش با کلیدهای صدا"
    override val volumeKeysCountHint = "کلید افزایش صدا = ذکر، کاهش = واگردان"
    override val reminders = "یادآورها"
    override val remindersHint = "زمان‌های دلخواه برای ذکر روزانه"
    override val quietHours = "ساعت سکوت"
    override val quietHoursHint = "در این بازه یادآوری فرستاده نمی‌شود"
    override val reminderPermissionNeeded = "برای یادآوری، اجازهٔ اعلان لازم است"
    override val reminderGrant = "دادن اجازه"
    override val addReminder = "یادآور تازه"
    override val editReminder = "ویرایش یادآور"
    override val reminderLabelField = "عنوان"
    override val reminderTimeField = "ساعت"
    override val reminderDays = "روزها"
    override val daySun = "ی"
    override val dayMon = "د"
    override val dayTue = "س"
    override val dayWed = "چ"
    override val dayThu = "پ"
    override val dayFri = "ج"
    override val daySat = "ش"
    override val everyDay = "هر روز"
    override val reminderDeleteTitle = "یادآور حذف شود؟"
    override val reminderDeleteBody = "زمان‌بندی این یادآور لغو می‌شود."
    override val exportData = "برون‌بری داده‌ها"
    override val importData = "درون‌ریزی پشتیبان"
    override val importModeTitle = "شیوهٔ درون‌ریزی"
    override val importMerge = "ادغام با داده‌های کنونی"
    override val importReplace = "جایگزینی کامل"
    override val exportDone = "پشتیبان ذخیره شد"
    override val importDone = "درون‌ریزی انجام شد"
    override val importFailed = "پشتیبان نامعتبر است"
    override val clearAllData = "پاک‌کردن همهٔ داده‌ها"
    override val clearAllTitle = "همه‌چیز پاک شود؟"
    override val clearAllBody = "ذکرها، نشست‌ها، اهداف و تنظیمات برای همیشه حذف می‌شوند."
    override val clearAllDone = "همهٔ داده‌ها پاک شد"
    override val privacyTitle = "حریم خصوصی"
    override val privacyBody = "سکون کاملاً آفلاین است؛ هیچ داده‌ای از دستگاهت خارج نمی‌شود، هیچ حسابی لازم نیست و هیچ پیگیری یا تبلیغی در کار نیست. همه‌چیز روی همین دستگاه می‌ماند."
    override val versionLabel = "نسخه"
    override val diagnostics = "اطلاعات فنی"
    override val offlineBadge = "کاملاً آفلاین"

    override val ok = "باشه"
    override val back = "بازگشت"
    override val min = "دقیقه"
    override val sec = "ثانیه"
    override val hourShort = "ساعت"
    override val minuteShort = "دقیقه"
    override val countUnit = "بار"
    override val totalLabel = "مجموع"
}

class EnStrings : SukoonStrings {
    override val languageCode = "en"
    override val layoutDirection = LayoutDirection.Ltr

    override val appName = "SUKOON"
    override val tagline = "A pure digital dhikr experience"

    override val navHome = "Home"
    override val navTasbih = "Tasbih"
    override val navLibrary = "Library"
    override val navHistory = "History"
    override val navSettings = "Settings"

    override val greetingMorning = "Bright morning"
    override val greetingAfternoon = "Bright day"
    override val greetingEvening = "Calm evening"
    override val greetingNight = "Peaceful night"
    override val todayCount = "Today's dhikr"
    override val todayTime = "Today's time"
    override val currentStreak = "Streak"
    override val streakDays = "days"
    override val quickStart = "Quick start"
    override val quickStartHint = "Choose a dhikr and begin"
    override val continueDhikr = "Continue"
    override val activeGoals = "Active goals"
    override val noGoalsYet = "No goals yet"
    override val createGoal = "New goal"
    override val goalDone = "Done"
    override val weekTotal = "This week"
    override val monthTotal = "This month"
    override val allTime = "All time"

    override val tapToCount = "Tap to count"
    override val targetLabel = "Target"
    override val roundLabel = "Round"
    override val roundsOf = "Round {n} of {total}"
    override val freeCounting = "Free counting"
    override val undo = "Undo"
    override val reset = "Reset"
    override val resetConfirmTitle = "Reset the counter?"
    override val resetConfirmBody = "The current count returns to zero. Your history stays untouched."
    override val cancel = "Cancel"
    override val confirm = "Confirm"
    override val close = "Close"
    override val save = "Save"
    override val delete = "Delete"
    override val edit = "Edit"
    override val done = "Done"
    override val targetReachedTitle = "Target complete"
    override val targetReachedBody = "Mashallah — today's dhikr is complete."
    override val roundComplete = "Round complete"
    override val sessionSaved = "Session saved"
    override val sessionRestored = "Previous count restored"
    override val chooseDhikr = "Choose dhikr"
    override val customize = "Customize"
    override val targetValue = "Target value"
    override val roundsValue = "Number of rounds"
    override val noTarget = "No target"
    override val apply = "Apply"

    override val libraryTitle = "Dhikr Library"
    override val searchHint = "Search dhikr…"
    override val favorites = "Favorites"
    override val categoryAll = "All"
    override val addCustom = "New dhikr"
    override val customBadge = "Custom"
    override val recommendedCount = "Recommended count"
    override val noCount = "Free"
    override val source = "Source"
    override val meaning = "Meaning"
    override val translation = "Translation"
    override val transliteration = "Transliteration"
    override val deleteDhikrTitle = "Delete this dhikr?"
    override val deleteDhikrBody = "Custom dhikrs are deleted permanently."
    override val emptyLibrary = "The library is empty"
    override val emptySearch = "Nothing found"
    override val titleField = "Title"
    override val arabicField = "Arabic text"
    override val requiredField = "This field is required"
    override val savedOk = "Saved"
    override val deletedOk = "Deleted"
    override val startCounting = "Start counting"

    override val historyTitle = "History"
    override val dailyTotals = "Daily totals"
    override val last7 = "7 days"
    override val last30 = "30 days"
    override val sessions = "Sessions"
    override val perDhikr = "By dhikr"
    override val goalHistory = "Goal history"
    override val clearHistory = "Clear history"
    override val clearHistoryTitle = "Clear history?"
    override val clearHistoryBody = "All sessions and statistics are removed. This cannot be undone."
    override val emptyHistory = "No sessions recorded yet"
    override val count = "Count"
    override val duration = "Duration"
    override val date = "Date"
    override val completedOn = "Completed on"

    override val goalsTitle = "Goals"
    override val goalTitleField = "Goal title"
    override val goalTargetField = "Target count"
    override val goalPeriod = "Period"
    override val periodDaily = "Daily"
    override val periodWeekly = "Weekly"
    override val goalDhikrAny = "All dhikrs"
    override val goalEdit = "Edit goal"
    override val goalNew = "New goal"
    override val goalDeleteTitle = "Delete goal?"
    override val goalDeleteBody = "This goal's progress is removed too."
    override val goalProgressOf = "{done} of {total}"

    override val settingsTitle = "Settings"
    override val sectionAppearance = "Appearance"
    override val sectionFeedback = "Feedback"
    override val sectionCounter = "Counter"
    override val sectionReminders = "Reminders"
    override val sectionData = "Data"
    override val sectionAbout = "About"
    override val language = "Language"
    override val languageFa = "فارسی"
    override val languageEn = "English"
    override val beadStyle = "Bead style"
    override val beadPearl = "Pearl"
    override val beadAmber = "Amber"
    override val beadTeal = "Teal"
    override val motionLevel = "Animation intensity"
    override val motionFull = "Full"
    override val motionSubtle = "Subtle"
    override val motionReduced = "Reduced"
    override val haptics = "Vibration"
    override val hapticsOff = "Off"
    override val hapticsLight = "Light"
    override val hapticsMedium = "Medium"
    override val sound = "Sound"
    override val soundOff = "Off"
    override val soundSoft = "Soft"
    override val soundWood = "Wood"
    override val volumeKeysCount = "Count with volume keys"
    override val volumeKeysCountHint = "Volume up = dhikr, volume down = undo"
    override val reminders = "Reminders"
    override val remindersHint = "Your times for daily dhikr"
    override val quietHours = "Quiet hours"
    override val quietHoursHint = "No reminders are delivered in this window"
    override val reminderPermissionNeeded = "Notification permission is needed for reminders"
    override val reminderGrant = "Grant permission"
    override val addReminder = "New reminder"
    override val editReminder = "Edit reminder"
    override val reminderLabelField = "Label"
    override val reminderTimeField = "Time"
    override val reminderDays = "Days"
    override val daySun = "S"
    override val dayMon = "M"
    override val dayTue = "T"
    override val dayWed = "W"
    override val dayThu = "T"
    override val dayFri = "F"
    override val daySat = "S"
    override val everyDay = "Every day"
    override val reminderDeleteTitle = "Delete reminder?"
    override val reminderDeleteBody = "This reminder's schedule is cancelled."
    override val exportData = "Export data"
    override val importData = "Import backup"
    override val importModeTitle = "Import mode"
    override val importMerge = "Merge with current data"
    override val importReplace = "Replace everything"
    override val exportDone = "Backup saved"
    override val importDone = "Import complete"
    override val importFailed = "Invalid backup file"
    override val clearAllData = "Clear all data"
    override val clearAllTitle = "Erase everything?"
    override val clearAllBody = "Dhikrs, sessions, goals and settings are deleted permanently."
    override val clearAllDone = "All data erased"
    override val privacyTitle = "Privacy"
    override val privacyBody = "SUKOON works fully offline. Nothing ever leaves your device, no account is needed, and there are no trackers or ads. Everything stays on this device."
    override val versionLabel = "Version"
    override val diagnostics = "Diagnostics"
    override val offlineBadge = "Fully offline"

    override val ok = "OK"
    override val back = "Back"
    override val min = "min"
    override val sec = "sec"
    override val hourShort = "h"
    override val minuteShort = "m"
    override val countUnit = "×"
    override val totalLabel = "Total"
}

val LocalSukoonStrings = compositionLocalOf<SukoonStrings> { FaStrings() }

fun stringsFor(code: String): SukoonStrings = if (code == "en") EnStrings() else FaStrings()
