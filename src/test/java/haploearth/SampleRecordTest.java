package haploearth;

import haploearth.model.LineageType;
import haploearth.model.SampleRecord;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SampleRecordTest {
    @Test
    void rejectsInvalidCoordinates() {
        assertThrows(IllegalArgumentException.class, () -> new SampleRecord("s", "", LineageType.Y_DNA, "H1", "", "", 95, 0, 100, 0, "", "", "", "Pass", "v"));
        assertThrows(IllegalArgumentException.class, () -> new SampleRecord("s", "", LineageType.Y_DNA, "H1", "", "", 0, 181, 100, 0, "", "", "", "Pass", "v"));
    }

    @Test
    void keepsUnknownDateUncertaintyAndDoesNotTreatUnknownQualityAsPass() {
        SampleRecord record = new SampleRecord("s", "", LineageType.Y_DNA, "H1", "", "", 0, 0,
                100, Double.NaN, "", "", "", "", "v");
        assertEquals("uncertainty not reported", record.dateUncertaintyLabel());
        assertFalse(record.qualityPass());
    }

    @Test
    void dateRangeOverlapsWhenReportedStandardDeviationIntersects() {
        SampleRecord record = new SampleRecord("s", "", LineageType.Y_DNA, "H1", "", "", 0, 0,
                100, 25, "", "", "", "PASS", "v");
        assertTrue(record.overlapsPeriod(120, 140));
        assertFalse(record.overlapsPeriod(126, 140));
    }
}
