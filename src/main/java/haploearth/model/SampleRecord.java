package haploearth.model;

import java.util.Objects;

public record SampleRecord(
        String sampleId,
        String individualId,
        LineageType lineageType,
        String marker,
        String population,
        String locality,
        double latitude,
        double longitude,
        double dateBp,
        double dateSdBp,
        String dateText,
        String sourceUrl,
        String publicationDoi,
        String quality,
        String sourceVersion) {

    public SampleRecord {
        requireText(sampleId, "sampleId");
        requireText(marker, "marker");
        Objects.requireNonNull(lineageType, "lineageType");
        if (!Double.isFinite(latitude) || latitude < -90 || latitude > 90) {
            throw new IllegalArgumentException("Широта должна быть в диапазоне от -90 до 90");
        }
        if (!Double.isFinite(longitude) || longitude < -180 || longitude > 180) {
            throw new IllegalArgumentException("Долгота должна быть в диапазоне от -180 до 180");
        }
        if (!Double.isFinite(dateBp) || dateBp < 0 || dateBp > 200_000) {
            throw new IllegalArgumentException("Дата BP должна быть в диапазоне от 0 до 200 000");
        }
        if ((!Double.isNaN(dateSdBp) && !Double.isFinite(dateSdBp)) || dateSdBp < 0 || dateSdBp > 100_000) {
            throw new IllegalArgumentException("Неопределённость даты должна быть в диапазоне от 0 до 100 000");
        }
        population = clean(population);
        locality = clean(locality);
        dateText = clean(dateText);
        sourceUrl = clean(sourceUrl);
        publicationDoi = clean(publicationDoi);
        quality = clean(quality);
        sourceVersion = clean(sourceVersion);
    }

    public String placeLabel() {
        if (!locality.isBlank() && !population.isBlank()) {
            return locality + ", " + population;
        }
        return !locality.isBlank() ? locality : population;
    }

    public String dateLabel() {
        if (!dateText.isBlank()) {
            return dateText;
        }
        return String.format(java.util.Locale.ROOT, "%.0f BP", dateBp);
    }

    public String dateUncertaintyLabel() {
        return Double.isNaN(dateSdBp) ? "uncertainty not reported" : "±" + Math.round(dateSdBp) + " years";
    }

    public boolean overlapsPeriod(double fromBp, double toBp) {
        double uncertainty = Double.isNaN(dateSdBp) ? 0 : dateSdBp;
        return dateBp + uncertainty >= fromBp && dateBp - uncertainty <= toBp;
    }

    public boolean qualityPass() {
        return quality.equalsIgnoreCase("pass") || quality.equalsIgnoreCase("passed")
                || quality.equalsIgnoreCase("merge_pass");
    }

    private static String clean(String value) {
        return value == null || value.equals("..") || value.equalsIgnoreCase("n/a") ? "" : value.trim();
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " is required");
        }
    }
}
