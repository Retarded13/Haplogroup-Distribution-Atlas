package haploearth.service;

import java.util.ArrayList;
import java.util.List;

public final class TimeAxis {
    private TimeAxis() { }
    public static List<Double> regular(List<Double> dates) {
        if (dates.isEmpty()) return List.of();
        double oldest = dates.stream().mapToDouble(Double::doubleValue).max().orElseThrow();
        double newest = dates.stream().mapToDouble(Double::doubleValue).min().orElseThrow();
        if (oldest == newest) return List.of(oldest);
        int intervals = Math.max(1, Math.min(240, (int) Math.ceil((oldest - newest) / 100)));
        var result = new ArrayList<Double>(intervals + 1);
        for (int i = 0; i <= intervals; i++) result.add(oldest + (newest - oldest) * i / intervals);
        return List.copyOf(result);
    }
    public static double positionOf(List<Double> dates, double bp) {
        if (dates.isEmpty()) throw new IllegalArgumentException("Empty time axis");
        if (bp >= dates.getFirst()) return 0;
        for (int i = 1; i < dates.size(); i++) {
            double newer = dates.get(i);
            if (bp >= newer) {
                double older = dates.get(i - 1);
                return i - 1 + (older - bp) / (older - newer);
            }
        }
        return dates.size() - 1;
    }

    public static double interpolate(List<Double> dates, double position) {
        if (dates.isEmpty()) throw new IllegalArgumentException("Empty time axis");
        double value = Math.max(0, Math.min(dates.size() - 1, position));
        int left = (int) Math.floor(value), right = Math.min(left + 1, dates.size() - 1);
        return dates.get(left) + (dates.get(right) - dates.get(left)) * (value - left);
    }
}
