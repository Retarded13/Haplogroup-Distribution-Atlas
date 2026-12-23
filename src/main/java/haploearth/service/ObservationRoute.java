package haploearth.service;

import haploearth.model.LineageType;
import haploearth.model.SampleRecord;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ObservationRoute {
    public static final double MAX_LINK_KM = 600.0;
    private static final double EARTH_RADIUS_KM = 6371.0;
    private static final double CELL_SIZE = 2 * Math.sin(MAX_LINK_KM / (2 * EARTH_RADIUS_KM));
    private static final double MAX_CHORD_SQUARED = CELL_SIZE * CELL_SIZE;
    private static final Comparator<SampleRecord> ORDER = Comparator.comparingDouble(SampleRecord::dateBp)
            .reversed().thenComparing(SampleRecord::sampleId);

    private ObservationRoute() {
    }

    public static Trace trace(List<SampleRecord> records) {
        if (records.isEmpty()) return Trace.EMPTY;

        Map<Group, Map<Place, SampleRecord>> groups = new LinkedHashMap<>();
        records.stream().sorted(ORDER).forEach(row -> {
            Group group = new Group(row.lineageType(), row.marker().toLowerCase(Locale.ROOT));
            groups.computeIfAbsent(group, ignored -> new LinkedHashMap<>()).putIfAbsent(Place.of(row), row);
        });
        ArrayList<SampleRecord> sites = new ArrayList<>();
        ArrayList<Link> links = new ArrayList<>();

        for (Map<Place, SampleRecord> group : groups.values()) {
            Map<Cell, List<Site>> index = new HashMap<>();

            for (SampleRecord row : group.values()) {
                Site site = new Site(row);
                Cell origin = Cell.of(site);
                Map<Site, Neighbor> neighbors = nearestComponents(site, origin, index);

                for (Neighbor neighbor : neighbors.values()) {
                    Site previous = neighbor.site();
                    links.add(new Link(previous.record, row, clearlyEarlier(previous.record, row)));
                    site.component().parent = previous.component();
                }

                index.computeIfAbsent(origin, ignored -> new ArrayList<>()).add(site);
                sites.add(row);
            }
        }

        return new Trace(sites, links);
    }

    private static Map<Site, Neighbor> nearestComponents(Site site, Cell origin, Map<Cell, List<Site>> index) {
        Map<Site, Neighbor> neighbors = new LinkedHashMap<>();

        for (int x = origin.x() - 1; x <= origin.x() + 1; ++x) {
            for (int y = origin.y() - 1; y <= origin.y() + 1; ++y) {
                for (int z = origin.z() - 1; z <= origin.z() + 1; ++z) {
                    for (Site candidate : index.getOrDefault(new Cell(x, y, z), List.of())) {
                        double distance = site.squaredDistanceTo(candidate);
                        if (distance <= MAX_CHORD_SQUARED) {
                            Site root = candidate.component();
                            Neighbor best = neighbors.get(root);
                            if (best == null || distance < best.squaredDistance()) {
                                neighbors.put(root, new Neighbor(candidate, distance));
                            }
                        }
                    }
                }
            }
        }

        return neighbors;
    }

    private static boolean clearlyEarlier(SampleRecord earlier, SampleRecord later) {
        double earlierBp = earlier.dateBp() - uncertainty(earlier);
        double laterBp = later.dateBp() + uncertainty(later);
        return earlierBp > laterBp;
    }

    private static double uncertainty(SampleRecord record) {
        return Double.isNaN(record.dateSdBp()) ? 0.0 : record.dateSdBp();
    }

    public record Link(SampleRecord earlier, SampleRecord later, boolean directed) { }

    public record Trace(List<SampleRecord> sites, List<Link> links) {
        public static final Trace EMPTY = new Trace(List.of(), List.of());

        public Trace {
            sites = List.copyOf(sites);
            links = List.copyOf(links);
        }
    }

    private record Group(LineageType line, String marker) { }

    static record Place(long lat, long lon) {
        static Place of(SampleRecord record) {
            long lat = Math.round(record.latitude() * 100.0);
            long lon = Math.round(record.longitude() * 100.0);
            if (Math.abs(lat) == 9000L) {
                lon = 0L;
            }

            return new Place(lat, lon == 18000L ? -18000L : lon);
        }
    }

    private static record Cell(int x, int y, int z) {
        static Cell of(Site site) {
            return new Cell((int) Math.floor(site.x / CELL_SIZE),
                    (int) Math.floor(site.y / CELL_SIZE), (int) Math.floor(site.z / CELL_SIZE));
        }
    }

    private static final class Site {
        final SampleRecord record;
        final double x;
        final double y;
        final double z;
        Site parent = this;

        Site(SampleRecord record) {
            this.record = record;
            double lat = Math.toRadians(record.latitude());
            double lon = Math.toRadians(record.longitude());
            this.x = Math.cos(lat) * Math.cos(lon);
            this.y = Math.cos(lat) * Math.sin(lon);
            this.z = Math.sin(lat);
        }

        Site component() {
            Site node;
            for (node = this; node.parent != node; node = node.parent) {
                node.parent = node.parent.parent;
            }

            return node;
        }

        double squaredDistanceTo(Site other) {
            double dx = this.x - other.x;
            double dy = this.y - other.y;
            double dz = this.z - other.z;
            return dx * dx + dy * dy + dz * dz;
        }
    }

    private record Neighbor(Site site, double squaredDistance) { }
}
