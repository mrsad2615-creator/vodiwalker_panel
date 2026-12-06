package app.kairos.productivity;

/** Pure policy shared by widget renderers; never writes application data. */
final class WidgetPolicy {
    private WidgetPolicy() {}
    /** Three deliberate size tiers: glance summary, one useful task, full task list. */
    static int dailyRows(int minHeightDp) {
        if (minHeightDp >= 280) return 3;
        if (minHeightDp >= 215) return 2;
        if (minHeightDp >= 155) return 1;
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
}
