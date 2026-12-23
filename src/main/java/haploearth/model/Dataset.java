package haploearth.model;

import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

public final class Dataset {
    private final String name;
    private final String version;
    private final boolean synthetic;
    private final Instant retrievedAt;
    private final List<SampleRecord> records;

    public Dataset(String name, String version, boolean synthetic, Instant retrievedAt, Collection<SampleRecord> records) {
        this.name = name == null ? "Dataset" : name;
        this.version = version == null ? "" : version;
        this.synthetic = synthetic;
        this.retrievedAt = retrievedAt == null ? Instant.now() : retrievedAt;
        this.records = records.stream()
                .sorted(Comparator.comparingDouble(SampleRecord::dateBp).reversed().thenComparing(SampleRecord::sampleId))
                .toList();
    }

    public String name() { return name; }
    public String version() { return version; }
    public boolean synthetic() { return synthetic; }
    public Instant retrievedAt() { return retrievedAt; }
    public List<SampleRecord> records() { return records; }
    public int size() { return records.size(); }

    public List<String> markers() {
        return records.stream().map(SampleRecord::marker).distinct().sorted().toList();
    }

    public List<String> populations() {
        return records.stream().map(SampleRecord::population)
                .filter(value -> !value.isBlank()).distinct().sorted().toList();
    }

    public List<LineageType> lineageTypes() {
        return records.stream().map(SampleRecord::lineageType).distinct().toList();
    }

    public double oldestBp() {
        return records.stream().mapToDouble(SampleRecord::dateBp).max().orElse(0);
    }

    public double newestBp() {
        return records.stream().mapToDouble(SampleRecord::dateBp).min().orElse(0);
    }
}
