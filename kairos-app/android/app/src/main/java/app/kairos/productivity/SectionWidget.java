package app.kairos.productivity;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;
import androidx.core.graphics.ColorUtils;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Read-only projections of the local database. Writes always happen in the app. */
final class SectionWidget {
    private static final int[] ROWS = { R.id.daily_row_1, R.id.daily_row_2, R.id.daily_row_3 };
    private static final int[] ROW_TEXT = { R.id.daily_text_1, R.id.daily_text_2, R.id.daily_text_3 };
    private static final int[] ROW_STATUS = { R.id.daily_status_1, R.id.daily_status_2, R.id.daily_status_3 };
    private SectionWidget() {}

    static void refresh(Context context) {
        update(context, DailyWidgetProvider.class, true);
        update(context, AnnualWidgetProvider.class, false);
    }
    private static void update(Context context, Class<?> provider, boolean daily) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, provider));
        for (int id : ids) {
            Bundle options = manager.getAppWidgetOptions(id);
            int height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0);
            manager.updateAppWidget(id, build(context, daily, id, height));
        }
    }

    private static RemoteViews build(Context context, boolean daily, int widgetId, int height) {
        int layout;
        if (daily) {
            layout = height >= 280 ? R.layout.daily_widget_large
                    : height >= 200 ? R.layout.daily_widget_medium : R.layout.daily_widget_compact;
        } else {
            layout = height >= 220 ? R.layout.annual_widget_large
                    : height >= 155 ? R.layout.annual_widget_medium : R.layout.annual_widget_compact;
        }
        RemoteViews views = new RemoteViews(context.getPackageName(), layout);
        String stored = context.getSharedPreferences("kairos_widgets", Context.MODE_PRIVATE).getString("snapshot", "");
        JSONObject data = null;
        try { data = new JSONObject(stored); } catch (Exception ignored) { }
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        boolean stale = data == null || !WidgetPolicy.fresh(data.optString("day"), today);
        int summary = daily ? R.id.daily_summary : R.id.annual_summary;
        int updated = daily ? R.id.daily_updated : R.id.annual_updated;
        views.setTextColor(summary, safeAccent(data));
        views.setOnClickPendingIntent(daily ? R.id.daily_root : R.id.annual_root,
                open(context, daily ? "tasks" : "analytics", null, widgetId * 8));

        if (daily) {
            // This opens the app's create form; it never writes from a widget intent.
            views.setOnClickPendingIntent(R.id.daily_add, open(context, "create-task", null, widgetId * 8 + 4));
        }

        if (stale) {
            views.setTextViewText(summary, "برای تازه‌سازی برنامه را باز کن");
            views.setTextViewText(updated, "آخرین تصویر مربوط به امروز نیست");
            if (daily) {
                views.setViewVisibility(R.id.daily_progress, View.GONE);
                views.setTextViewText(R.id.daily_message, "اطلاعات امروز هنوز همگام نشده است.");
                int availableRows = WidgetPolicy.dailyRows(height);
                for (int i = 0; i < availableRows; i++) views.setViewVisibility(ROWS[i], View.GONE);
            } else {
                views.setViewVisibility(R.id.annual_graph, View.GONE);
                views.setViewVisibility(R.id.annual_labels, View.GONE);
                views.setViewVisibility(R.id.annual_axis, View.GONE);
            }
            return views;
        }
        long time = data.optLong("updatedAt", 0);
        String sync = time > 0 && time <= System.currentTimeMillis() + 60000
                ? "آخرین همگام‌سازی " + faClock(new SimpleDateFormat("HH:mm", Locale.US).format(new Date(time)))
                : "برای تازه‌سازی برنامه را باز کن";
        views.setTextViewText(updated, sync);
        if (daily) renderDaily(context, views, data, widgetId, height);
        else renderAnnual(views, data, height);
        return views;
    }

    private static void renderDaily(Context context, RemoteViews views, JSONObject data, int widgetId, int height) {
        int total = Math.max(0, data.optInt("todayTotal"));
        int done = Math.max(0, Math.min(total, data.optInt("todayDone")));
        views.setTextViewText(R.id.daily_summary, fa(done) + " از " + fa(total) + " کار امروز انجام شد");
        views.setViewVisibility(R.id.daily_progress, total > 0 ? View.VISIBLE : View.GONE);
        if (total > 0) views.setProgressBar(R.id.daily_progress, 100, (int) (100L * done / total), false);
        JSONArray tasks = data.optJSONArray("tasks");
        int availableRows = WidgetPolicy.dailyRows(height);
        int count = tasks == null ? 0 : Math.min(availableRows, tasks.length());
        int visible = count;
        boolean showTitles = data.optBoolean("showTitles", false);
        for (int i = 0; i < availableRows; i++) {
            JSONObject task = i < count ? tasks.optJSONObject(i) : null;
            if (!showTitles || i >= visible || task == null) {
                views.setViewVisibility(ROWS[i], View.GONE);
                continue;
            }
            String status = task.optString("status", "todo");
            int icon = status.equals("completed") ? R.drawable.kw_ic_complete : status.equals("in_progress") ? R.drawable.kw_ic_in_progress : R.drawable.kw_ic_pending;
            String state = status.equals("completed") ? "انجام‌شده" : status.equals("in_progress") ? "در حال انجام" : "انجام‌نشده";
            String text = task.optString("title", "") + (task.optBoolean("sample") ? " · نمونه" : "");
            views.setTextViewText(ROW_TEXT[i], text);
            views.setImageViewResource(ROW_STATUS[i], icon);
            views.setContentDescription(ROWS[i], state + "، باز کردن وظیفه: " + text);
            String taskId = task.optString("id", "");
            views.setOnClickPendingIntent(ROWS[i], open(context, WidgetPolicy.safeTaskId(taskId) ? "task" : "tasks", taskId, widgetId * 8 + i + 1));
            views.setViewVisibility(ROWS[i], View.VISIBLE);
        }
        String message = !showTitles ? "عنوان‌ها در تنظیمات پنهان شده‌اند" : total == 0 ? "امروز وظیفه‌ای ثبت نشده است" : count == 0 && data.optString("taskFilter").equals("open") && done == total ? "همهٔ کارهای امروز انجام شده‌اند" : visible == 0 ? "برای دیدن کارها برنامه را باز کن" : "";
        views.setTextViewText(R.id.daily_message, message);
        views.setViewVisibility(R.id.daily_message, message.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private static void renderAnnual(RemoteViews views, JSONObject data, int height) {
        JSONArray months = data.optJSONArray("monthlyDone");
        int max = 0; long sum = 0;
        int[] values = new int[12];
        for (int i = 0; i < 12; i++) {
            values[i] = months == null ? 0 : Math.max(0, months.optInt(i));
            max = Math.max(max, values[i]); sum += values[i];
        }
        views.setTextViewText(R.id.annual_summary, "سال " + fa(data.optInt("year")) + " · " + fa(sum) + " تکمیل به تاریخ ثبت");
        views.setViewVisibility(R.id.annual_updated, max == 0 || height >= 220 ? View.VISIBLE : View.GONE);
        if (max == 0 || !WidgetPolicy.annualShowChart(height)) {
            views.setViewVisibility(R.id.annual_graph, View.GONE);
            views.setViewVisibility(R.id.annual_labels, View.GONE);
            views.setTextViewText(R.id.annual_axis, max == 0 ? "هنوز وظیفهٔ تکمیل‌شده‌ای ثبت نشده است" : "برای جزئیات گزارش را باز کن");
            return;
        }
        String[] names = {"فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور", "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"};
        StringBuilder accessible = new StringBuilder("تعداد وظایف تکمیل‌شده: ");
        for (int i = 0; i < 12; i++) {
            if (i > 0) accessible.append("، ");
            accessible.append(names[i]).append(" ").append(fa(values[i]));
        }
        // Medium shows graph + month anchors; large adds exact month values/caption.
        if (!WidgetPolicy.annualShowDetails(height)) {
            views.setViewVisibility(R.id.annual_axis, View.GONE);
            views.setViewVisibility(R.id.annual_labels, View.GONE);
        }
        views.setImageViewBitmap(R.id.annual_graph, annualChart(values, max, safeAccent(data)));
        views.setContentDescription(R.id.annual_graph, accessible.toString());
    }

    /** Bitmap contains shapes only: all Persian text remains native and accessible.
     * Rightmost bar is Farvardin; zero values are a baseline, never fake bars. */
    private static Bitmap annualChart(int[] values, int max, int accent) {
        int width = 600, height = 120;
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        float slot = width / 12f, barWidth = 24f, base = 108f;
        // Hairline grid and a brighter baseline turn the tiny chart into a real graph.
        paint.setStrokeWidth(1f);
        paint.setColor(Color.argb(34, 220, 212, 248));
        for (int i = 1; i <= 3; i++) {
            float y = base - i * 25f;
            canvas.drawLine(4f, y, width - 4f, y, paint);
        }
        paint.setColor(Color.argb(86, 194, 177, 231));
        canvas.drawRoundRect(2f, base, width - 2f, base + 2.5f, 2f, 2f, paint);
        for (int i = 0; i < 12; i++) {
            if (values[i] <= 0) continue;
            float x = width - (i + 0.5f) * slot;
            float barHeight = Math.max(5f, 82f * ((float) values[i] / max));
            RectF bar = new RectF(x - barWidth / 2, base - barHeight, x + barWidth / 2, base);
            // Soft halo + vertical jewel gradient; no fake bars for zero-value months.
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(ColorUtils.setAlphaComponent(accent, 52));
            canvas.drawRoundRect(new RectF(bar.left - 4f, bar.top - 3f, bar.right + 4f, bar.bottom + 1f), 9f, 9f, paint);
            paint.setShader(new android.graphics.LinearGradient(bar.left, bar.top, bar.right, base,
                    ColorUtils.blendARGB(accent, Color.WHITE, .34f), accent,
                    android.graphics.Shader.TileMode.CLAMP));
            canvas.drawRoundRect(bar, 7f, 7f, paint);
            paint.setShader(null);
            paint.setColor(ColorUtils.setAlphaComponent(Color.WHITE, 92));
            canvas.drawRoundRect(bar.left + 3f, bar.top + 3f, bar.right - 3f, bar.top + 5f, 2f, 2f, paint);
        }
        return bitmap;
    }

    private static PendingIntent open(Context context, String destination, String id, int request) {
        Uri.Builder uri = new Uri.Builder().scheme("kairos-widget").authority("open").appendPath(destination);
        if (destination.equals("task") && WidgetPolicy.safeTaskId(id)) uri.appendPath(id);
        Intent intent = new Intent(Intent.ACTION_VIEW, uri.build(), context, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(context, request, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    private static int safeAccent(JSONObject data) {
        String value = data == null ? "" : data.optString("accent", "");
        try {
            if (value.matches("#[0-9a-fA-F]{6}")) {
                int color = Color.parseColor(value);
                if (ColorUtils.calculateContrast(color, Color.rgb(21, 19, 31)) >= 4.5) return color;
            }
        } catch (Exception ignored) { }
        return Color.rgb(208, 195, 255);
    }
    private static String fa(long number) { return faClock(String.valueOf(number)); }
    private static String faClock(String value) {
        String digits = "۰۱۲۳۴۵۶۷۸۹";
        StringBuilder out = new StringBuilder();
        for (char c : value.toCharArray()) out.append(c >= '0' && c <= '9' ? digits.charAt(c - '0') : c);
        return out.toString();
    }
}
