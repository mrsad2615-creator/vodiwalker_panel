package app.kairos.productivity;

import java.util.HashMap;
import java.util.Map;

/** JVM test: stopping the transient mirror must not reset user preferences. */
public final class ChronoMirrorPreferencesTest {
    public static void main(String[] args) {
        for (boolean enabled : new boolean[] { true, false }) {
            Map<String, Object> prefs = new HashMap<>();
            prefs.put("soundEnabled", enabled);
            prefs.put("futureUserPreference", "keep");
            for (String key : new String[] { "label", "subtitle", "segmentKind", "remaining", "total", "elapsed",
                    "anchor", "present", "completed", "endAt", "running" }) prefs.put(key, 1);
            ChronoMirrorPreferences.clearMirror(prefs::remove);
            if (prefs.size() != 2 || !Boolean.valueOf(enabled).equals(prefs.get("soundEnabled"))
                    || !"keep".equals(prefs.get("futureUserPreference"))) throw new AssertionError(prefs);
        }
        System.out.println("ChronoMirrorPreferences: stopped mirror preserves preferences");
    }
}
