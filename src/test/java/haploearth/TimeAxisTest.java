package haploearth;

import haploearth.service.TimeAxis;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TimeAxisTest {
    @Test void restoringSliderPositionClampsToTheSelectedMarkersDates() {
        var dates = TimeAxis.regular(List.of(5200.0, 0.0));
        assertEquals(0, TimeAxis.positionOf(dates, 53_950), 1e-9);
        assertEquals(dates.size() - 1, TimeAxis.positionOf(dates, -5), 1e-9);
        double position = TimeAxis.positionOf(dates, 727);
        assertEquals(727, TimeAxis.interpolate(dates, position), 1e-9);
        assertEquals(0, TimeAxis.positionOf(List.of(55.0), 0), 1e-9);
    }

    @Test void irregularDatesBecomeEqualIntervalsWithBothEndpoints() {
        var axis = TimeAxis.regular(List.of(12000.0, 11990.0, 200.0));
        assertEquals(12000, axis.getFirst(), 1e-9);
        assertEquals(200, axis.getLast(), 1e-9);
        for (int i = 1; i < axis.size(); i++) assertEquals(100, axis.get(i - 1) - axis.get(i), 1e-9);
        assertEquals(11950, TimeAxis.interpolate(axis, .5), 1e-9);
    }
    @Test void emptySingleAndLargeRangesStayBounded() {
        assertTrue(TimeAxis.regular(List.of()).isEmpty());
        assertEquals(List.of(42.0), TimeAxis.regular(List.of(42.0, 42.0)));
        var axis = TimeAxis.regular(List.of(200000.0, 0.0));
        assertEquals(241, axis.size());
        assertEquals(200000, TimeAxis.interpolate(axis, -1), 1e-9);
        assertEquals(0, TimeAxis.interpolate(axis, 1000), 1e-9);
    }
}
