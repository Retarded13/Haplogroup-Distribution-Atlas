package haploearth.model;

import java.util.Set;

public record HeatPoint(
        double latitude,
        double longitude,
        double sharePercent,
        int selectedCount,
        int totalCount,
        String marker,
        double representativeBp,
        boolean relativeDensity,
        Set<LineageType> lineageTypes) {

    public HeatPoint {
        lineageTypes = Set.copyOf(lineageTypes);
    }

    public HeatPoint(double latitude, double longitude, double sharePercent, int selectedCount, int totalCount,
                     String marker, double representativeBp, boolean relativeDensity) {
        this(latitude, longitude, sharePercent, selectedCount, totalCount, marker, representativeBp,
                relativeDensity, Set.of());
    }
}
