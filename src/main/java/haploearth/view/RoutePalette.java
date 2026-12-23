package haploearth.view;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import javafx.geometry.Point3D;
import javafx.scene.paint.Color;

final class RoutePalette {
    private static final List<Color> MUTED = List.of(Color.web("#63b8ad"), Color.web("#c29c72"), Color.web("#88a6cc"), Color.web("#bd8d9f"), Color.web("#a6b080"), Color.web("#a396bb"));

    private RoutePalette() {
    }

    static Map<Point3D, Color> assign(List<Connection> connections, Map<Point3D, Color> previous) {
        List<List<Point3D>> groups = connectedGroups(connections);
        ArrayList<Match> matches = new ArrayList<>();

        for (int i = 0; i < groups.size(); ++i) {
            LinkedHashMap<Color, Integer> counts = new LinkedHashMap<>();

            for (Point3D point : groups.get(i)) {
                Color color = previous.get(point);
                if (color != null) {
                    counts.merge(color, 1, Integer::sum);
                }
            }

            for (Map.Entry<Color, Integer> entry : counts.entrySet()) {
                matches.add(new Match(i, entry.getKey(), entry.getValue()));
            }
        }

        matches.sort(Comparator.comparingInt(Match::sharedSites).reversed());
        HashMap<Integer, Color> retained = new HashMap<>();
        HashSet<Color> used = new HashSet<>();

        for (Match match : matches) {
            if (!retained.containsKey(match.group()) && used.add(match.color())) {
                retained.put(match.group(), match.color());
            }
        }

        HashMap<Point3D, Color> palette = new HashMap<>();

        for (int i = 0; i < groups.size(); ++i) {
            List<Point3D> points = groups.get(i);
            Color color = retained.get(i);
            if (color == null) {
                color = choose(points.getFirst().hashCode(), used);
                used.add(color);
            }

            for (Point3D point : points) {
                palette.put(point, color);
            }
        }

        return palette;
    }

    private static List<List<Point3D>> connectedGroups(List<Connection> connections) {
        LinkedHashMap<Point3D, List<Point3D>> adjacent = new LinkedHashMap<>();

        for (Connection edge : connections) {
            adjacent.computeIfAbsent(edge.start(), ignored -> new ArrayList<>()).add(edge.end());
            adjacent.computeIfAbsent(edge.end(), ignored -> new ArrayList<>()).add(edge.start());
        }

        ArrayList<List<Point3D>> groups = new ArrayList<>();
        HashSet<Point3D> seen = new HashSet<>();

        for (Point3D start : adjacent.keySet()) {
            if (seen.add(start)) {
                ArrayList<Point3D> group = new ArrayList<>();
                ArrayDeque<Point3D> queue = new ArrayDeque<>();
                queue.add(start);

                while (!queue.isEmpty()) {
                    Point3D point = queue.removeFirst();
                    group.add(point);

                    for (Point3D neighbor : adjacent.get(point)) {
                        if (seen.add(neighbor)) {
                            queue.addLast(neighbor);
                        }
                    }
                }

                groups.add(group);
            }
        }

        return groups;
    }

    private static Color choose(long seed, Set<Color> used) {
        int start = Math.floorMod(seed, MUTED.size());

        for (int offset = 0; offset < MUTED.size(); ++offset) {
            Color candidate = MUTED.get((start + offset) % MUTED.size());
            if (!used.contains(candidate)) {
                return candidate;
            }
        }

        SplittableRandom random = new SplittableRandom(seed);

        Color candidate;
        do {
            Color shade = Color.hsb(random.nextDouble(360.0), random.nextDouble(0.26, 0.47), random.nextDouble(0.65, 0.82));
            candidate = Color.rgb((int) Math.round(shade.getRed() * 255.0), (int) Math.round(shade.getGreen() * 255.0), (int) Math.round(shade.getBlue() * 255.0));
        } while (used.contains(candidate));

        return candidate;
    }

    record Connection(Point3D start, Point3D end) { }

    private record Match(int group, Color color, int sharedSites) { }
}
