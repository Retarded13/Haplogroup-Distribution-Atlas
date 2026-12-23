package haploearth;

import haploearth.data.DemoData;
import haploearth.model.HeatPoint;
import haploearth.model.Dataset;
import haploearth.model.LineageType;
import haploearth.model.SampleRecord;
import haploearth.service.HaploAnalytics;
import haploearth.service.HaploFilter;
import java.util.List;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HaploAnalyticsTest {
    @Test
    void catalogRanksOnlyMarkersAvailableUnderTheCurrentFilters() {
        var records = List.of(
                new SampleRecord("1", "", LineageType.Y_DNA, "R1a", "P", "A", 48, 16, 3000, 0, "", "", "", "PASS", "v"),
                new SampleRecord("2", "", LineageType.Y_DNA, "r1a", "P", "B", 50, 20, 3200, 0, "", "", "", "PASS", "v"),
                new SampleRecord("3", "", LineageType.Y_DNA, "I2", "P", "A", 48, 16, 3000, 0, "", "", "", "PASS", "v"),
                new SampleRecord("4", "", LineageType.MT_DNA, "H1", "P", "A", 48, 16, 3000, 0, "", "", "", "PASS", "v"),
                new SampleRecord("5", "", LineageType.Y_DNA, "Q1", "P", "A", 48, 16, 6000, 0, "", "", "", "PASS", "v"));
        var dataset = new Dataset("test", "v", false, Instant.now(), records);
        var filter = new HaploFilter("I2", LineageType.Y_DNA, "P", 2000, 4000, true, "unrelated search");
        var analytics = new HaploAnalytics();
        var catalog = analytics.availableMarkers(dataset, filter);
        assertEquals(List.of(2, 1), catalog.stream().map(HaploAnalytics.MarkerCount::count).toList());
        assertTrue(catalog.getFirst().marker().equalsIgnoreCase("R1a"));

        var both = new HaploFilter("", null, "P", 2000, 4000, true, "");
        assertTrue(analytics.aggregate(dataset, both, 10, true).stream()
                .anyMatch(point -> point.lineageTypes().equals(java.util.Set.of(LineageType.Y_DNA, LineageType.MT_DNA))));
    }

    @Test
    void countModeUsesSameScaleAcrossDifferentSelections() {
        var records = List.of(
                new SampleRecord("y1", "", LineageType.Y_DNA, "I2", "P", "Site", 48, 16, 3_000, 0, "", "", "", "PASS", "v"),
                new SampleRecord("y2", "", LineageType.Y_DNA, "R1a", "P", "Site", 48, 16, 3_000, 0, "", "", "", "PASS", "v"));
        var dataset = new Dataset("test", "v", false, Instant.now(), records);
        var analytics = new HaploAnalytics();
        var marker = new HaploFilter("I2", LineageType.Y_DNA, "", 2_000, 4_000, false, "");
        var all = new HaploFilter("", LineageType.Y_DNA, "", 2_000, 4_000, false, "");
        HeatPoint selected = analytics.aggregate(dataset, marker, 10, true).getFirst();
        HeatPoint combined = analytics.aggregate(dataset, all, 10, true).getFirst();

        assertEquals(1, selected.selectedCount());
        assertEquals(100 * Math.log1p(1) / Math.log1p(128), selected.sharePercent(), .001);
        assertEquals(2, combined.selectedCount());
        assertTrue(combined.sharePercent() > selected.sharePercent());
    }

    @Test
    void markerSelectionIsExactAndAggregationIsBounded() {
        var dataset = DemoData.create();
        var filter = new HaploFilter("SYN-Y-A", null, "", 0, 20_000, true, "");
        var analytics = new HaploAnalytics();
        var filtered = analytics.filter(dataset, filter);
        assertFalse(filtered.isEmpty());
        assertTrue(filtered.stream().allMatch(r -> r.marker().equalsIgnoreCase("SYN-Y-A")));
        assertTrue(dataset.records().stream().anyMatch(r -> r.marker().equals("SYN-Y-A1")));
        var branchFilter = new HaploFilter("SYN-Y-A", null, "", 0, 20_000, true, "", true);
        assertTrue(analytics.filter(dataset, branchFilter).stream().anyMatch(r -> r.marker().equals("SYN-Y-A1")));
        List<HeatPoint> points = analytics.aggregate(dataset, filter, 10);
        assertFalse(points.isEmpty());
        assertTrue(points.size() <= 2_000);
        assertTrue(points.stream().allMatch(p -> p.sharePercent() >= 0 && p.sharePercent() <= 100));
        assertTrue(points.stream().noneMatch(HeatPoint::relativeDensity));
        assertTrue(dataset.records().stream().anyMatch(r -> r.lineageType() == LineageType.MT_DNA));
    }

    @Test
    void allMarkersUseRelativeRecordDensityInsteadOfUniformHundredPercent() {
        var dataset = DemoData.create();
        var filter = new HaploFilter("All markers", null, "", 0, 20_000, false, "");
        List<HeatPoint> points = new HaploAnalytics().aggregate(dataset, filter, 10);
        assertFalse(points.isEmpty());
        assertTrue(points.stream().allMatch(HeatPoint::relativeDensity));
        assertTrue(points.stream().anyMatch(point -> point.sharePercent() < 100));
    }

    @Test
    void russianAllFiltersAndDemoDataDescriptionMatchTheDataset() {
        var dataset = DemoData.create();
        var filter = new HaploFilter("Все маркеры", null, "Все группы", 0, 20_000, false, "");
        var analytics = new HaploAnalytics();

        assertTrue(dataset.synthetic());
        assertEquals(384, dataset.size());
        assertEquals(192, dataset.records().stream().filter(r -> r.lineageType() == LineageType.Y_DNA).count());
        assertEquals(192, dataset.records().stream().filter(r -> r.lineageType() == LineageType.MT_DNA).count());
        assertEquals(8, dataset.records().stream().map(SampleRecord::dateBp).distinct().count());
        assertEquals(6, dataset.records().stream().map(SampleRecord::locality).distinct().count());
        assertFalse(filter.hasMarker());
        assertFalse(filter.hasPopulation());
        assertEquals(384, analytics.filter(dataset, filter).size());
        assertTrue(analytics.aggregate(dataset, filter, 10).stream().allMatch(HeatPoint::relativeDensity));
    }

    @Test
    void markerShareUsesSameLineageCallsAsItsDenominator() {
        var records = List.of(
                new SampleRecord("y1", "", LineageType.Y_DNA, "H1", "P", "Site", 48, 16, 3_000, 80, "", "", "", "PASS", "v"),
                new SampleRecord("y2", "", LineageType.Y_DNA, "I2", "P", "Site", 48.1, 16.1, 3_100, 80, "", "", "", "PASS", "v"),
                new SampleRecord("m1", "", LineageType.MT_DNA, "U5", "P", "Site", 48.2, 16.2, 3_050, 80, "", "", "", "PASS", "v"));
        var dataset = new Dataset("test", "v", false, Instant.now(), records);
        var filter = new HaploFilter("H1", null, "", 2_000, 4_000, false, "");
        HeatPoint point = new HaploAnalytics().aggregate(dataset, filter, 10).get(0);
        assertEquals(2, point.totalCount());
        assertEquals(50, point.sharePercent(), .001);
    }
}
