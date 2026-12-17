package ir.medu.shad.graphics.test;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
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

    private void runProbe() throws Exception {
        result.putString("mode", "offline synthetic post-auth; no credentials or live service calls");
        require(TARGET.equals(getTargetContext().getPackageName()), "wrong target package");
        result.putString("package", TARGET);

        Class<?> helper = target("ir.resaneh1.iptv.activity.StandaloneShortcuts");
        ArrayList<?> fallback = (ArrayList<?>) helper.getMethod("fallback").invoke(null);
        require(fallback.size() == 2, "fallback shortcut count is not two");
        result.putString("fallback_count", String.valueOf(fallback.size()));

        getTargetContext().getSharedPreferences("newPref_0", 0).edit().putString("lastUpdatePopupVersion", "4.0.1").commit();

        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.setClassName(TARGET, ACTIVITY);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        intent.putExtra("fromIntro", true);
        final Activity activity = startActivitySync(intent);
        require(activity != null, "launch activity did not start");
        result.putString("launch_activity", activity.getClass().getName());
        result.putString("launch_finishing", String.valueOf(activity.isFinishing()));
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

        Object recycler = field(main, "shortcutsListView");
        Object holder = call(recycler, "findViewHolderForAdapterPosition", new Class<?>[] { int.class }, 1);
        require(holder != null, "Messenger tab holder not found");
        final View tab = (View) holder.getClass().getField("itemView").get(holder);
        final Rect rect = new Rect();
        require(tab.getGlobalVisibleRect(rect) && rect.width() > 0 && rect.height() > 0, "Messenger tab is not visible");
        final float x = rect.centerX();
        final float y = rect.centerY();
        long now = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0);
        MotionEvent up = MotionEvent.obtain(now + 70, now + 70, MotionEvent.ACTION_UP, x, y, 0);
        sendPointerSync(down);
        sendPointerSync(up);
        down.recycle();
        up.recycle();

        waitUntil(new Check() { public boolean ok() throws Exception {
            int selected = (Integer) call(main, "getSelectedTabIndex", new Class<?>[0]);
            return selected == 1;
        }}, "touch did not select Messenger", 8);
        boolean messenger = (Boolean) call(main, "isMessengerTabsSelected", new Class<?>[0]);
        require(messenger, "Messenger selection flag is false at fallback index 1");
        Object current = privateCall(main, "getCurrentFragment", new Class<?>[0]);
        require(current != null && current.getClass().getName().contains("MessengerMainTabFragment"), "Messenger fragment did not render");
        require(container.getChildCount() > 0, "Messenger fragment has no visible content");
        result.putString("messenger_touch", "selected index 1");
        result.putString("messenger_fragment", current.getClass().getName());
    }
}
