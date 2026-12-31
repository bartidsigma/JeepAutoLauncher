package pl.barti.jeeplauncher;

import java.util.Locale;

public final class RoutePolicy {
    public enum State { ACTIVE, IDLE, UNKNOWN }

    static State classify(String category, String channel, boolean ongoing, boolean summary) {
        if (summary) return State.IDLE;
        if ("navigation".equals(category)) return State.ACTIVE;
        String id = channel == null ? "" : channel.toLowerCase(Locale.ROOT);
        if (id.contains("navigation") || id.contains("turn_by_turn") || id.contains("guidance"))
            return ongoing ? State.ACTIVE : State.UNKNOWN;
        if (!ongoing || "progress".equals(category) || id.contains("download")
                || id.contains("offline") || id.contains("location_sharing"))
            return State.IDLE;
        return State.UNKNOWN;
    }

    static boolean inWindow(int from, int to, int now, int day, boolean weekdays) {
        boolean overnight = from > to;
        if (overnight ? now < from && now > to : now < from || now > to) return false;
        // Calendar.SUNDAY = 1. The early part belongs to the previous day.
        if (overnight && now <= to) day = day == 1 ? 7 : day - 1;
        return !weekdays || (day >= 2 && day <= 6);
    }
}
