package haploearth.service;

import haploearth.model.LineageType;

public record HaploFilter(
        String marker,
        LineageType lineageType,
        String population,
        double fromBp,
        double toBp,
        boolean qualityPassOnly,
        String search,
        boolean includeDescendants) {

    public HaploFilter(String marker, LineageType lineageType, String population, double fromBp, double toBp,
                       boolean qualityPassOnly, String search) {
        this(marker, lineageType, population, fromBp, toBp, qualityPassOnly, search, false);
    }

    public HaploFilter {
        marker = marker == null ? "" : marker.trim();
        population = population == null ? "" : population.trim();
        search = search == null ? "" : search.trim().toLowerCase(java.util.Locale.ROOT);
        if (fromBp > toBp) {
            double swap = fromBp;
            fromBp = toBp;
            toBp = swap;
        }
    }

    public boolean hasMarker() { return !marker.isBlank() && !marker.equals("All markers") && !marker.equals("Все маркеры"); }
    public boolean hasPopulation() { return !population.isBlank() && !population.equals("All populations") && !population.equals("Все группы"); }
}
