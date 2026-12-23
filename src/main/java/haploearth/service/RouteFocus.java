package haploearth.service;

import haploearth.model.SampleRecord;
import haploearth.service.ObservationRoute.Place;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class RouteFocus {
    private Place origin;
    private Set<Place> previous = Set.of();

    public boolean active() { return origin != null; }

    public void clear() {
        origin = null;
        previous = Set.of();
    }

    public boolean select(ObservationRoute.Trace trace, SampleRecord row) {
        Place point = Place.of(row);
        Map<Place, List<Place>> graph = graph(trace);
        if (graph.getOrDefault(point, List.of()).isEmpty()) return false;
        origin = point;
        previous = component(graph, point);
        return true;
    }

    public ObservationRoute.Trace apply(ObservationRoute.Trace trace) {
        if (!active()) return trace;
        Map<Place, List<Place>> graph = graph(trace);
        Set<Place> best = Set.of();
        if (graph.containsKey(origin)) {
            best = component(graph, origin);
        } else {
            var examined = new LinkedHashSet<Place>();
            long bestOverlap = 0;
            for (Place site : previous) {
                if (!graph.containsKey(site) || examined.contains(site)) continue;
                Set<Place> candidate = component(graph, site);
                examined.addAll(candidate);
                long overlap = candidate.stream().filter(previous::contains).count();
                if (overlap > bestOverlap) {
                    best = candidate;
                    bestOverlap = overlap;
                }
            }
        }
        if (best.isEmpty()) return ObservationRoute.Trace.EMPTY;
        previous = best;
        Set<Place> visible = best;
        return new ObservationRoute.Trace(
                trace.sites().stream().filter(row -> visible.contains(Place.of(row))).toList(),
                trace.links().stream().filter(link -> visible.contains(Place.of(link.earlier()))
                        && visible.contains(Place.of(link.later()))).toList());
    }

    private static Map<Place, List<Place>> graph(ObservationRoute.Trace trace) {
        var graph = new LinkedHashMap<Place, List<Place>>();
        for (var site : trace.sites()) graph.putIfAbsent(Place.of(site), new ArrayList<>());
        for (var link : trace.links()) {
            Place a = Place.of(link.earlier()), b = Place.of(link.later());
            graph.computeIfAbsent(a, ignored -> new ArrayList<>()).add(b);
            graph.computeIfAbsent(b, ignored -> new ArrayList<>()).add(a);
        }
        return graph;
    }

    private static Set<Place> component(Map<Place, List<Place>> graph, Place start) {
        var visited = new LinkedHashSet<Place>();
        var pending = new ArrayDeque<Place>();
        visited.add(start);
        pending.add(start);
        while (!pending.isEmpty()) {
            for (Place neighbor : graph.get(pending.removeFirst())) {
                if (visited.add(neighbor)) pending.addLast(neighbor);
            }
        }
        return visited;
    }
}
