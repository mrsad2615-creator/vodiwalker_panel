package app.kairos.productivity;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import android.net.Uri;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.widget.RemoteViews;
import android.view.View;

/**
 * Home-screen widget for the running session.
 *
 * It reads the same SharedPreferences mirror the foreground service writes, so it
 * needs no connection to the WebView: the widget is correct even when the page is
 * gone. Tapping opens KAIROS.
 *
 * Refresh cadence: the service ticks it once a minute while a session runs. The
 * system's own `updatePeriodMillis` cannot go below 30 minutes, which for a
 * countdown is the difference between a timer and a decoration.
 */
public final class ChronoWidget {

    static final String ACTION_TICK = "app.kairos.chrono.WIDGET_TICK";

    private ChronoWidget() {}

    /** Rebuilds every placed widget from the shared mirror. */
    static void refresh(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        ComponentName provider = new ComponentName(context, ChronoWidgetProvider.class);
        int[] ids = manager.getAppWidgetIds(provider);
        if (ids == null || ids.length == 0) return;
        for (int id : ids) {
            int height = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0);
            manager.updateAppWidget(id, build(context, height));
        }
    }

    private static RemoteViews build(Context context, int height) {
        SharedPreferences prefs = context.getSharedPreferences("kairos_chrono", Context.MODE_PRIVATE);
        String label = prefs.getString("label", "KAIROS");
        String subtitle = prefs.getString("subtitle", "");
        boolean running = prefs.getBoolean("running", false);
        long endAt = prefs.getLong("endAt", 0L);
        long now = System.currentTimeMillis();
        boolean present = prefs.getBoolean("present", false);
        int total = prefs.getInt("total", 0);
        long left = ChronoMirrorMath.remaining(running, endAt, prefs.getInt("remaining", 0), now);
        long elapsed = ChronoMirrorMath.elapsed(running, prefs.getLong("anchor", 0L), prefs.getInt("elapsed", 0), now);

        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.chrono_widget);
        int progress = ChronoMirrorMath.progress(total, left);
        long elapsedRealtime = SystemClock.elapsedRealtime();
        if (present && running) {
            // Chronometer is rendered by the launcher and advances once per second
            // without waking the app or sending a battery-costly widget broadcast.
            long base = total > 0 ? elapsedRealtime + left : elapsedRealtime - elapsed;
            views.setChronometer(R.id.widget_time, base, "%s", true);
            views.setChronometerCountDown(R.id.widget_time, total > 0);
        } else {
            views.setChronometer(R.id.widget_time, elapsedRealtime, "%s", false);
            views.setTextViewText(R.id.widget_time, present ? ChronoMirrorMath.clock(total > 0 ? left : elapsed) : "--:--");
        }
        views.setViewVisibility(R.id.widget_progress, height >= 120 && present && progress >= 0 ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_progress_ring, height >= 120 && present && progress >= 0 ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_meta, height >= 105 ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_live, present && running ? View.VISIBLE : View.GONE);
        if (progress >= 0) {
            views.setProgressBar(R.id.widget_progress, 100, progress, false);
            views.setImageViewBitmap(R.id.widget_progress_ring, progressRing(progress));
            views.setContentDescription(R.id.widget_progress_ring, "پیشرفت جلسه " + progress + " درصد");
        } else {
            views.setImageViewBitmap(R.id.widget_progress_ring, progressRing(-1));
            views.setContentDescription(R.id.widget_progress_ring, "جلسهٔ آزاد؛ زمان سپری‌شده");
        }

        String session = label == null || label.trim().isEmpty() ? "تمرکز عمیق" : label;
        views.setTextViewText(R.id.widget_brand, present ? session : "تمرکز عمیق");
        String meta;
        if (!present) {
            meta = "آمادهٔ شروع · برای باز کردن لمس کن";
        } else if (running) {
            meta = subtitle == null || subtitle.isEmpty() ? "جلسهٔ فعال · زمان‌سنج زنده" : subtitle;
        } else if (prefs.getBoolean("completed", false)) {
            meta = "این بازه به پایان رسید";
        } else {
            meta = "جلسه متوقف شده · برای ادامه لمس کن";
        }
        views.setTextViewText(R.id.widget_meta, meta);
        views.setContentDescription(R.id.widget_root, "ویجت تمرکز؛ " + session + "؛ " + meta);

        Intent open = new Intent(Intent.ACTION_VIEW, Uri.parse("kairos-widget://open/focus"), context, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        views.setOnClickPendingIntent(
                R.id.widget_root, PendingIntent.getActivity(context, 10, open, flags));

        return views;
    }

    /** Jewel-toned focus ring; the live Chronometer above ticks each second. */
    private static Bitmap progressRing(int progress) {
        final int size = 180;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        float inset = 17f;
        RectF bounds = new RectF(inset, inset, size - inset, size - inset);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(13f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(Color.argb(74, 194, 181, 224));
        canvas.drawArc(bounds, -90f, 360f, false, paint);
        if (progress > 0) {
            paint.setShader(new android.graphics.SweepGradient(size / 2f, size / 2f,
                    new int[] { Color.rgb(184, 147, 255), Color.rgb(114, 198, 255), Color.rgb(255, 183, 133) },
                    new float[] { 0f, .68f, 1f }));
            canvas.drawArc(bounds, -90f, 3.6f * Math.min(100, progress), false, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(size / 2f, inset, 4f, paint);
        }
        return bitmap;
    }
}
