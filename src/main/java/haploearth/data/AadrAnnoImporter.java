package haploearth.data;

import haploearth.model.Dataset;
import haploearth.model.LineageType;
import haploearth.model.SampleRecord;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class AadrAnnoImporter {
    private static final long MAX_IMPORT_BYTES = 512L * 1024 * 1024;
    private static final int MAX_RECORDS = 200_000;

    public ImportResult importFile(Path file) throws IOException {
        if (file == null || !Files.isRegularFile(file)) {
            throw new IOException("Файл не найден: " + file);
        }
        if (Files.size(file) > MAX_IMPORT_BYTES) throw new IOException("Размер импорта ограничен 512 МиБ");
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String headerLine = reader.readLine();
            if (headerLine == null || headerLine.isBlank()) throw new IOException("Входной файл пуст");
            if (headerLine.charAt(0) == '\ufeff') headerLine = headerLine.substring(1);
            char delimiter = detectDelimiter(headerLine);
            List<String> headers = parseLine(headerLine, delimiter);
            Map<String, Integer> columns = indexColumns(headers);
            List<String> warnings = new ArrayList<>();
            List<SampleRecord> records = new ArrayList<>();
            String version = versionFrom(file);
            int read = 0;
            int skipped = 0;
            int lineNumber = 1;
            String line;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (line.isBlank()) continue;
                read++;
                try {
                    List<String> values = parseLine(line, delimiter);
                    String normalizedMarker = marker(values, columns, "marker", "haplogroup");
                    String normalizedType = value(values, columns, "lineage_type", "lineage");
                    int before = records.size();
                    if (!normalizedMarker.isBlank() && !normalizedType.isBlank()) {
                        LineageType type = parseLineageType(normalizedType);
                        if (type == null) throw new IllegalArgumentException("lineage_type должен быть Y-DNA или mtDNA");
                        SampleRecord record = toRecord(values, columns, type, normalizedMarker, version);
                        if (record != null) records.add(record);
                    } else {
                        SampleRecord y = toRecord(values, columns, LineageType.Y_DNA, marker(values, columns, "y_manual", "y_isogg", "y_terminal"), version);
                        SampleRecord mt = toRecord(values, columns, LineageType.MT_DNA, marker(values, columns, "mtdna"), version);
                        if (y != null) records.add(y);
                        if (mt != null) records.add(mt);
                    }
                    if (records.size() > MAX_RECORDS) throw new IOException("Импорт ограничен 200 000 записями");
                    if (records.size() == before) {
                        skipped++;
                        warn(warnings, "Строка " + lineNumber + ": нет координат, даты или гаплогруппы");
                    }
                } catch (RuntimeException ex) {
                    skipped++;
                    warn(warnings, "Строка " + lineNumber + ": " + ex.getMessage());
                }
            }
            if (records.isEmpty()) {
                throw new IOException("Не найдено ни одной валидной записи с координатами, датой и маркером");
            }
            String name = file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".anno")
                    ? "Allen Ancient DNA Resource" : "Imported samples";
            Dataset dataset = new Dataset(name, version, false, Instant.now(), records);
            return new ImportResult(dataset, file, read, records.size(), skipped, List.copyOf(warnings));
        }
    }

    private SampleRecord toRecord(List<String> values, Map<String, Integer> c, LineageType type, String marker, String version) {
        if (marker.isBlank()) return null;
        String id = value(values, c, "genetic_id", "sample_id");
        double lat = number(value(values, c, "latitude"));
        double lon = number(value(values, c, "longitude"));
        double date = number(value(values, c, "date_bp", "date_mean_bp", "date mean in bp"));
        if (id.isBlank() || !Double.isFinite(lat) || !Double.isFinite(lon) || !Double.isFinite(date)) return null;
        double sd = number(value(values, c, "date_sd_bp", "date standard deviation in bp"));
        String population = value(values, c, "group_id", "population", "political_entity");
        String locality = value(values, c, "locality", "place");
        return new SampleRecord(id + "#" + type.name(), value(values, c, "individual_id"), type, marker, population, locality,
                lat, lon, date, sd, value(values, c, "full_date", "date_text"), value(values, c, "source_url", "repository"),
                value(values, c, "publication_doi", "doi"), value(values, c, "quality", "assessment"), version);
    }

    private static Map<String, Integer> indexColumns(List<String> headers) {
        Map<String, Integer> map = new HashMap<>();
        for (int i = 0; i < headers.size(); i++) {
            String key = normalize(headers.get(i));
            map.putIfAbsent(key, i);
            if (key.startsWith("genetic_id_")) map.putIfAbsent("genetic_id", i);
            if (key.startsWith("full_date_")) map.putIfAbsent("full_date", i);
            if (key.contains("date_mean_in_bp")) map.putIfAbsent("date_mean_bp", i);
            if (key.contains("date_standard_deviation_in_bp")) map.putIfAbsent("date_sd_bp", i);
            if (key.startsWith("y_haplogroup_in_isogg")) map.putIfAbsent("y_isogg", i);
            if (key.startsWith("y_haplogroup_manually")) map.putIfAbsent("y_manual", i);
            if (key.startsWith("y_haplogroup_in_terminal")) map.putIfAbsent("y_terminal", i);
            if (key.startsWith("mtdna_haplogroup")) map.putIfAbsent("mtdna", i);
            if (key.startsWith("link_to_the_most_permanent")) map.putIfAbsent("source_url", i);
            if (key.startsWith("doi_for_publication")) map.putIfAbsent("publication_doi", i);
            if (key.startsWith("political_entity")) map.putIfAbsent("political_entity", i);
            if (key.startsWith("group_id")) map.putIfAbsent("group_id", i);
            if (key.startsWith("assessment")) map.putIfAbsent("assessment", i);
        }
        return map;
    }

    private static String marker(List<String> values, Map<String, Integer> c, String... keys) {
        for (String key : keys) {
            String value = value(values, c, key);
            String normalized = value.toLowerCase(Locale.ROOT);
            if (normalized.isBlank() || normalized.equals("na") || normalized.startsWith("n/a")
                    || normalized.equals("unknown") || normalized.equals("-")
                    || normalized.equals("rcrs") || normalized.equals("rsrs")
                    || (normalized.contains("_cutadapt-") && normalized.endsWith(".all"))) continue;
            return value;
        }
        return "";
    }

    private static LineageType parseLineageType(String value) {
        return switch (normalize(value)) {
            case "y_dna", "ydna", "y" -> LineageType.Y_DNA;
            case "mtdna", "mt_dna", "mitochondrial_dna" -> LineageType.MT_DNA;
            default -> null;
        };
    }

    private static String value(List<String> values, Map<String, Integer> c, String... keys) {
        for (String key : keys) {
            Integer index = c.get(normalize(key));
            if (index == null) index = c.get(key);
            if (index != null && index < values.size()) return clean(values.get(index));
        }
        return "";
    }

    private static double number(String value) {
        if (value == null || value.isBlank() || value.equals("..")) return Double.NaN;
        try { return Double.parseDouble(value.replace(",", ".").replace(" ", "")); }
        catch (NumberFormatException ignored) { return Double.NaN; }
    }

    private static char detectDelimiter(String header) {
        if (header.indexOf('\t') >= 0) return '\t';
        long semicolons = header.chars().filter(ch -> ch == ';').count();
        long commas = header.chars().filter(ch -> ch == ',').count();
        return semicolons > commas ? ';' : ',';
    }

    static List<String> parseLine(String line, char delimiter) {
        List<String> values = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"' && (quoted || current.isEmpty())) {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') { current.append('"'); i++; }
                else quoted = !quoted;
            } else if (ch == delimiter && !quoted) {
                values.add(current.toString().trim()); current.setLength(0);
            } else current.append(ch);
        }
        if (quoted) throw new IllegalArgumentException("Кавычки в поле не закрыты");
        values.add(current.toString().trim());
        return values;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.replace("\u00a0", " ").replace("\"", "").trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("_+$", "");
    }

    private static String clean(String value) { return value == null || value.equals("..") ? "" : value.trim(); }
    private static String versionFrom(Path file) { return file.getFileName().toString().replaceFirst("(?i)\\.(anno|tsv|csv)$", ""); }
    private static void warn(List<String> warnings, String warning) { if (warnings.size() < 30) warnings.add(warning); }
}
