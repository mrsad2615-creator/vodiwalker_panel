package app.kairos.productivity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Environment;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.RemoteViews;
import android.widget.TextView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Renders the actual RemoteViews layouts at their supported size tiers for visual QA. */
@RunWith(AndroidJUnit4.class)
public final class WidgetSizeRenderTest {
    private static final int WIDTH_DP = 320;

    @Test
    public void rendersNativeWidgetLayoutsAtAllThreeSizes() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        seedSnapshot(context);
        seedFocus(context);
        File output = new File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "kairos-widget-review");
        if (!output.exists() && !output.mkdirs()) throw new AssertionError("Cannot create preview output directory");

        // Every render is guarded: one that cannot inflate becomes a FAIL line and the
        // rest still run, so a single emulator run shows every problem at once.
        List<String> report = new ArrayList<>();
        int[] sizes = { 160, 220, 300 };
        for (int i = 0; i < sizes.length; i++) {
            final int index = i;
            final String name = "daily-" + tier(i);
            report.add(guarded(name, () -> capture(context, SectionWidget.build(context, true, 8100 + index, sizes[index]), sizes[index], name, output)));
        }
        int[] annualSizes = { 145, 180, 240 };
        for (int i = 0; i < annualSizes.length; i++) {
            final int index = i;
            final String name = "annual-" + tier(i);
            report.add(guarded(name, () -> capture(context, SectionWidget.build(context, false, 8200 + index, annualSizes[index]), annualSizes[index], name, output)));
        }
        int[] focusSizes = { 92, 128, 180 };
        for (int i = 0; i < focusSizes.length; i++) {
            final int index = i;
            final String name = "focus-" + tier(i);
            report.add(guarded(name, () -> capture(context, ChronoWidget.build(context, focusSizes[index]), focusSizes[index], name, output)));
        }

        // «امروز در یک نگاه»: every height tier, a narrow width, hidden titles,
        // a stale snapshot and larger text. Each render is also audited (text
        // clipping, squeezing and overlap).
        long now = System.currentTimeMillis();
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(now));
        seedAgenda(context, true, today, now);
        int[] agendaSizes = { 120, 150, 210, 260, 300, 330, 360 };
        for (int i = 0; i < agendaSizes.length; i++) {
            final int index = i;
            final int dp = agendaSizes[i];
            report.add(guarded("agenda-" + dp, () -> captureAudited(context, AgendaWidget.build(context, 8300 + index, dp, now), WIDTH_DP, dp, "agenda-" + dp, output)));
        }
        report.add(guarded("agenda-narrow-260", () -> captureAudited(context, AgendaWidget.build(context, 8310, 260, now), 250, 260, "agenda-narrow-260", output)));
        seedAgenda(context, false, today, now);
        report.add(guarded("agenda-hidden-330", () -> captureAudited(context, AgendaWidget.build(context, 8311, 330, now), WIDTH_DP, 330, "agenda-hidden-330", output)));
        String yesterday = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(now - 86_400_000L));
        seedAgenda(context, true, yesterday, now);
        report.add(guarded("agenda-stale-210", () -> captureAudited(context, AgendaWidget.build(context, 8312, 210, now), WIDTH_DP, 210, "agenda-stale-210", output)));
        seedAgenda(context, true, today, now);
        Configuration config = new Configuration(context.getResources().getConfiguration());
        config.fontScale = 1.3f;
        Context larger = context.createConfigurationContext(config);
        report.add(guarded("agenda-font130-330", () -> captureAudited(larger, AgendaWidget.build(larger, 8313, 330, now), WIDTH_DP, 330, "agenda-font130-330", output)));
        try (Writer writer = new OutputStreamWriter(new FileOutputStream(new File(output, "layout-report.txt")), StandardCharsets.UTF_8)) {
            for (String line : report) writer.write(line + "\n");
        }
        copyToAdditionalOutput(output);
        StringBuilder failures = new StringBuilder();
        for (String line : report) if (line.startsWith("FAIL")) failures.append(line).append('\n');
        assertEquals("renders that failed:\n" + failures, "", failures.toString());
        assertEquals("one screenshot for each widget and size", 20, output.listFiles((dir, file) -> file.endsWith(".png")).length);
    }

    private interface Render { String run() throws Exception; }

    /** Records a render that throws (an inflation error, for example) as a FAIL line instead of ending the test. */
    private static String guarded(String name, Render render) {
        try {
            return render.run();
        } catch (Throwable error) {
            Throwable root = error;
            while (root.getCause() != null && root.getCause() != root) root = root.getCause();
            String message = error.getClass().getSimpleName() + ": " + error.getMessage();
            if (root != error) message += " | cause " + root.getClass().getSimpleName() + ": " + root.getMessage();
            return "FAIL " + name + " error=" + message.replace('\n', ' ');
        }
    }

    /**
     * AGP pulls the instrumentation's additional output directory before it
     * uninstalls the app, so a copy there survives the run.
     */
    private static void copyToAdditionalOutput(File output) {
        String extra = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir");
        File[] files = output.listFiles();
        if (extra == null || files == null) return;
        File target = new File(extra, "kairos-widget-review");
        if (!target.exists() && !target.mkdirs()) return;
        byte[] buffer = new byte[16384];
        for (File file : files) {
            try (FileInputStream in = new FileInputStream(file); FileOutputStream out = new FileOutputStream(new File(target, file.getName()))) {
                int read;
                while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
            } catch (Exception ignored) {
                // The adb pull in the workflow is the other route.
            }
        }
    }

    /** Test fixture only: a snapshot shaped like the one WidgetSync writes, with long titles to test ellipsis. */
    private static void seedAgenda(Context context, boolean showTitles, String day, long now) throws Exception {
        JSONArray habits = new JSONArray()
                .put(new JSONObject().put("name", showTitles ? "پیاده‌روی عصر" : "").put("state", "open"))
                .put(new JSONObject().put("name", showTitles ? "مطالعهٔ بیست صفحه کتاب" : "").put("state", "partial"))
                .put(new JSONObject().put("name", showTitles ? "آب کافی" : "").put("state", "done"))
                .put(new JSONObject().put("name", showTitles ? "مدیتیشن صبح" : "").put("state", "missed"));
        JSONArray reminders = new JSONArray()
                .put(new JSONObject().put("at", now + 45L * 60_000L).put("title", showTitles ? "تماس با مادر" : "").put("source", "custom"))
                .put(new JSONObject().put("at", now + 3L * 3_600_000L).put("title", showTitles ? "ارسال گزارش فصل پاییز برای همهٔ اعضای تیم" : "").put("source", "task"))
                .put(new JSONObject().put("at", now + 20L * 3_600_000L).put("title", showTitles ? "پیاده‌روی عصر" : "").put("source", "habit"));
        JSONObject next = new JSONObject().put("title", showTitles ? "مرور طرح فردا و فرستادن نسخهٔ نهایی برای تیم" : "")
                .put("why", "مهم و فوری، موعد امروز است").put("band", "now").put("sample", false);
        JSONObject agenda = new JSONObject().put("next", next).put("habits", habits).put("habitsDone", 1).put("habitsScheduled", 4)
                .put("focusMinutes", 35).put("focusGoal", 120).put("remindersOn", true).put("reminders", reminders);
        JSONObject snapshot = new JSONObject().put("day", day).put("year", 1405).put("updatedAt", now)
                .put("accent", "#C8B0FF").put("showTitles", showTitles).put("taskFilter", "all")
                .put("todayTotal", 5).put("todayDone", 2).put("tasks", new JSONArray()).put("monthlyDone", new JSONArray())
                .put("agenda", agenda);
        context.getSharedPreferences("kairos_widgets", Context.MODE_PRIVATE).edit()
                .putString("snapshot", snapshot.toString()).commit();
    }

    private static String captureAudited(Context context, RemoteViews remoteViews, int widthDp, int heightDp, String name, File output) throws Exception {
        float density = context.getResources().getDisplayMetrics().density;
        int width = Math.round(widthDp * density);
        int height = Math.round(heightDp * density);
        View view = inflate(context, remoteViews, width, height, name);
        String result = audit(view, name, width, height, density);
        save(view, width, height, name, output);
        return result;
    }

    /** Visible, non-empty text must stay inside the widget, keep its full line height and not overlap other text. */
    private static String audit(View root, String name, int width, int height, float density) {
        List<TextView> texts = new ArrayList<>();
        collect(root, texts);
        List<Rect> rects = new ArrayList<>();
        StringBuilder problems = new StringBuilder();
        int bottom = 0;
        for (TextView text : texts) {
            Rect rect = boundsIn(root, text);
            rects.add(rect);
            bottom = Math.max(bottom, rect.bottom);
            // The root clips its children to its padding box.
            if (rect.left < root.getPaddingLeft() - 1 || rect.top < root.getPaddingTop() - 1
                    || rect.right > width - root.getPaddingRight() + 1 || rect.bottom > height - root.getPaddingBottom() + 1) {
                problems.append(" clipped:").append(label(text));
            }
            Layout layout = text.getLayout();
            if (layout != null && layout.getLineCount() > 0) {
                int lines = Math.min(layout.getLineCount(), Math.max(1, text.getMaxLines()));
                int needed = layout.getLineBottom(lines - 1) + text.getCompoundPaddingTop() + text.getCompoundPaddingBottom();
                if (text.getHeight() + 1 < needed) problems.append(" squeezed:").append(label(text));
            }
        }
        for (int i = 0; i < rects.size(); i++) {
            for (int j = i + 1; j < rects.size(); j++) {
                Rect overlap = new Rect(rects.get(i));
                if (overlap.intersect(rects.get(j)) && overlap.width() > 1 && overlap.height() > 1) {
                    problems.append(" overlap:").append(label(texts.get(i))).append('/').append(label(texts.get(j)));
                }
            }
        }
        int ellipsized = 0;
        for (TextView text : texts) {
            Layout layout = text.getLayout();
            if (layout != null && layout.getLineCount() > 0 && layout.getEllipsisCount(0) > 0) ellipsized++;
        }
        StringBuilder sections = new StringBuilder();
        for (String id : new String[] { "agenda_next_why", "agenda_summary", "agenda_stats", "agenda_habits", "agenda_habits_b",
                "agenda_reminder_1", "agenda_reminder_2", "agenda_reminder_3", "agenda_reminders_note" }) {
            View section = root.findViewById(root.getResources().getIdentifier(id, "id", root.getContext().getPackageName()));
            if (section != null && section.getVisibility() == View.VISIBLE && visibleChain(root, section)) {
                sections.append(sections.length() == 0 ? "" : ",").append(id.substring("agenda_".length()));
            }
        }
        View title = root.findViewById(root.getResources().getIdentifier("agenda_next_title", "id", root.getContext().getPackageName()));
        return (problems.length() == 0 ? "OK " : "FAIL ") + name + " texts=" + texts.size() + " ellipsized=" + ellipsized
                + " bottom=" + Math.round(bottom / density) + "/" + Math.round(height / density) + "dp"
                + " title13sp=" + (title == null ? "-" : String.valueOf(Math.round(title.getHeight() / density))) + "dp"
                + " shown=" + sections + problems;
    }

    private static boolean visibleChain(View root, View view) {
        View current = view;
        while (current != null && current != root) {
            if (current.getVisibility() != View.VISIBLE) return false;
            current = current.getParent() instanceof View ? (View) current.getParent() : null;
        }
        return true;
    }

    private static void collect(View view, List<TextView> out) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            if (text.getText() != null && text.getText().length() > 0 && text.getWidth() > 0 && text.getHeight() > 0) out.add(text);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), out);
        }
    }

    private static Rect boundsIn(View root, View view) {
        int left = 0;
        int top = 0;
        View current = view;
        while (current != null && current != root) {
            left += current.getLeft() - current.getScrollX();
            top += current.getTop() - current.getScrollY();
            current = current.getParent() instanceof View ? (View) current.getParent() : null;
        }
        return new Rect(left, top, left + view.getWidth(), top + view.getHeight());
    }

    private static String label(View view) {
        if (view.getId() == View.NO_ID) return view.getClass().getSimpleName();
        try {
            return view.getResources().getResourceEntryName(view.getId());
        } catch (Exception ignored) {
            return String.valueOf(view.getId());
        }
    }

    private static String tier(int index) { return index == 0 ? "summary" : index == 1 ? "medium" : "large"; }

    private static void seedFocus(Context context) {
        context.getSharedPreferences("kairos_chrono", Context.MODE_PRIVATE).edit()
                .putBoolean("present", true).putBoolean("running", false).putBoolean("completed", false)
                .putInt("total", 25 * 60).putInt("remaining", 24 * 60 + 38).putInt("elapsed", 22)
                .putString("label", "تمرکز · مرور طرح فردا").putString("subtitle", "بازهٔ اول · جلسهٔ فعال")
                .apply();
    }

    private static void seedSnapshot(Context context) throws Exception {
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        JSONArray tasks = new JSONArray()
                .put(new JSONObject().put("id", "preview-1").put("title", "مرور طرح فردا").put("status", "in_progress"))
                .put(new JSONObject().put("id", "preview-2").put("title", "مطالعهٔ عمیق").put("status", "todo"))
                .put(new JSONObject().put("id", "preview-3").put("title", "پیاده‌روی کوتاه").put("status", "completed"));
        JSONArray months = new JSONArray().put(3).put(6).put(4).put(8).put(5).put(9)
                .put(7).put(4).put(10).put(6).put(8).put(5);
        JSONObject snapshot = new JSONObject().put("day", today).put("year", 1405).put("updatedAt", System.currentTimeMillis())
                .put("accent", "#C8B0FF").put("showTitles", true).put("taskFilter", "all")
                .put("todayTotal", 5).put("todayDone", 2).put("tasks", tasks).put("monthlyDone", months);
        context.getSharedPreferences("kairos_widgets", Context.MODE_PRIVATE).edit()
                .putString("snapshot", snapshot.toString()).apply();
    }

    private static String capture(Context context, RemoteViews remoteViews, int heightDp, String name, File output) throws Exception {
        float density = context.getResources().getDisplayMetrics().density;
        int width = Math.round(WIDTH_DP * density);
        int height = Math.round(heightDp * density);
        save(inflate(context, remoteViews, width, height, name), width, height, name, output);
        return "OK " + name + " rendered";
    }

    private static View inflate(Context context, RemoteViews remoteViews, int width, int height, String name) {
        FrameLayout parent = new FrameLayout(context);
        View view = remoteViews.apply(context, parent);
        assertNotNull("RemoteViews must inflate: " + name, view);
        view.setLayoutParams(new ViewGroup.LayoutParams(width, height));
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
        assertTrue("Rendered width: " + name, view.getMeasuredWidth() > 0);
        return view;
    }

    private static void save(View view, int width, int height, String name, File output) throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));
        File target = new File(output, name + ".png");
        try (FileOutputStream stream = new FileOutputStream(target)) {
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) throw new AssertionError("PNG encode failed: " + name);
        } finally {
            bitmap.recycle();
        }
    }
}
