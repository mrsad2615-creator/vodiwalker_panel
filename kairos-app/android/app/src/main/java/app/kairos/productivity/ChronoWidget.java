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

    static RemoteViews build(Context context, int height) {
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
            views.setImageViewBitmap(R.id.widget_progress_ring_frame_a, progressRing(progress, false));
            views.setImageViewBitmap(R.id.widget_progress_ring_frame_b, progressRing(progress, true));
            views.setContentDescription(R.id.widget_progress_ring, "پیشرفت جلسه " + progress + " درصد");
        } else {
            views.setImageViewBitmap(R.id.widget_progress_ring_frame_a, progressRing(-1, false));
            views.setImageViewBitmap(R.id.widget_progress_ring_frame_b, progressRing(-1, true));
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

    /** Beveled luminous progress dial; restrained cardinal marks keep the timer legible. */
    private static Bitmap progressRing(int progress, boolean highlight) {
        final int size = 240;
        final float cx = size / 2f, cy = size / 2f, radius = 91f;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        RectF arc = new RectF(cx - radius, cy - radius, cx + radius, cy + radius);
        int clamped = Math.max(0, Math.min(100, progress));

        // Dark bezel with a fine cool-metal edge.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.6f);
        paint.setColor(Color.argb(54, 222, 222, 222));
        canvas.drawCircle(cx, cy, 114f, paint);
        paint.setStrokeWidth(1f);
        paint.setColor(Color.argb(22, 255, 255, 255));
        canvas.drawCircle(cx, cy, 76f, paint);

        // Fine minute marks and four heavier anchors form a precise monochrome instrument dial.
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 24; i++) {
            double angle = Math.toRadians(-90 + i * 15d);
            boolean major = i % 6 == 0;
            paint.setStrokeWidth(major ? 2.6f : 1.2f);
            paint.setColor(Color.argb(major ? (highlight ? 150 : 92) : (highlight ? 62 : 34), 224, 224, 224));
            float inner = major ? 102f : 106f;
            canvas.drawLine(cx + (float) Math.cos(angle) * inner, cy + (float) Math.sin(angle) * inner,
                    cx + (float) Math.cos(angle) * 112f, cy + (float) Math.sin(angle) * 112f, paint);
        }

        paint.setStrokeWidth(11f);
        paint.setColor(Color.argb(62, 194, 194, 194));
        canvas.drawArc(arc, -90, 360, false, paint);
        if (progress >= 0 && clamped > 0) {
            paint.setStrokeWidth(20f);
            paint.setColor(Color.argb(highlight ? 106 : 64, 127, 127, 127));
            paint.setMaskFilter(new android.graphics.BlurMaskFilter(10f, android.graphics.BlurMaskFilter.Blur.NORMAL));
            canvas.drawArc(arc, -90, clamped * 3.6f, false, paint);
            paint.setMaskFilter(null);

            int violet = Color.rgb(141, 141, 141);
            int cyan = Color.rgb(193, 193, 193);
            int blue = Color.rgb(152, 152, 152);
            android.graphics.SweepGradient gradient = new android.graphics.SweepGradient(cx, cy,
                    new int[] { violet, cyan, blue, violet }, new float[] { 0f, .4f, .76f, 1f });
            android.graphics.Matrix rotation = new android.graphics.Matrix();
            rotation.setRotate(-90, cx, cy);
            gradient.setLocalMatrix(rotation);
            paint.setShader(gradient);
            paint.setStrokeWidth(11f);
            canvas.drawArc(arc, -90, clamped * 3.6f, false, paint);
            paint.setShader(null);

            double angle = Math.toRadians(-90 + clamped * 3.6f);
            float x = cx + (float) Math.cos(angle) * radius;
            float y = cy + (float) Math.sin(angle) * radius;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(highlight ? 150 : 92, 201, 201, 201));
            canvas.drawCircle(x, y, highlight ? 9f : 7f, paint);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(x, y, highlight ? 3.8f : 2.8f, paint);
        }
        return bitmap;
    }



}
