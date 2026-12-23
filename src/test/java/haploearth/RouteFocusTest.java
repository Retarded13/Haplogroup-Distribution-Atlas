package haploearth;

import haploearth.model.LineageType;
import haploearth.model.SampleRecord;
import haploearth.service.ObservationRoute;
import haploearth.service.RouteFocus;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RouteFocusTest {
    @Test void selectingOneBranchKeepsItsWholeChainAndHidesOtherGroups() {
        var a = point("a", 0);
        var b = point("b", 1);
        var c = point("c", 2);
        var d = point("d", 3);
        var e = point("e", 30);
        var f = point("f", 31);
        var isolated = point("isolated", 60);
        var ab = link(a, b);
        var bc = link(b, c);
        var bd = link(b, d);
        var ef = link(e, f);
        var trace = new ObservationRoute.Trace(List.of(a, b, c, d, e, f, isolated), List.of(ab, bc, bd, ef));
        var focus = new RouteFocus();
        assertFalse(focus.select(trace, isolated));
        assertTrue(focus.select(trace, d));
        assertEquals(new ObservationRoute.Trace(List.of(a, b, c, d), List.of(ab, bc, bd)), focus.apply(trace));
        focus.clear();
        assertSame(trace, focus.apply(trace));
    }

    @Test void selectionTracksSharedPeopleAcrossPeriodsAndSurvivesAnEmptyPeriod() {
        var a = point("a", 0);
        var b = point("b", 1);
        var c = point("c", 2);
        var e = point("e", 30);
        var f = point("f", 31);
        var focus = new RouteFocus();
        assertTrue(focus.select(new ObservationRoute.Trace(List.of(a, b), List.of(link(a, b))), a));
        var unrelated = new ObservationRoute.Trace(List.of(e, f), List.of(link(e, f)));
        assertEquals(ObservationRoute.Trace.EMPTY, focus.apply(unrelated));
        assertTrue(focus.active());
        var extended = new ObservationRoute.Trace(List.of(b, c, e, f), List.of(link(b, c), link(e, f)));
        assertEquals(List.of(link(b, c)), focus.apply(extended).links());
    }

    private static SampleRecord point(String id, double lon) {
        return new SampleRecord(id, id, LineageType.Y_DNA, "I2", "Test", "Site", 45, lon,
                3000, 0, "", "", "", "PASS", "test");
    }

    private static ObservationRoute.Link link(SampleRecord a, SampleRecord b) {
        return new ObservationRoute.Link(a, b, false);
    }
}
