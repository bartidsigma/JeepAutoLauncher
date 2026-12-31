package pl.barti.jeeplauncher;

import static pl.barti.jeeplauncher.RoutePolicy.*;
import static pl.barti.jeeplauncher.RoutePolicy.State.*;

// Run with assertions enabled (-ea).
public class RoutePolicyTest {
    public static void main(String[] args) {
        assert classify("navigation", null, false, false) == ACTIVE;
        assert classify(null, "NAVIGATION_CHANNEL", true, false) == ACTIVE;
        assert classify(null, "turn_by_turn", true, false) == ACTIVE;
        assert classify(null, "guidance", false, false) == UNKNOWN;
        assert classify(null, "unknown", true, false) == UNKNOWN;
        assert classify("navigation", null, true, true) == IDLE;
        assert classify("progress", null, true, false) == IDLE;
        assert classify(null, "offline_maps", true, false) == IDLE;
        assert classify(null, "location_sharing", true, false) == IDLE;
        assert classify(null, null, false, false) == IDLE;
        assert inWindow(1320, 120, 60, 7, true); // Friday night
        assert !inWindow(1320, 120, 60, 2, true); // Sunday night
        assert inWindow(1320, 120, 60, 1, false);
        assert !inWindow(1320, 120, 121, 3, true);
        assert inWindow(360, 540, 360, 2, true);
        assert inWindow(360, 540, 540, 6, true);
        assert !inWindow(360, 540, 500, 7, true);
        assert !inWindow(360, 540, 541, 2, true);
        System.out.println("OK");
    }
}
