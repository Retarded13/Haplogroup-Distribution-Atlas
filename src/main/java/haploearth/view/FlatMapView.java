package haploearth.view;
import com.fasterxml.jackson.databind.JsonNode;
import haploearth.service.ObservationRoute;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.shape.Rectangle;
import javafx.scene.image.WritableImage;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;

public final class FlatMapView extends Region {
    private static final double MAX_ZOOM = 30;
    private static final List<List<Point2D>> LAND_RINGS = loadLandRings();
    private final Canvas canvas = new Canvas();
    private final RouteOverlay route = new RouteOverlay(this::drawRoute);
    private final Image base;
    private final ImageView heat = new ImageView();
    private final Rectangle heatClip = new Rectangle();
    private double zoom = 1, panX, panY, lastX, lastY;
    private double mapLeft, mapTop, mapWidth, mapHeight;
    public FlatMapView() {
        setMinSize(200, 180);
        setPrefSize(960, 600);
        var url = getClass().getResource("/haploearth/earth-day.jpg");
        if (url == null) url = getClass().getResource("/haploearth/world-texture.png");
        Image source = url == null ? null : new Image(url.toExternalForm());
        if (source == null) base = null;
        else {
            WritableImage dark = new WritableImage((int) source.getWidth(), (int) source.getHeight());
            var reader = source.getPixelReader(); var writer = dark.getPixelWriter();
            for (int y = 0; y < source.getHeight(); y++) for (int x = 0; x < source.getWidth(); x++) {
                int rgb = reader.getArgb(x, y);
                int gray = ((rgb >> 16 & 255) * 3 + (rgb >> 8 & 255) * 6 + (rgb & 255)) / 10;
                writer.setColor(x, y, Color.rgb((int) (gray * .45) + 3, (int) (gray * .65) + 10, (int) (gray * .85) + 20));
            }
            base = dark;
        }
        heat.setMouseTransparent(true);
        heat.setClip(heatClip);
        route.setVisible(false);
        getChildren().addAll(canvas, heat, route);
        setCursor(Cursor.DEFAULT);
        canvas.setAccessibleText("Плоская карта. Колесо — масштаб, перетаскивание — перемещение.");
        addEventHandler(ScrollEvent.SCROLL, e -> {
            double before = zoom, beforeX = panX, beforeY = panY;
            zoomBy(e.getDeltaY() > 0 ? 1.15 : 1 / 1.15);
            panX = clampPanX((beforeX + getWidth() / 2 - e.getX()) * zoom / before - (getWidth() / 2 - e.getX()));
            panY = clampPanY((beforeY + getHeight() / 2 - e.getY()) * zoom / before - (getHeight() / 2 - e.getY()));
            draw(); e.consume();
        });
        addEventHandler(MouseEvent.MOUSE_PRESSED, e -> {
            if (e.getButton() != javafx.scene.input.MouseButton.PRIMARY) return;
            lastX = e.getX(); lastY = e.getY(); setCursor(Cursor.CLOSED_HAND);
        });
        addEventHandler(MouseEvent.MOUSE_RELEASED, e -> { if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY) setCursor(Cursor.DEFAULT); });
        addEventHandler(MouseEvent.MOUSE_EXITED, e -> { if (!e.isPrimaryButtonDown()) setCursor(Cursor.DEFAULT); });
        addEventHandler(MouseEvent.MOUSE_DRAGGED, e -> {
            if (!e.isPrimaryButtonDown()) return;
            panX = clampPanX(panX + e.getX() - lastX);
            panY = clampPanY(panY + e.getY() - lastY);
            lastX = e.getX(); lastY = e.getY(); draw();
        });
    }
    @Override protected void layoutChildren() {
        canvas.setWidth(getWidth()); canvas.setHeight(getHeight());
        route.setWidth(getWidth()); route.setHeight(getHeight());
        draw();
    }
    public void setHeatTexture(Image texture) { heat.setImage(texture); }
    public void setHeatEnabled(boolean enabled) { heat.setVisible(enabled); }
    public void enableHover(HeatHover hover) { hover.attach(this, this::heatLocation, route::findAt, route::hasChain); }
    private Point2D heatLocation(Point2D point) {
        if (!heat.isVisible() || mapWidth <= 0 || mapHeight <= 0
                || point.getX() < mapLeft || point.getX() > mapLeft + mapWidth
                || point.getY() < mapTop || point.getY() > mapTop + mapHeight) return null;
        return new Point2D((point.getX() - x(0)) * 360 / (mapWidth * zoom),
                (y(0) - point.getY()) * 180 / (mapHeight * zoom));
    }
    public void setRoute(ObservationRoute.Trace trace) { route.setRoute(trace); drawRoute(); }
    public void setRouteVisible(boolean visible) {
        if (route.isVisible() == visible) return;
        route.setVisible(visible);
        canvas.setOpacity(visible ? .69 : 1);
        drawRoute();
    }
    public void resetView() { zoom = 1; panX = panY = 0; draw(); }
    public void zoomBy(double factor) {
        double old = zoom;
        zoom = Math.max(1, Math.min(MAX_ZOOM, zoom * factor));
        panX = clampPanX(panX * zoom / old); panY = clampPanY(panY * zoom / old); draw();
    }
    private void draw() {
        GraphicsContext g = canvas.getGraphicsContext2D();
        double width = canvas.getWidth(), height = canvas.getHeight();
        if (width <= 0 || height <= 0) return;
        g.setFill(Color.web("#071520")); g.fillRect(0, 0, width, height);
        mapWidth = Math.min(width - 32, (height - 48) * 2); mapHeight = mapWidth / 2;
        mapLeft = (width - mapWidth) / 2; mapTop = (height - mapHeight) / 2;
        panX = clampPanX(panX); panY = clampPanY(panY);
        g.save(); g.beginPath(); g.rect(mapLeft, mapTop, mapWidth, mapHeight); g.clip();
        if (base != null) {
            g.setGlobalAlpha(.75);
            g.drawImage(base, x(-180), y(90), mapWidth * zoom, mapHeight * zoom);
            g.setGlobalAlpha(1);
        }
        g.setStroke(Color.web("#7592a4", .28)); g.setLineWidth(.7);
        for (List<Point2D> ring : LAND_RINGS) {
            if (ring.size() < 3) continue;
            g.beginPath(); g.moveTo(x(ring.get(0).getX()), y(ring.get(0).getY()));
            for (int i = 1; i < ring.size(); i++) g.lineTo(x(ring.get(i).getX()), y(ring.get(i).getY()));
            g.closePath(); g.stroke();
        }
        g.setStroke(Color.web("#99b2c4", .07));
        for (int lat = -60; lat <= 60; lat += 30) g.strokeLine(x(-180), y(lat), x(180), y(lat));
        for (int lon = -150; lon <= 150; lon += 30) g.strokeLine(x(lon), y(90), x(lon), y(-90));
        heat.setX(x(-180)); heat.setY(y(90));
        heat.setFitWidth(mapWidth * zoom); heat.setFitHeight(mapHeight * zoom);
        heatClip.setX(mapLeft); heatClip.setY(mapTop);
        heatClip.setWidth(mapWidth); heatClip.setHeight(mapHeight);
        g.restore();
        g.setFill(Color.web("#8199ab"));
        g.fillText(longitudeLabel((-mapWidth / 2 - panX) / (mapWidth * zoom) * 360), mapLeft, mapTop + mapHeight + 20);
        g.fillText(longitudeLabel(-panX / (mapWidth * zoom) * 360), width / 2 - 15, mapTop + mapHeight + 20);
        g.fillText(longitudeLabel((mapWidth / 2 - panX) / (mapWidth * zoom) * 360), mapLeft + mapWidth - 45, mapTop + mapHeight + 20);
        drawRoute();
    }

    private void drawRoute() {
        if (!route.isVisible() || mapWidth <= 0 || mapHeight <= 0) return;
        route.draw(point -> {
            Point2D location = GlobeMesh.geographic(point);
            return new Point2D(x(location.getX()), y(location.getY()));
        }, new Rectangle2D(mapLeft, mapTop, mapWidth, mapHeight), mapWidth * zoom, zoom);
    }
    private String longitudeLabel(double value) {
        return Math.abs(Math.round(value)) + "°" + (value < -.5 ? " W" : value > .5 ? " E" : "");
    }
    private double x(double lon) { return mapLeft + mapWidth / 2 + lon / 360 * mapWidth * zoom + panX; }
    private double y(double lat) { return mapTop + mapHeight / 2 - lat / 180 * mapHeight * zoom + panY; }
    private double clampPanX(double value) { double limit = Math.max(0, mapWidth * (zoom - 1) / 2); return Math.max(-limit, Math.min(limit, value)); }
    private double clampPanY(double value) { double limit = Math.max(0, mapHeight * (zoom - 1) / 2); return Math.max(-limit, Math.min(limit, value)); }
    private static List<List<Point2D>> loadLandRings() {
        try (InputStream input = FlatMapView.class.getResourceAsStream("/haploearth/ne_110m_land.geojson")) {
            if (input == null) return List.of();
            JsonNode root = new ObjectMapper().readTree(input);
            var rings = new java.util.ArrayList<List<Point2D>>();
            for (JsonNode feature : root.path("features")) {
                JsonNode geometry = feature.path("geometry");
                String type = geometry.path("type").asText();
                JsonNode polygons = geometry.path("coordinates");
                if (type.equals("Polygon")) addPolygon(rings, polygons);
                else if (type.equals("MultiPolygon")) for (JsonNode polygon : polygons) addPolygon(rings, polygon);
            }
            return List.copyOf(rings);
        } catch (IOException ignored) {
            return List.of();
        }
    }

    private static void addPolygon(List<List<Point2D>> rings, JsonNode polygon) {
        if (!polygon.isArray() || polygon.isEmpty()) return;
        JsonNode exterior = polygon.get(0);
        var points = new java.util.ArrayList<Point2D>(exterior.size());
        for (JsonNode coordinate : exterior) points.add(new Point2D(coordinate.get(0).asDouble(), coordinate.get(1).asDouble()));
        rings.add(List.copyOf(points));
    }
}
