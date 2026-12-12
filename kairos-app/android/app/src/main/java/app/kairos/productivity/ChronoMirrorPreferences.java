package app.kairos.productivity;

/** Keys owned by the transient notification mirror, not user preferences. */
final class ChronoMirrorPreferences {
    interface RemoveKey { void remove(String key); }

    static void clearMirror(RemoveKey remove) {
        for (String key : new String[] {
                "label", "subtitle", "segmentKind", "remaining", "total", "elapsed", "anchor",
                "present", "completed", "endAt", "running"
        }) remove.remove(key);
    }

    private ChronoMirrorPreferences() {}
}
