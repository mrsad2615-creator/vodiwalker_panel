package app.kairos.productivity;

/** Pure policy shared by widget renderers; never writes application data. */
final class WidgetPolicy {
    private WidgetPolicy() {}
    /** Three deliberate size tiers: summary, one-task glance, full three-task list. */
    static int dailyRows(int minHeightDp) {
        if (minHeightDp >= 260) return 3;
        if (minHeightDp >= 200) return 1;
        return 0;
    }

    static boolean annualShowChart(int minHeightDp) { return minHeightDp >= 155; }
    static boolean annualShowDetails(int minHeightDp) { return minHeightDp >= 220; }
    static boolean fresh(String snapshotDay, String today) {
        return snapshotDay != null && today != null && today.equals(snapshotDay);
    }
    static boolean safeTaskId(String id) {
        return id != null && id.matches("[A-Za-z0-9_-]{1,100}");
    }

    /**
     * Line height used for layout budgets, in em. The widget fonts (Estedad,
     * API 26+) measure 1.525 em regular and 1.570 em bold (hhea, no line gap);
     * 1.6 covers both with room for pixel rounding. Older devices use a
     * shorter system line, so the budget only errs on the safe side.
     */
    static final float LINE_FACTOR = 1.6f;
    static float line(float sp, float fontScale) { return sp * fontScale * LINE_FACTOR; }

    /**
     * Which «امروز در یک نگاه» sections fit a widget this tall (dp) at this
     * font scale: {reason line, compact summary, stats row, habit rows (0-2),
     * reminder rows (0-3)}. A section is added only when all of it fits, in
     * order of use; the numbers mirror the paddings in agenda_widget.xml.
     */
    static int[] agendaLayout(int heightDp, float fontScale) {
        float fs = Math.max(0.85f, Math.min(2f, fontScale));
        float h = heightDp;
        float header = Math.max(48f, line(14, fs) + line(9, fs) + 1f);
        float used = 11f + header + 16f + line(13, fs);
        float why = 2f + line(10, fs);
        if (h < used + why) return new int[] { 0, 0, 0, 0, 0 };
        used += why;
        float stats = 5f + 9f + line(9, fs) + line(12, fs) + 5f;
        float habitRow = 4f + Math.max(32f, line(11, fs) + 8f);
        if (h < used + stats + habitRow) {
            return new int[] { 1, h >= used + 3f + line(10, fs) ? 1 : 0, 0, 0, 0 };
        }
        used += stats + habitRow;
        int habitRows = 1;
        int reminders = 0;
        float reminderHead = 6f + line(10, fs);
        float reminderRow = 3f + Math.max(28f, line(11, fs) + 8f);
        // Strict order, so a taller widget never shows less: the first reminder,
        // then a second habit row, then up to two more reminders.
        if (h >= used + reminderHead + reminderRow) {
            reminders = 1;
            used += reminderHead + reminderRow;
            if (h >= used + habitRow - 1f) {
                habitRows = 2;
                used += habitRow - 1f;
                while (reminders < 3 && h >= used + reminderRow) { reminders++; used += reminderRow; }
            }
        }
        return new int[] { 1, 0, 1, habitRows, reminders };
    }

    /** Indices of the first {@code max} times still ahead of {@code now}, in their order. */
    static int[] upcoming(long[] times, long now, int max) {
        if (times == null || max <= 0) return new int[0];
        int[] picked = new int[Math.min(max, times.length)];
        int count = 0;
        for (int i = 0; i < times.length && count < picked.length; i++) {
            if (times[i] > now) picked[count++] = i;
        }
        if (count == picked.length) return picked;
        int[] trimmed = new int[count];
        System.arraycopy(picked, 0, trimmed, 0, count);
        return trimmed;
    }

    static int percent(long done, long total) {
        if (total <= 0 || done <= 0) return 0;
        return (int) Math.min(100L, Math.round(100.0 * done / total));
    }

    static String faDigits(String value) {
        if (value == null) return "";
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            out.append(c >= '0' && c <= '9' ? (char) ('\u06F0' + (c - '0')) : c);
        }
        return out.toString();
    }

    /** Short band names for the widget's pill (the app's long labels do not fit). */
    static String bandLabel(String band) {
        if ("now".equals(band)) return "اکنون";
        if ("next".equals(band)) return "بعدی";
        if ("later".equals(band)) return "بعداً";
        return "کار بعدی";
    }

    static String habitStateLabel(String state) {
        if ("done".equals(state)) return "انجام‌شده";
        if ("partial".equals(state)) return "نیمه‌کاره";
        if ("missed".equals(state)) return "انجام‌نشده";
        return "هنوز ثبت نشده";
    }

    /** What a reminder is about when its title is hidden. */
    static String sourceLabel(String source) {
        if ("task".equals(source)) return "یادآور کار";
        if ("habit".equals(source)) return "یادآور عادت";
        return "یادآور";
    }
}
