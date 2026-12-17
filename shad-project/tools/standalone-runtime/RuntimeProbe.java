package ir.medu.shad.graphics.test;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.util.Log;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;

public final class RuntimeProbe extends Instrumentation {
    private static final String TARGET = "ir.medu.shad.graphics";
    private static final String ACTIVITY = "org.rbmain.ui.LaunchActivity";
    private static final String TAG = "SHAD_STANDALONE_PROBE";
    private final Bundle result = new Bundle();

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override public void onStart() {
        super.onStart();
        try {
            runProbe();
            result.putString("passed", "true");
            Log.i(TAG, "PASSED " + result);
            finish(Activity.RESULT_OK, result);
        } catch (Throwable error) {
            StringWriter writer = new StringWriter();
            error.printStackTrace(new PrintWriter(writer));
            result.putString("passed", "false");
            result.putString("error", writer.toString());
            Log.e(TAG, "FAILED", error);
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private Class<?> target(String name) throws Exception {
        return Class.forName(name, true, getTargetContext().getClassLoader());
    }

    private Object call(Object object, String name, Class<?>[] types, Object... values) throws Exception {
        Method method = object.getClass().getMethod(name, types);
        return method.invoke(object, values);
    }

    private Object privateCall(Object object, String name, Class<?>[] types, Object... values) throws Exception {
        Method method = object.getClass().getDeclaredMethod(name, types);
        method.setAccessible(true);
        return method.invoke(object, values);
    }

    private Object field(Object object, String name) throws Exception {
        Field field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(object);
    }

    private void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private Object lastFragment(Activity activity) throws Exception {
        Object layout = call(activity, "getActionBarLayout", new Class<?>[0]);
        if (layout == null) return null;
        return call(layout, "getLastFragment", new Class<?>[0]);
    }

    private void waitUntil(final Check check, String message, int seconds) throws Exception {
        long end = SystemClock.uptimeMillis() + seconds * 1000L;
        Throwable lastError = null;
        while (SystemClock.uptimeMillis() < end) {
            final boolean[] ready = new boolean[1];
            final Throwable[] errors = new Throwable[1];
            runOnMainSync(new Runnable() { public void run() {
                try { ready[0] = check.ok(); } catch (Throwable error) { errors[0] = error; }
            }});
            if (ready[0]) return;
            if (errors[0] != null) lastError = errors[0];
            SystemClock.sleep(200);
        }
        if (lastError != null) throw new AssertionError(message, lastError);
        throw new AssertionError(message);
    }

    private interface Check { boolean ok() throws Exception; }

    private void capture(String name) {
        try {
            ParcelFileDescriptor pipe = getUiAutomation().executeShellCommand("screencap -p /sdcard/shad-standalone-probe-" + name + ".png");
            InputStream stream = new FileInputStream(pipe.getFileDescriptor());
            byte[] buffer = new byte[1024];
            while (stream.read(buffer) != -1) { }
            stream.close();
            pipe.close();
        } catch (Throwable error) {
            result.putString("capture_" + name, error.toString());
        }
    }

    private void labels(android.view.accessibility.AccessibilityNodeInfo node, ArrayList<String> values, int depth) {
        if (node == null || depth > 14 || values.size() >= 25) return;
        CharSequence text = node.getText();
        CharSequence description = node.getContentDescription();
        for (CharSequence value : new CharSequence[] {text, description}) {
            if (value != null && value.length() > 0 && !values.contains(value.toString()) && values.size() < 25) values.add(value.toString());
        }
        for (int i = 0; i < node.getChildCount() && values.size() < 25; i++) {
            android.view.accessibility.AccessibilityNodeInfo child = node.getChild(i);
            labels(child, values, depth + 1);
            if (child != null) child.recycle();
        }
    }

    private String accessibilityState() {
        try {
            android.app.UiAutomation automation = getUiAutomation();
            android.view.accessibility.AccessibilityNodeInfo node = automation.getRootInActiveWindow();
            if (node == null) return "null";
            CharSequence value = node.getPackageName();
            result.putString("accessibility_root", String.valueOf(node.getClassName()));
            ArrayList<String> labels = new ArrayList<String>();
            labels(node, labels, 0);
            result.putString("accessibility_labels", labels.toString());
            node.recycle();
            ArrayList<String> windows = new ArrayList<String>();
            for (android.view.accessibility.AccessibilityWindowInfo window : automation.getWindows()) {
                android.view.accessibility.AccessibilityNodeInfo root = window.getRoot();
                windows.add(window.getId() + ":" + window.getType() + ":" + window.isActive() + ":" + window.isFocused() + ":" +
                        (root == null ? "null" : root.getPackageName() + "/" + root.getClassName()));
                if (root != null) root.recycle();
                window.recycle();
            }
            result.putString("accessibility_windows", windows.toString());
            return value == null ? "null" : value.toString();
        } catch (Throwable error) { return error.toString(); }
    }

    private AccessibilityNodeInfo findText(AccessibilityNodeInfo node, String text, int depth) {
        if (node == null || depth > 14) return null;
        CharSequence value = node.getText();
        if (value != null && text.equals(value.toString())) return AccessibilityNodeInfo.obtain(node);
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            AccessibilityNodeInfo found = findText(child, text, depth + 1);
            if (child != null) child.recycle();
            if (found != null) return found;
        }
        return null;
    }

    private boolean changelogVisible() {
        String value = result.getString("accessibility_labels", "");
        return value.contains("لیست تغییرات جدید");
    }

    private void dismissChangelog() {
        for (int i = 0; i < 15; i++) {
            accessibilityState();
            if (changelogVisible()) {
                result.putString("changelog_visible", "true");
                capture("changelog");
                AccessibilityNodeInfo root = getUiAutomation().getRootInActiveWindow();
                AccessibilityNodeInfo button = findText(root, "باشه", 0);
                if (root != null) root.recycle();
                if (button != null) {
                    Rect rect = new Rect();
                    button.getBoundsInScreen(rect);
                    result.putString("changelog_button_rect", rect.toShortString());
                    if (rect.width() > 0 && rect.height() > 0) {
                        touch(rect.centerX(), rect.centerY());
                        SystemClock.sleep(450);
                        accessibilityState();
                        if (!changelogVisible()) { button.recycle(); result.putString("changelog_dismissed", "touch"); return; }
                    }
                    if (button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        SystemClock.sleep(450);
                        accessibilityState();
                        if (!changelogVisible()) { button.recycle(); result.putString("changelog_dismissed", "accessibility"); return; }
                    }
                    button.recycle();
                }
            } else if (i >= 3) {
                return;
            }
            SystemClock.sleep(200);
        }
        if (changelogVisible()) throw new AssertionError("first-run changelog could not be dismissed");
    }

    private String hit(View view, int x, int y, int depth) {
        if (view == null || depth > 28 || view.getVisibility() != View.VISIBLE) return "";
        Rect rect = new Rect();
        if (!view.getGlobalVisibleRect(rect) || !rect.contains(x, y)) return "";
        String own = view.getClass().getName() + "[" + view.getId() + "," + view.isClickable() + "," + view.isEnabled() + "]";
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                String child = hit(group.getChildAt(i), x, y, depth + 1);
                if (child.length() > 0) return own + ">" + child;
            }
        }
        return own;
    }

    private void touch(int x, int y) {
        long start = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(start, start, MotionEvent.ACTION_DOWN, x, y, 0);
        down.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        sendPointerSync(down);
        SystemClock.sleep(100);
        MotionEvent up = MotionEvent.obtain(start, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0);
        up.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        sendPointerSync(up);
        down.recycle();
        up.recycle();
    }

    private void runProbe() throws Exception {
        result.putString("mode", "offline synthetic post-auth; no credentials or live service calls");
        require(TARGET.equals(getTargetContext().getPackageName()), "wrong target package");
        result.putString("package", TARGET);

        Class<?> helper = target("ir.resaneh1.iptv.activity.StandaloneShortcuts");
        ArrayList<?> fallback = (ArrayList<?>) helper.getMethod("fallback").invoke(null);
        require(fallback.size() == 2, "fallback shortcut count is not two");
        result.putString("fallback_count", String.valueOf(fallback.size()));

        String version = getTargetContext().getPackageManager().getPackageInfo(TARGET, 0).versionName;
        for (int account = 0; account < 5; account++) {
            getTargetContext().getSharedPreferences("newPref_" + account, 0).edit().putString("lastUpdatePopupVersion", version).commit();
        }
        result.putString("prelaunch_popup_version", getTargetContext().getSharedPreferences("newPref_0", 0).getString("lastUpdatePopupVersion", null));

        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.setClassName(TARGET, ACTIVITY);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        intent.putExtra("fromIntro", true);
        final Activity activity = startActivitySync(intent);
        require(activity != null, "launch activity did not start");
        result.putString("launch_activity", activity.getClass().getName());
        result.putString("launch_finishing", String.valueOf(activity.isFinishing()));
        Class<?> prefs = target("ir.resaneh1.iptv.helper.AppPreferences");
        Class<?> key = target("ir.resaneh1.iptv.helper.AppPreferences$Key");
        Object popupKey = key.getField("lastUpdatePopupVersion").get(null);
        result.putString("popup_key", String.valueOf(popupKey));
        Object preferences = prefs.getMethod("getInstance", int.class).invoke(null, 0);
        result.putString("popup_version_after_launch", String.valueOf(prefs.getMethod("getString", key, String.class).invoke(preferences, popupKey, (Object) null)));
        result.putString("selected_account", String.valueOf(target("org.rbmain.messenger.UserConfig").getField("selectedAccount").getInt(null)));
        Class<?> apiClass = target("ir.resaneh1.iptv.apiMessanger.ApiRequestMessangerRx");
        Object api = apiClass.getMethod("getInstance", int.class).invoke(null, 0);
        Method gate = apiClass.getDeclaredMethod("isSigntureOk");
        gate.setAccessible(true);
        boolean allowed = (Boolean) gate.invoke(api);
        require(allowed, "independent standalone signer was rejected by API gate");
        result.putString("signature_gate", "allowed");
        waitUntil(new Check() { public boolean ok() throws Exception { return lastFragment(activity) != null; } }, "initial fragment did not appear", 20);
        final Object initial = lastFragment(activity);
        result.putString("initial_fragment", initial.getClass().getName());

        final Class<?> loginClass = target("org.rbmain.ui.LoginActivityAppp");
        final Class<?> mainClass = target("ir.resaneh1.iptv.activity.MainTabFragment");
        final Object[] mainHolder = new Object[1];
        final Throwable[] uiError = new Throwable[1];
        runOnMainSync(new Runnable() { public void run() {
            try {
                if (loginClass.isInstance(initial)) {
                    Class<?> config = target("org.rbmain.messenger.UserConfig");
                    Object userConfig = config.getMethod("getInstance", int.class).invoke(null, 0);
                    Class<?> userClass = target("org.rbmain.tgnet.TLRPC$TL_user");
                    Object user = userClass.getConstructor().newInstance();
                    userClass.getField("id").setInt(user, 424242);
                    userClass.getField("first_name").set(user, "Standalone");
                    userClass.getField("last_name").set(user, "Probe");
                    userClass.getField("phone").set(user, "0000000000");
                    userClass.getField("username").set(user, "");
                    userClass.getField("self").setBoolean(user, true);
                    config.getMethod("setCurrentUser", target("org.rbmain.tgnet.TLRPC$User")).invoke(userConfig, user);
                    privateCall(initial, "needFinishActivity", new Class<?>[] { boolean.class }, false);
                } else if (mainClass.isInstance(initial)) {
                    mainHolder[0] = initial;
                } else {
                    throw new AssertionError("unexpected initial fragment: " + initial.getClass().getName());
                }
            } catch (Throwable error) { uiError[0] = error; }
        }});
        if (uiError[0] != null) throw new AssertionError("synthetic post-auth transition failed", uiError[0]);

        waitUntil(new Check() { public boolean ok() throws Exception {
            Object current = lastFragment(activity);
            if (current == null || !mainClass.isInstance(current)) return false;
            mainHolder[0] = current;
            return true;
        }}, "post-auth MainTabFragment did not appear", 25);
        final Object main = mainHolder[0];
        result.putString("post_auth_fragment", main.getClass().getName());

        waitUntil(new Check() { public boolean ok() throws Exception {
            int count = (Integer) call(main, "getTabsCount", new Class<?>[0]);
            int selected = (Integer) call(main, "getSelectedTabIndex", new Class<?>[0]);
            return count >= 2 && selected == 0;
        }}, "fallback tabs did not render/select Home", 15);
        result.putString("tabs_count", String.valueOf(call(main, "getTabsCount", new Class<?>[0])));
        result.putString("initial_selection", String.valueOf(call(main, "getSelectedTabIndex", new Class<?>[0])));

        ViewGroup container = (ViewGroup) field(main, "fragmentContainer");
        require(container != null && container.getChildCount() > 0, "Home fragment has no visible content");
        View retry = (View) field(main, "btnRetry");
        require(retry == null || retry.getVisibility() == View.GONE, "retry overlay obscures fallback content");
        result.putString("home_content", String.valueOf(container.getChildCount()));
        capture("home");
        dismissChangelog();

        final Object recycler = field(main, "shortcutsListView");
        final boolean[] broughtForward = new boolean[1];
        final long focusStart = SystemClock.uptimeMillis();
        try {
            waitUntil(new Check() { public boolean ok() throws Exception {
                boolean focus = activity.hasWindowFocus();
                result.putString("focus_activity", String.valueOf(focus));
                result.putString("focus_decor", String.valueOf(activity.getWindow().getDecorView().hasWindowFocus()));
                result.putString("activity_finishing", String.valueOf(activity.isFinishing()));
                result.putString("activity_resumed", String.valueOf(target(ACTIVITY).getField("isResumed").getBoolean(null)));
                result.putString("window_visibility", String.valueOf(activity.getWindow().getDecorView().getWindowVisibility()));
                result.putString("recycler_shown", String.valueOf(((View) recycler).isShown()));
                Object holder = call(recycler, "findViewHolderForAdapterPosition", new Class<?>[] { int.class }, 1);
                result.putString("tab_holder", holder == null ? "null" : holder.getClass().getName());
                boolean shown = false;
                if (holder != null) {
                    View tab = (View) holder.getClass().getField("itemView").get(holder);
                    shown = tab.isShown();
                    result.putString("tab_shown", String.valueOf(shown));
                    result.putString("tab_enabled", String.valueOf(tab.isEnabled()));
                    result.putString("tab_attached", String.valueOf(tab.isAttachedToWindow()));
                    Rect rect = new Rect();
                    tab.getGlobalVisibleRect(rect);
                    result.putString("tab_rect", rect.toShortString());
                }
                int scroll = (Integer) call(recycler, "getScrollState", new Class<?>[0]);
                Object animator = call(recycler, "getItemAnimator", new Class<?>[0]);
                boolean running = animator != null && (Boolean) call(animator, "isRunning", new Class<?>[0]);
                result.putString("scroll_state", String.valueOf(scroll));
                result.putString("animator_running", String.valueOf(running));
                if (!focus && shown && scroll == 0 && !running) {
                    String active = accessibilityState();
                    result.putString("accessibility_package", active);
                    Object dialog = field(activity, "visibleDialog");
                    result.putString("visible_dialog", dialog == null ? "null" : dialog.getClass().getName() + ":" + call(dialog, "isShowing", new Class<?>[0]));
                    if (dialog instanceof android.app.Dialog && ((android.app.Dialog) dialog).isShowing()) {
                        ((android.app.Dialog) dialog).dismiss();
                        result.putString("dismissed_visible_dialog", "true");
                        return false;
                    }
                    if (!TARGET.equals(active) && !broughtForward[0] && SystemClock.uptimeMillis() - focusStart > 2000) {
                        broughtForward[0] = true;
                        Intent foreground = new Intent(Intent.ACTION_MAIN);
                        foreground.setClassName(TARGET, ACTIVITY);
                        foreground.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_NEW_TASK);
                        foreground.putExtra("fromIntro", true);
                        activity.startActivity(foreground);
                    }
                    if (TARGET.equals(active) && !changelogVisible()) return true;
                }
                return focus && shown && scroll == 0 && !running;
            }}, "Messenger tab did not become visible and idle in the target window", 12);
        } catch (AssertionError error) {
            result.putString("accessibility_package", accessibilityState());
            capture("focus");
            throw error;
        }
        waitForIdleSync();
        Object holder = call(recycler, "findViewHolderForAdapterPosition", new Class<?>[] { int.class }, 1);
        require(holder != null, "Messenger tab holder not found");
        final View tab = (View) holder.getClass().getField("itemView").get(holder);
        final Rect rect = new Rect();
        require(tab.getGlobalVisibleRect(rect) && rect.width() > 0 && rect.height() > 0, "Messenger tab is not visible");
        final int x = rect.centerX();
        final int y = rect.centerY();
        result.putString("touch_rect", rect.toShortString());
        result.putString("window_focus", String.valueOf(activity.hasWindowFocus()));
        result.putString("touch_hit", hit(activity.getWindow().getDecorView(), x, y, 0));
        result.putString("tab_clickable", String.valueOf(tab.isClickable()));
        Object listener = field(recycler, "onItemClickListener");
        result.putString("tab_listener", listener == null ? "null" : listener.getClass().getName());
        View icon = (View) field(tab, "iconView");
        Object receiver = call(icon, "getImageReceiver", new Class<?>[0]);
        Object drawable = call(receiver, "getDrawable", new Class<?>[0]);
        result.putString("messenger_icon", drawable == null ? "null" : drawable.getClass().getName());
        capture("home");
        touch(x, y);

        try {
            waitUntil(new Check() { public boolean ok() throws Exception {
                int selected = (Integer) call(main, "getSelectedTabIndex", new Class<?>[0]);
                return selected == 1;
            }}, "touch did not select Messenger", 8);
        } catch (AssertionError error) {
            result.putString("selection_after_touch", String.valueOf(call(main, "getSelectedTabIndex", new Class<?>[0])));
            result.putString("current_child", String.valueOf(field(recycler, "currentChildView")));
            result.putString("current_position", String.valueOf(field(recycler, "currentChildPosition")));
            capture("touch");
            throw error;
        }
        boolean messenger = (Boolean) call(main, "isMessengerTabsSelected", new Class<?>[0]);
        require(messenger, "Messenger selection flag is false at fallback index 1");
        Object current = privateCall(main, "getCurrentFragment", new Class<?>[0]);
        require(current != null && current.getClass().getName().contains("MessengerMainTabFragment"), "Messenger fragment did not render");
        require(container.getChildCount() > 0, "Messenger fragment has no visible content");
        result.putString("messenger_touch", "selected index 1");
        result.putString("messenger_fragment", current.getClass().getName());
        capture("messenger");
    }
}
