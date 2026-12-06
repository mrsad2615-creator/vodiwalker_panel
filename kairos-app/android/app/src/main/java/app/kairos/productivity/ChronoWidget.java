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
import android.widget.RemoteViews;
import android.view.View;
import androidx.core.graphics.ColorUtils;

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

        int layout = height >= 170 ? R.layout.chrono_widget_large
                : height >= 112 ? R.layout.chrono_widget_medium : R.layout.chrono_widget_compact;
        RemoteViews views = new RemoteViews(context.getPackageName(), layout);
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
        views.setViewVisibility(R.id.widget_progress, height >= 170 && present && progress >= 0 ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_progress_ring, height >= 112 ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_meta, height >= 94 ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_live, present && running ? View.VISIBLE : View.GONE);
        if (progress >= 0) {
            views.setProgressBar(R.id.widget_progress, 100, progress, false);
            views.setImageViewBitmap(R.id.widget_progress_ring, progressRing(progress));
            views.setContentDescription(R.id.widget_progress_ring, "پیشرفت جلسه " + progress + " درصد");
        } else {
            views.setImageViewBitmap(R.id.widget_progress_ring, progressRing(-1));
            views.setContentDescription(R.id.widget_progress_ring,
                    present ? "جلسهٔ آزاد؛ زمان سپری‌شده" : "آمادهٔ شروع تمرکز");
        }

        String session = label == null || label.trim().isEmpty() ? "تمرکز عمیق" : label.trim();
        String displaySession = session.length() > 32 ? session.substring(0, 31) + "…" : session;
        views.setTextViewText(R.id.widget_brand, present ? displaySession : "تمرکز عمیق");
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

    /** Segmented instrument dial. A live Chronometer carries the time; this ring
     * communicates the real elapsed fraction without a second-by-second redraw. */
    private static Bitmap progressRing(int progress) {
        final int size = 240;
        final float cx = size / 2f, cy = size / 2f, inner = 84f, outer = 106f;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(Color.argb(20, 255, 255, 255));
        paint.setStrokeWidth(1.5f);
        canvas.drawCircle(cx, cy, 114f, paint);
        int ticks = 72;
        int lit = progress < 0 ? 0 : Math.round(ticks * Math.min(100, progress) / 100f);
        for (int i = 0; i < ticks; i++) {
            double angle = Math.toRadians(-90d + i * 360d / ticks);
            float start = i % 6 == 0 ? inner - 7f : inner;
            float end = i % 6 == 0 ? outer + 1f : outer - 2f;
            paint.setStrokeWidth(i % 6 == 0 ? 4.2f : 2.5f);
            if (i < lit) {
                float position = lit <= 1 ? 0f : (float) i / (lit - 1);
                int color = position < .62f
                        ? ColorUtils.blendARGB(Color.rgb(159, 112, 255), Color.rgb(105, 203, 255), position / .62f)
                        : ColorUtils.blendARGB(Color.rgb(105, 203, 255), Color.rgb(255, 194, 126), (position - .62f) / .38f);
                paint.setColor(color);
                paint.setAlpha(248);
            } else {
                paint.setColor(Color.rgb(113, 111, 125));
                paint.setAlpha(progress < 0 ? 100 : 88);
            }
            float x1 = cx + (float) Math.cos(angle) * start;
            float y1 = cy + (float) Math.sin(angle) * start;
            float x2 = cx + (float) Math.cos(angle) * end;
            float y2 = cy + (float) Math.sin(angle) * end;
            canvas.drawLine(x1, y1, x2, y2, paint);
        }
        return bitmap;
    }
}
