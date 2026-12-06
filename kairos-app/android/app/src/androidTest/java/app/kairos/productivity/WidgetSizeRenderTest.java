package app.kairos.productivity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Environment;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.RemoteViews;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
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

        int[] sizes = { 160, 220, 300 };
        for (int i = 0; i < sizes.length; i++) {
            int dp = sizes[i];
            capture(context, SectionWidget.build(context, true, 8100 + i, dp), dp, "daily-" + tier(i), output);
        }
        int[] annualSizes = { 145, 180, 240 };
        for (int i = 0; i < annualSizes.length; i++) {
            int dp = annualSizes[i];
            capture(context, SectionWidget.build(context, false, 8200 + i, dp), dp, "annual-" + tier(i), output);
        }
        int[] focusSizes = { 92, 128, 180 };
        for (int i = 0; i < focusSizes.length; i++) {
            int dp = focusSizes[i];
            capture(context, ChronoWidget.build(context, dp), dp, "focus-" + tier(i), output);
        }
        assertEquals("one screenshot for each widget and size", 9, output.listFiles((dir, name) -> name.endsWith(".png")).length);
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

    private static void capture(Context context, RemoteViews remoteViews, int heightDp, String name, File output) throws Exception {
        float density = context.getResources().getDisplayMetrics().density;
        int width = Math.round(WIDTH_DP * density);
        int height = Math.round(heightDp * density);
        FrameLayout parent = new FrameLayout(context);
        View view = remoteViews.apply(context, parent);
        assertNotNull("RemoteViews must inflate: " + name, view);
        view.setLayoutParams(new ViewGroup.LayoutParams(width, height));
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
        assertTrue("Rendered width: " + name, view.getMeasuredWidth() > 0);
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
