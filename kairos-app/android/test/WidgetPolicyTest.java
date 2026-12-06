package app.kairos.productivity;

public final class WidgetPolicyTest {
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Widget policy failed");
    }
    public static void main(String[] args) {
        check(WidgetPolicy.dailyRows(0) == 0);
        check(WidgetPolicy.dailyRows(154) == 0);
        check(WidgetPolicy.dailyRows(155) == 1);
        check(WidgetPolicy.dailyRows(214) == 1);
        check(WidgetPolicy.dailyRows(215) == 2);
        check(WidgetPolicy.dailyRows(279) == 2);
        check(WidgetPolicy.dailyRows(280) == 3);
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
    }
}
