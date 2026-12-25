package app.kairos.productivity;

public final class WidgetPolicyTest {
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Widget policy failed");
    }
    public static void main(String[] args) {
        check(WidgetPolicy.dailyRows(0) == 0);
        check(WidgetPolicy.dailyRows(199) == 0);
        check(WidgetPolicy.dailyRows(200) == 1);
        check(WidgetPolicy.dailyRows(259) == 1);
        check(WidgetPolicy.dailyRows(260) == 3);
        check(!WidgetPolicy.annualShowChart(154));
        check(WidgetPolicy.annualShowChart(155));
        check(!WidgetPolicy.annualShowDetails(219));
        check(WidgetPolicy.annualShowDetails(220));
        check(WidgetPolicy.fresh("2026-11-20", "2026-11-20"));
        check(!WidgetPolicy.fresh("2026-11-19", "2026-11-20"));
        check(!WidgetPolicy.fresh(null, "2026-11-20"));
        check(WidgetPolicy.safeTaskId("tsk-1_a"));
        check(!WidgetPolicy.safeTaskId("../task?delete=1"));
        check(!WidgetPolicy.safeTaskId(""));
        check(!WidgetPolicy.safeTaskId(null));

        // «امروز در یک نگاه»: {reason, compact summary, stats, habit rows, reminder rows}.
        // A budgeted line is never shorter than the real one: Estedad Bold is 1.570 em (hhea), the tallest widget font.
        check(WidgetPolicy.line(13, 1f) >= 13f * 1.570f && WidgetPolicy.line(10, 1.3f) >= 10f * 1.3f * 1.570f);
        // So a 200 dp widget stays a summary: the stats row and a habit row need 203 dp.
        check(WidgetPolicy.agendaLayout(200, 1f)[1] == 1 && WidgetPolicy.agendaLayout(200, 1f)[2] == 0);
        int[] tiny = WidgetPolicy.agendaLayout(96, 1f);
        check(tiny[0] == 0 && tiny[1] == 0 && tiny[2] == 0);
        int[] compact = WidgetPolicy.agendaLayout(120, 1f);
        check(compact[0] == 1 && compact[1] == 0 && compact[2] == 0 && compact[3] == 0 && compact[4] == 0);
        check(WidgetPolicy.agendaLayout(150, 1f)[1] == 1);
        int[] medium = WidgetPolicy.agendaLayout(210, 1f);
        check(medium[1] == 0 && medium[2] == 1 && medium[3] == 1 && medium[4] == 0);
        int[] mediumTall = WidgetPolicy.agendaLayout(260, 1f);
        check(mediumTall[3] == 1 && mediumTall[4] == 1);
        check(WidgetPolicy.agendaLayout(300, 1f)[3] == 2 && WidgetPolicy.agendaLayout(300, 1f)[4] == 1);
        int[] large = WidgetPolicy.agendaLayout(330, 1f);
        check(large[3] == 2 && large[4] == 2);
        check(WidgetPolicy.agendaLayout(360, 1f)[4] == 3);
        check(WidgetPolicy.agendaLayout(900, 1f)[3] == 2 && WidgetPolicy.agendaLayout(900, 1f)[4] == 3);
        // Larger text needs more room, so the same height holds fewer sections.
        check(WidgetPolicy.agendaLayout(210, 1.3f)[2] == 0);
        check(WidgetPolicy.agendaLayout(330, 1.3f)[4] < large[4]);
        // Taller never shows less (the compact summary gives way to the full stats row).
        for (float scale : new float[] { 1f, 1.3f, 2f }) {
            int[] previous = WidgetPolicy.agendaLayout(0, scale);
            for (int h = 1; h <= 600; h++) {
                int[] current = WidgetPolicy.agendaLayout(h, scale);
                check(current[0] >= previous[0] && current[2] >= previous[2] && current[3] >= previous[3] && current[4] >= previous[4]);
                check(current[1] == 0 || current[2] == 0);
                previous = current;
            }
        }
        int[] ahead = WidgetPolicy.upcoming(new long[] { 100L, 200L, 300L, 400L }, 150L, 2);
        check(ahead.length == 2 && ahead[0] == 1 && ahead[1] == 2);
        check(WidgetPolicy.upcoming(new long[] { 100L }, 150L, 3).length == 0);
        check(WidgetPolicy.upcoming(new long[] { 100L, 200L }, 150L, 3).length == 1);
        check(WidgetPolicy.upcoming(null, 0L, 3).length == 0);
        check(WidgetPolicy.upcoming(new long[] { 100L }, 0L, 0).length == 0);
        check(WidgetPolicy.percent(1, 3) == 33 && WidgetPolicy.percent(5, 4) == 100 && WidgetPolicy.percent(3, 0) == 0 && WidgetPolicy.percent(0, 5) == 0);
        check(WidgetPolicy.faDigits("14:05").equals("\u06F1\u06F4:\u06F0\u06F5"));
        check(WidgetPolicy.faDigits(null).isEmpty());
        check(WidgetPolicy.bandLabel("now").equals("اکنون") && WidgetPolicy.bandLabel("other").equals("کار بعدی"));
        check(WidgetPolicy.habitStateLabel("missed").equals("انجام‌نشده") && WidgetPolicy.habitStateLabel("open").equals("هنوز ثبت نشده"));
        check(WidgetPolicy.sourceLabel("habit").equals("یادآور عادت") && WidgetPolicy.sourceLabel("custom").equals("یادآور"));
    }
}
