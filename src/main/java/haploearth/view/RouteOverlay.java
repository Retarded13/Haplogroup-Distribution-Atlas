package haploearth.view;

import haploearth.model.SampleRecord;
import haploearth.service.ObservationRoute;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import javafx.animation.AnimationTimer;
import javafx.geometry.Point2D;
import javafx.geometry.Point3D;
import javafx.geometry.Rectangle2D;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.transform.Rotate;

final class RouteOverlay extends Canvas {
    private static final Color OUTLINE = Color.web("#07141e", 0.92);
    private static final Color ENDPOINT = Color.web("#d8f6f0");
    private static final long REVEAL_NANOS = 280_000_000L;
    private static final int OPACITY_STEPS = 24;
    private final AnimationTimer reveal;
    private ObservationRoute.Trace current;
    private List<Point3D> stops;
    private List<ProjectedFind> projectedFinds;
    private List<ProjectedLink> projectedLinks;
    private Rectangle2D hitClip;
    private Map<ArcKey, Arc> arcs;
    private Map<Point3D, Color> groupColors;
    private boolean animating;

    RouteOverlay(final Runnable redraw) {
        this.current = ObservationRoute.Trace.EMPTY;
        this.stops = List.of();
        this.projectedFinds = List.of();
        this.projectedLinks = List.of();
        this.arcs = Map.of();
        this.groupColors = Map.of();
        this.reveal = new AnimationTimer() {
            @Override
            public void handle(long now) {
                if (RouteOverlay.this.isVisible() && RouteOverlay.this.getScene() != null) {
                    redraw.run();
                } else {
                    RouteOverlay.this.animate(false);
                }
            }
        };
        this.setMouseTransparent(true);
        this.setManaged(false);
    }

    private void animate(boolean active) {
        if (this.animating != active) {
            this.animating = active;
            if (active) {
                this.reveal.start();
            } else {
                this.reveal.stop();
            }
        }
    }

    void setRoute(ObservationRoute.Trace trace) {
        if (!trace.equals(this.current)) {
            this.current = trace;
            this.stops = trace.sites().stream().map(RouteOverlay::position).toList();
            LinkedHashMap<ArcKey, ObservationRoute.Link> links = new LinkedHashMap<>();

            for (ObservationRoute.Link link : trace.links()) {
                links.putIfAbsent(new ArcKey(position(link.earlier()), position(link.later()), link.directed()), link);
            }

            List<RoutePalette.Connection> connections = links.keySet().stream().map(key -> new RoutePalette.Connection(key.start(), key.end())).toList();
            this.groupColors = RoutePalette.assign(connections, this.groupColors);
            LinkedHashMap<ArcKey, Arc> next = new LinkedHashMap<>();
            long startedAt = System.nanoTime();

            for (Map.Entry<ArcKey, ObservationRoute.Link> entry : links.entrySet()) {
                ArcKey key = entry.getKey();
                Color color = this.groupColors.get(key.start());
                Arc existing = this.arcs.get(key);
                Arc updated = existing == null
                        ? new Arc(arc(key.start(), key.end()), entry.getValue(), color, startedAt)
                        : new Arc(existing.points(), entry.getValue(), color, existing.startedAt());
                next.put(key, updated);
            }

            this.arcs = next;
        }
    }

    SampleRecord findAt(Point2D cursor) {
        if (this.isVisible() && (this.hitClip == null || this.hitClip.contains(cursor))) {
            SampleRecord find = nearestFind(this.projectedFinds, cursor);
            if (find != null) {
                return find;
            } else {
                double distance = 6.0;

                for (ProjectedLink link : this.projectedLinks) {
                    double next = segmentDistance(cursor, link.start(), link.end());
                    if (next < distance) {
                        distance = next;
                        find = link.record();
                    }
                }

                return find;
            }
        } else {
            return null;
        }
    }

    boolean hasChain(SampleRecord record) {
        return this.groupColors.containsKey(position(record));
    }

    static double segmentDistance(Point2D cursor, Point2D start, Point2D end) {
        Point2D segment = end.subtract(start);
        double lengthSquared = segment.dotProduct(segment);
        if (lengthSquared == 0.0) {
            return cursor.distance(start);
        } else {
            double fraction = Math.clamp(cursor.subtract(start).dotProduct(segment) / lengthSquared, 0.0, 1.0);
            return cursor.distance(start.add(segment.multiply(fraction)));
        }
    }

    static double pointRadius(double zoom) {
        return Math.clamp(1.05 + 0.29 * Math.log(Math.max(1.0, zoom)), 1.05, 2.05);
    }

    private static SampleRecord nearestFind(List<ProjectedFind> finds, Point2D cursor) {
        SampleRecord closest = null;
        double distance = 9.0;

        for (ProjectedFind find : finds) {
            double next = cursor.distance(find.position());
            if (next < distance) {
                closest = find.record();
                distance = next;
            }
        }

        return closest;
    }

    static double opacityAt(long startedAt, long now) {
        double fraction = Math.clamp((double)(now - startedAt) / REVEAL_NANOS, 0.0, 1.0);
        return fraction * fraction * (3.0 - 2.0 * fraction);
    }

    private static Point3D position(SampleRecord row) {
        return GlobeMesh.project(row.latitude(), row.longitude(), 1.0);
    }

    static List<Point3D> arc(Point3D start, Point3D end) {
        Rotate rotation = GlobeMesh.grabRotation(start, end);
        int pieces = Math.max(12, (int) Math.ceil(rotation.getAngle() / 2.0));
        ArrayList<Point3D> points = new ArrayList<>(pieces + 1);

        for (int i = 0; i < pieces; ++i) {
            points.add((new Rotate(rotation.getAngle() * i / pieces, rotation.getAxis())).transform(start).normalize());
        }

        points.add(end);
        return points;
    }

    void draw(Function<Point3D, Point2D> project, Rectangle2D clip, double wrapWidth, double zoom) {
        GraphicsContext g = this.getGraphicsContext2D();
        g.clearRect(0.0, 0.0, this.getWidth(), this.getHeight());
        if (this.isVisible() && !this.stops.isEmpty()) {
            g.save();
            if (clip != null) {
                g.beginPath();
                g.rect(clip.getMinX(), clip.getMinY(), clip.getWidth(), clip.getHeight());
                g.clip();
            }

            g.setLineCap(StrokeLineCap.ROUND);
            TreeMap<Integer, List<Segment>> layers = new TreeMap<>();
            ArrayList<ProjectedLink> hits = new ArrayList<>();
            boolean fading = false;
            long now = System.nanoTime();

            for (Arc arc : this.arcs.values()) {
                double opacity = opacityAt(arc.startedAt(), now);
                fading |= opacity < 1.0;
                int layer = (int) Math.round(opacity * OPACITY_STEPS);
                if (layer != 0) {
                    List<Segment> segments = layers.computeIfAbsent(layer, ignored -> new ArrayList<>());
                    List<Point2D> projected = arc.points().stream().map(project).toList();

                    for (int i = 1; i < projected.size(); ++i) {
                        Point2D a = projected.get(i - 1);
                        Point2D b = projected.get(i);
                        if (a != null && b != null) {
                            boolean arrow = arc.link().directed() && i == projected.size() / 2;
                            SampleRecord find = i <= projected.size() / 2 ? arc.link().earlier() : arc.link().later();
                            if (wrapWidth > 0.0) {
                                double dx = Math.IEEEremainder(b.getX() - a.getX(), wrapWidth);
                                b = new Point2D(a.getX() + dx, b.getY());
                                if (Math.abs(dx - (projected.get(i).getX() - a.getX())) > 0.01) {
                                    double copy = dx < 0.0 ? wrapWidth : -wrapWidth;
                                    segments.add(new Segment(a.add(copy, 0.0), b.add(copy, 0.0), arrow, arc.color()));
                                    hits.add(new ProjectedLink(a.add(copy, 0.0), b.add(copy, 0.0), find));
                                }
                            }

                            segments.add(new Segment(a, b, arrow, arc.color()));
                            hits.add(new ProjectedLink(a, b, find));
                        }
                    }
                }
            }

            for (Map.Entry<Integer, List<Segment>> layer : layers.entrySet()) {
                g.setGlobalAlpha((double) layer.getKey() / OPACITY_STEPS);
                List<Segment> segments = layer.getValue();
                stroke(g, segments, OUTLINE, 4.0);
                Map<Color, List<Segment>> byColor = new LinkedHashMap<>();

                for (Segment segment : segments) {
                    byColor.computeIfAbsent(segment.color(), ignored -> new ArrayList<>()).add(segment);
                }

                byColor.forEach((color, path) -> stroke(g, path, color, 1.7));

                for (Segment segment : segments) {
                    if (segment.arrow()) {
                        drawArrow(g, segment);
                    }
                }
            }

            g.setGlobalAlpha(1.0);
            ArrayList<ProjectedFind> finds = new ArrayList<>();
            double radius = pointRadius(zoom);

            for (int i = 0; i < this.stops.size(); ++i) {
                Point2D point = project.apply(this.stops.get(i));
                if (point != null && (clip == null || clip.contains(point))) {
                    finds.add(new ProjectedFind(point, this.current.sites().get(i)));
                    g.setFill(OUTLINE);
                    g.fillOval(point.getX() - radius, point.getY() - radius, 2.0 * radius, 2.0 * radius);
                    g.setStroke(this.groupColors.getOrDefault(this.stops.get(i), ENDPOINT));
                    g.setLineWidth(0.75);
                    g.strokeOval(point.getX() - radius, point.getY() - radius, 2.0 * radius, 2.0 * radius);
                }
            }

            g.restore();
            this.projectedFinds = finds;
            this.projectedLinks = hits;
            this.hitClip = clip;
            this.animate(fading);
        } else {
            this.projectedFinds = List.of();
            this.projectedLinks = List.of();
            this.animate(false);
        }
    }

    private static void stroke(GraphicsContext g, List<Segment> segments, Color color, double width) {
        g.beginPath();

        for (Segment segment : segments) {
            g.moveTo(segment.start().getX(), segment.start().getY());
            g.lineTo(segment.end().getX(), segment.end().getY());
        }

        g.setStroke(color);
        g.setLineWidth(width);
        g.stroke();
    }

    private static void drawArrow(GraphicsContext g, Segment segment) {
        Point2D a = segment.start();
        Point2D b = segment.end();
        if (!(b.distance(a) < 0.25)) {
            Point2D direction = b.subtract(a).normalize();
            Point2D side = (new Point2D(-direction.getY(), direction.getX())).multiply(5.2);
            Point2D tip = a.midpoint(b).add(direction.multiply(6.5));
            Point2D tail = tip.subtract(direction.multiply(13.0));
            Point2D left = tail.add(side);
            Point2D right = tail.subtract(side);
            g.setFill(segment.color());
            g.setStroke(OUTLINE);
            g.setLineWidth(1.0);
            double[] x = new double[]{tip.getX(), left.getX(), right.getX()};
            double[] y = new double[]{tip.getY(), left.getY(), right.getY()};
            g.fillPolygon(x, y, 3);
            g.strokePolygon(x, y, 3);
        }
    }

    private record ArcKey(Point3D start, Point3D end, boolean directed) { }

    private record Arc(List<Point3D> points, ObservationRoute.Link link, Color color, long startedAt) { }

    private record Segment(Point2D start, Point2D end, boolean arrow, Color color) { }

    private record ProjectedFind(Point2D position, SampleRecord record) { }

    private record ProjectedLink(Point2D start, Point2D end, SampleRecord record) { }
}
