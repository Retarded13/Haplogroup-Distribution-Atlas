package haploearth.service;

import haploearth.model.Dataset;
import haploearth.model.HeatPoint;
import haploearth.model.LineageType;
import haploearth.model.SampleRecord;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;

public final class HaploAnalytics {
    public List<SampleRecord> filter(Dataset dataset, HaploFilter filter) {
        Predicate<SampleRecord> predicate = record -> {
            if (filter.lineageType() != null && record.lineageType() != filter.lineageType()) return false;
            if (!record.overlapsPeriod(filter.fromBp(), filter.toBp())) return false;
            if (filter.qualityPassOnly() && !record.qualityPass()) return false;
            if (filter.hasPopulation() && !record.population().equals(filter.population())) return false;
            if (filter.hasMarker() && !markerMatches(record.marker(), filter.marker(), filter.includeDescendants())) return false;
            if (!filter.search().isBlank()) {
                String haystack = (record.sampleId() + " " + record.placeLabel() + " " + record.marker()).toLowerCase(Locale.ROOT);
                if (!haystack.contains(filter.search())) return false;
            }
            return true;
        };
        return dataset.records().stream().filter(predicate).toList();
    }

    public List<HeatPoint> aggregate(Dataset dataset, HaploFilter filter, int cellDegrees) {
        return aggregate(dataset, filter, cellDegrees, false);
    }

    public List<HeatPoint> aggregate(Dataset dataset, HaploFilter filter, int cellDegrees, boolean countHeat) {
        int cell = Math.max(1, Math.min(30, cellDegrees));
        LineageType denominatorLineage = filter.lineageType();
        if (denominatorLineage == null && filter.hasMarker()) {
            List<LineageType> markerTypes = dataset.records().stream().filter(record -> markerMatches(record.marker(), filter.marker(), filter.includeDescendants()))
                    .map(SampleRecord::lineageType).distinct().limit(2).toList();
            if (markerTypes.size() == 1) denominatorLineage = markerTypes.get(0);
        }
        HaploFilter denominatorFilter = new HaploFilter("", denominatorLineage, filter.population(),
                filter.fromBp(), filter.toBp(), filter.qualityPassOnly(), "");
        List<SampleRecord> universe = filter(dataset, denominatorFilter);
        Map<Cell, List<SampleRecord>> cells = universe.stream().collect(Collectors.groupingBy(
                record -> Cell.from(record, cell), LinkedHashMap::new, Collectors.toList()));
        int maxCellCount = cells.values().stream().mapToInt(List::size).max().orElse(1);
        boolean relativeDensity = !filter.hasMarker();
        return cells.entrySet().stream().map(entry -> {
            List<SampleRecord> rows = entry.getValue();
            var selectedLines = java.util.EnumSet.noneOf(LineageType.class);
            int selected = 0;
            double sumBp = 0;
            for (SampleRecord row : rows) {
                if (filter.hasMarker() && !markerMatches(row.marker(), filter.marker(), filter.includeDescendants())) continue;
                selected++;
                selectedLines.add(row.lineageType());
                sumBp += row.dateBp();
            }
            if (selected == 0) return null;
            Cell key = entry.getKey();
            double intensity = countHeat ? Math.min(100, 100 * Math.log1p(selected) / Math.log1p(128))
                    : relativeDensity ? 100.0 * selected / maxCellCount : 100.0 * selected / rows.size();
            return new HeatPoint(key.latitude(), key.longitude(), intensity,
                    selected, rows.size(), filter.marker(), sumBp / selected, relativeDensity, selectedLines);
        }).filter(java.util.Objects::nonNull).sorted(Comparator.comparingDouble(HeatPoint::sharePercent).reversed()
                        .thenComparing(Comparator.comparingInt(HeatPoint::selectedCount).reversed())).limit(2_000).toList();
    }

    public record MarkerCount(String marker, int count) { }

    public List<MarkerCount> availableMarkers(Dataset dataset, HaploFilter context) {
        HaploFilter selection = new HaploFilter("", context.lineageType(), context.population(),
                context.fromBp(), context.toBp(), context.qualityPassOnly(), "");
        var groups = new java.util.TreeMap<String, Integer>(String.CASE_INSENSITIVE_ORDER);
        for (SampleRecord row : filter(dataset, selection)) {
            groups.merge(row.marker(), 1, Integer::sum);
        }
        return groups.entrySet().stream()
                .map(entry -> new MarkerCount(entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparingInt(MarkerCount::count).reversed()
                        .thenComparing(MarkerCount::marker, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public List<Double> timeline(Dataset dataset, HaploFilter filter) {
        return filter(dataset, filter).stream().map(SampleRecord::dateBp).distinct().sorted(Comparator.reverseOrder()).toList();
    }

    public static boolean markerMatches(String actual, String selected, boolean includeDescendants) {
        if (selected == null || selected.isBlank() || selected.equals("All markers") || selected.equals("Все маркеры")) return true;
        return actual.equalsIgnoreCase(selected) || (includeDescendants && actual.toLowerCase(Locale.ROOT).startsWith(selected.toLowerCase(Locale.ROOT)));
    }

    private record Cell(int row, int col, int size) {
        static Cell from(SampleRecord record, int size) {
            int row = (int) Math.floor((record.latitude() + 90) / size);
            int col = (int) Math.floor((record.longitude() + 180) / size);
            return new Cell(row, col, size);
        }
        double latitude() { return Math.min(90, row * size - 90 + size / 2.0); }
        double longitude() { return Math.min(180, col * size - 180 + size / 2.0); }
    }
}
