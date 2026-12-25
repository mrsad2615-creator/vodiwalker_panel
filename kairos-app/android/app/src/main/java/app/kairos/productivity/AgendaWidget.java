package app.kairos.productivity;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * «امروز در یک نگاه»: the task the priority model picks, today's tasks, habits
 * and focus, and the reminders due in the next 24 hours. It only reads the
 * snapshot the app writes (KairosWidgetsPlugin); every tap just opens the app.
 */
final class AgendaWidget {
    private static final int[] HABIT_CHIPS = { R.id.agenda_habit_1, R.id.agenda_habit_2, R.id.agenda_habit_3, R.id.agenda_habit_4 };
    private static final int[] HABIT_ICONS = { R.id.agenda_habit_icon_1, R.id.agenda_habit_icon_2, R.id.agenda_habit_icon_3, R.id.agenda_habit_icon_4 };
    private static final int[] HABIT_NAMES = { R.id.agenda_habit_text_1, R.id.agenda_habit_text_2, R.id.agenda_habit_text_3, R.id.agenda_habit_text_4 };
    private static final int[] REMINDER_ROWS = { R.id.agenda_reminder_1, R.id.agenda_reminder_2, R.id.agenda_reminder_3 };
    private static final int[] REMINDER_TIMES = { R.id.agenda_reminder_time_1, R.id.agenda_reminder_time_2, R.id.agenda_reminder_time_3 };
    private static final int[] REMINDER_TITLES = { R.id.agenda_reminder_text_1, R.id.agenda_reminder_text_2, R.id.agenda_reminder_text_3 };

    private AgendaWidget() {}

    static void refresh(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, AgendaWidgetProvider.class));
        long now = System.currentTimeMillis();
        for (int id : ids) {
            Bundle options = manager.getAppWidgetOptions(id);
            // A home screen shows the widget at its maximum height in portrait and
            // its minimum in landscape; each orientation gets the rows that fit it.
            int landscape = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0);
            int portrait = Math.max(landscape, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, landscape));
            RemoteViews views = portrait == landscape
                    ? build(context, id, landscape, now)
                    : new RemoteViews(build(context, id, landscape, now), build(context, id, portrait, now));
            manager.updateAppWidget(id, views);
        }
    }

    static RemoteViews build(Context context, int widgetId, int heightDp, long now) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.agenda_widget);
        int[] plan = WidgetPolicy.agendaLayout(heightDp, context.getResources().getConfiguration().fontScale);
        views.setOnClickPendingIntent(R.id.agenda_root, open(context, "home", widgetId, 0));
        // The add button opens the app's form; a widget intent never writes.
        views.setOnClickPendingIntent(R.id.agenda_add, open(context, "create-task", widgetId, 1));
        views.setOnClickPendingIntent(R.id.agenda_next, open(context, "tasks", widgetId, 2));

        String stored = context.getSharedPreferences("kairos_widgets", Context.MODE_PRIVATE).getString("snapshot", "");
        JSONObject data = null;
        try { data = new JSONObject(stored); } catch (Exception ignored) { }
        JSONObject agenda = data == null ? null : data.optJSONObject("agenda");
        String today = day(now);
        if (data == null || agenda == null || !WidgetPolicy.fresh(data.optString("day"), today)) {
            views.setTextViewText(R.id.agenda_updated, "برای تازه‌سازی برنامه را باز کن");
            views.setViewVisibility(R.id.agenda_band, View.GONE);
            views.setTextViewText(R.id.agenda_next_title, "اطلاعات امروز هنوز همگام نشده است");
            views.setTextViewText(R.id.agenda_next_why, "با باز کردن برنامه، این ویجت تازه می‌شود");
            show(views, R.id.agenda_next_why, plan[0] == 1);
            views.setContentDescription(R.id.agenda_next, "اطلاعات امروز هنوز همگام نشده است. باز کردن وظایف");
            show(views, R.id.agenda_summary, false);
            show(views, R.id.agenda_stats, false);
            show(views, R.id.agenda_habits, false);
            show(views, R.id.agenda_reminders, false);
            return views;
        }

        long synced = data.optLong("updatedAt", 0L);
        views.setTextViewText(R.id.agenda_updated, synced > 0 && synced <= now + 60000L
                ? "آخرین همگام‌سازی " + WidgetPolicy.faDigits(clock(synced))
                : "برای تازه‌سازی برنامه را باز کن");
        boolean showTitles = data.optBoolean("showTitles", false);
        renderNext(views, agenda.optJSONObject("next"), showTitles, plan[0] == 1);

        int total = Math.max(0, data.optInt("todayTotal"));
        int done = Math.max(0, Math.min(total, data.optInt("todayDone")));
        int scheduled = Math.max(0, agenda.optInt("habitsScheduled"));
        int habitsDone = Math.max(0, Math.min(scheduled, agenda.optInt("habitsDone")));
        int focus = Math.max(0, agenda.optInt("focusMinutes"));
        int goal = Math.max(0, agenda.optInt("focusGoal"));
        String tasksText = total == 0 ? "—" : fa(done) + " از " + fa(total);
        String habitsText = scheduled == 0 ? "—" : fa(habitsDone) + " از " + fa(scheduled);
        String focusText = fa(focus) + " دقیقه";

        show(views, R.id.agenda_summary, plan[1] == 1);
        if (plan[1] == 1) views.setTextViewText(R.id.agenda_summary, "کار " + tasksText + "، عادت " + habitsText + "، تمرکز " + focusText);

        show(views, R.id.agenda_stats, plan[2] == 1);
        if (plan[2] == 1) {
            views.setTextViewText(R.id.agenda_stat_tasks_value, tasksText);
            views.setProgressBar(R.id.agenda_stat_tasks_bar, 100, WidgetPolicy.percent(done, total), false);
            views.setContentDescription(R.id.agenda_stat_tasks, "کارهای امروز: "
                    + (total == 0 ? "کاری ثبت نشده" : fa(done) + " از " + fa(total) + " انجام شد") + ". باز کردن وظایف");
            views.setOnClickPendingIntent(R.id.agenda_stat_tasks, open(context, "tasks", widgetId, 3));
            views.setTextViewText(R.id.agenda_stat_habits_value, habitsText);
            views.setProgressBar(R.id.agenda_stat_habits_bar, 100, WidgetPolicy.percent(habitsDone, scheduled), false);
            views.setContentDescription(R.id.agenda_stat_habits, "عادت‌های امروز: "
                    + (scheduled == 0 ? "برنامه‌ای نیست" : fa(habitsDone) + " از " + fa(scheduled) + " انجام شد") + ". باز کردن عادت‌ها");
            views.setOnClickPendingIntent(R.id.agenda_stat_habits, open(context, "habits", widgetId, 4));
            views.setTextViewText(R.id.agenda_stat_focus_value, focusText);
            views.setProgressBar(R.id.agenda_stat_focus_bar, 100, WidgetPolicy.percent(focus, goal), false);
            views.setContentDescription(R.id.agenda_stat_focus, "تمرکز امروز: " + focusText
                    + (goal > 0 ? " از هدف " + fa(goal) + " دقیقه" : "") + ". باز کردن تمرکز");
            views.setOnClickPendingIntent(R.id.agenda_stat_focus, open(context, "focus", widgetId, 5));
        }
        renderHabits(context, views, agenda, showTitles, plan[3], widgetId, habitsDone, scheduled);
        renderReminders(context, views, agenda, showTitles, plan[4], widgetId, now, today);
        return views;
    }

    private static void renderNext(RemoteViews views, JSONObject next, boolean showTitles, boolean showWhy) {
        show(views, R.id.agenda_next_why, showWhy);
        if (next == null) {
            views.setViewVisibility(R.id.agenda_band, View.GONE);
            views.setTextViewText(R.id.agenda_next_title, "کار بازی نمانده");
            views.setTextViewText(R.id.agenda_next_why, "برای افزودن کار تازه، + را لمس کن");
            views.setContentDescription(R.id.agenda_next, "کار بازی نمانده. باز کردن وظایف");
            return;
        }
        String band = WidgetPolicy.bandLabel(next.optString("band"));
        String title = showTitles ? next.optString("title", "") : "";
        if (title.isEmpty()) title = "کار بعدی آماده است";
        else if (next.optBoolean("sample")) title = title + " (نمونه)";
        String why = next.optString("why", "");
        views.setViewVisibility(R.id.agenda_band, View.VISIBLE);
        views.setTextViewText(R.id.agenda_band, band);
        views.setTextViewText(R.id.agenda_next_title, title);
        views.setTextViewText(R.id.agenda_next_why, why);
        views.setContentDescription(R.id.agenda_next, "کار بعدی، " + band + ": " + title
                + (why.isEmpty() ? "" : "؛ " + why) + ". باز کردن وظایف");
    }

    private static void renderHabits(Context context, RemoteViews views, JSONObject agenda, boolean showTitles, int rows,
                                     int widgetId, int done, int scheduled) {
        show(views, R.id.agenda_habits, rows > 0);
        if (rows == 0) return;
        views.setOnClickPendingIntent(R.id.agenda_habits, open(context, "habits", widgetId, 6));
        JSONArray habits = agenda.optJSONArray("habits");
        if (habits == null) habits = new JSONArray();
        int count = Math.min(habits.length(), HABIT_CHIPS.length);
        String note = scheduled == 0 ? "برای امروز عادتی برنامه‌ریزی نشده"
                : !showTitles ? "نام عادت‌ها در تنظیمات پنهان است"
                : count == 0 ? "برای دیدن عادت‌ها برنامه را باز کن" : "";
        boolean chips = note.isEmpty();
        views.setTextViewText(R.id.agenda_habits_note, note);
        show(views, R.id.agenda_habits_note, !chips);
        show(views, R.id.agenda_habits_a, chips);
        show(views, R.id.agenda_habits_b, chips && rows > 1 && count > 2);
        StringBuilder spoken = new StringBuilder("عادت‌های امروز، ")
                .append(scheduled == 0 ? "برنامه‌ای نیست" : fa(done) + " از " + fa(scheduled) + " انجام شد");
        for (int i = 0; i < HABIT_CHIPS.length; i++) {
            JSONObject habit = chips && i < count ? habits.optJSONObject(i) : null;
            if (habit == null) {
                // Invisible keeps the half width, so a single chip does not stretch.
                views.setViewVisibility(HABIT_CHIPS[i], View.INVISIBLE);
                continue;
            }
            String state = habit.optString("state", "open");
            String name = habit.optString("name", "") + (habit.optBoolean("sample") ? " (نمونه)" : "");
            views.setImageViewResource(HABIT_ICONS[i], habitIcon(state));
            views.setTextViewText(HABIT_NAMES[i], name);
            views.setViewVisibility(HABIT_CHIPS[i], View.VISIBLE);
            if (i < rows * 2) spoken.append("؛ ").append(name).append(" ").append(WidgetPolicy.habitStateLabel(state));
        }
        if (!chips) spoken.append("؛ ").append(note);
        views.setContentDescription(R.id.agenda_habits, spoken.append(". باز کردن عادت‌ها").toString());
    }

    private static void renderReminders(Context context, RemoteViews views, JSONObject agenda, boolean showTitles, int rows,
                                        int widgetId, long now, String today) {
        show(views, R.id.agenda_reminders, rows > 0);
        if (rows == 0) return;
        views.setOnClickPendingIntent(R.id.agenda_reminders, open(context, "reminders", widgetId, 7));
        boolean on = agenda.optBoolean("remindersOn", false);
        JSONArray list = agenda.optJSONArray("reminders");
        if (list == null) list = new JSONArray();
        int n = list.length();
        long[] times = new long[n];
        for (int i = 0; i < n; i++) {
            JSONObject row = list.optJSONObject(i);
            times[i] = row == null ? 0L : row.optLong("at", 0L);
        }
        // Times that passed since the last sync drop out here.
        int[] upcoming = on ? WidgetPolicy.upcoming(times, now, rows) : new int[0];
        StringBuilder spoken = new StringBuilder("یادآورهای پیش رو");
        for (int i = 0; i < REMINDER_ROWS.length; i++) {
            if (i >= upcoming.length) {
                views.setViewVisibility(REMINDER_ROWS[i], View.GONE);
                continue;
            }
            JSONObject row = list.optJSONObject(upcoming[i]);
            long at = times[upcoming[i]];
            String title = showTitles && row != null ? row.optString("title", "") : "";
            if (title.isEmpty()) title = WidgetPolicy.sourceLabel(row == null ? "" : row.optString("source"));
            String when = (day(at).equals(today) ? "" : "فردا ") + WidgetPolicy.faDigits(clock(at));
            views.setTextViewText(REMINDER_TIMES[i], when);
            views.setTextViewText(REMINDER_TITLES[i], title);
            views.setViewVisibility(REMINDER_ROWS[i], View.VISIBLE);
            spoken.append("؛ ").append(when).append(" ").append(title);
        }
        String note = !on ? "یادآورها در تنظیمات خاموش است"
                : upcoming.length == 0 ? "تا ۲۴ ساعت آینده یادآوری نیست" : "";
        views.setTextViewText(R.id.agenda_reminders_note, note);
        show(views, R.id.agenda_reminders_note, !note.isEmpty());
        views.setContentDescription(R.id.agenda_reminders,
                (note.isEmpty() ? spoken.toString() : "یادآورهای پیش رو: " + note) + ". باز کردن یادآورها");
    }

    private static int habitIcon(String state) {
        if ("done".equals(state)) return R.drawable.kw_ic_complete;
        if ("partial".equals(state)) return R.drawable.kw_ic_in_progress;
        if ("missed".equals(state)) return R.drawable.kw_ic_missed;
        return R.drawable.kw_ic_pending;
    }

    private static void show(RemoteViews views, int id, boolean visible) {
        views.setViewVisibility(id, visible ? View.VISIBLE : View.GONE);
    }

    private static String fa(long number) { return WidgetPolicy.faDigits(String.valueOf(number)); }

    private static String clock(long time) { return new SimpleDateFormat("HH:mm", Locale.US).format(new Date(time)); }

    private static String day(long time) { return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(time)); }

    private static PendingIntent open(Context context, String destination, int widgetId, int slot) {
        Uri uri = new Uri.Builder().scheme("kairos-widget").authority("open").appendPath(destination).build();
        Intent intent = new Intent(Intent.ACTION_VIEW, uri, context, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(context, 100000 + widgetId * 16 + slot, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
