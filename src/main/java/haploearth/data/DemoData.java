package haploearth.data;

import haploearth.model.Dataset;
import haploearth.model.LineageType;
import haploearth.model.SampleRecord;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public final class DemoData {
    private DemoData() { }

    public static Dataset create() {
        List<SampleRecord> rows = new ArrayList<>();
        double[][] corridors = {
                {37.9, 23.7, 45.0, 10.0}, {45.5, 12.5, 51.0, 18.0}, {52.0, 20.0, 58.0, 35.0},
                {35.0, 35.0, 48.0, 65.0}, {30.0, 75.0, 25.0, 105.0}, {0.0, 30.0, -20.0, 20.0}
        };
        String[] yMarkers = {"SYN-Y-A", "SYN-Y-A1", "SYN-Y-B", "SYN-Y-C"};
        String[] mtMarkers = {"SYN-MT-A", "SYN-MT-A1", "SYN-MT-B", "SYN-MT-C"};
        double[] times = {12000, 9500, 7000, 5000, 3200, 1800, 900, 200};
        int id = 1;
        for (int t = 0; t < times.length; t++) {
            for (int i = 0; i < corridors.length; i++) {
                double progress = t / (double) (times.length - 1);
                double lat = corridors[i][0] + (corridors[i][2] - corridors[i][0]) * progress;
                double lon = corridors[i][1] + (corridors[i][3] - corridors[i][1]) * progress;
                for (int j = 0; j < 4; j++) {
                    String individual = "SYNTHETIC-IND-" + id;
                    String population = i % 2 == 0 ? "Синтетический коридор А" : "Синтетический коридор Б";
                    String place = "Синтетическая площадка " + (i + 1);
                    double sampleLat = lat + (j - 1.5) * 1.1;
                    double sampleLon = lon + (j - 1.5) * 1.4;
                    String date = String.format(java.util.Locale.ROOT, "%,.0f BP (синтетическая дата)", times[t]).replace(',', ' ');
                    rows.add(new SampleRecord("DEMO-" + id + "#Y", individual, LineageType.Y_DNA, yMarkers[(i + j + t) % yMarkers.length],
                            population, place, sampleLat, sampleLon, times[t], 150, date, "", "", "PASS", "demo-synthetic-v1"));
                    rows.add(new SampleRecord("DEMO-" + id + "#MT", individual, LineageType.MT_DNA, mtMarkers[(i + j + t) % mtMarkers.length],
                            population, place, sampleLat, sampleLon, times[t], 150, date, "", "", "PASS", "demo-synthetic-v1"));
                    id++;
                }
            }
        }
        return new Dataset("Haplo Earth Demonstration", "demo-synthetic-v1", true, Instant.now(), rows);
    }
}
