package haploearth.view;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

public final class WorldTextureGenerator {
    public static final int WIDTH = 2048;
    public static final int HEIGHT = 1024;
    private static final String GEOMETRY_RESOURCE = "/haploearth/ne_110m_land.geojson";

    private WorldTextureGenerator() { }

    public static BufferedImage create() throws IOException {
        BufferedImage mask = createLandMask(WIDTH, HEIGHT);

        BufferedImage texture = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < HEIGHT; y++) {
            double latitude = 90 - (y + .5) * 180 / HEIGHT;
            for (int x = 0; x < WIDTH; x++) {
                double longitude = (x + .5) * 360 / WIDTH - 180;
                boolean land = (mask.getRGB(x, y) & 0xff) > 90;
                texture.setRGB(x, y, (land ? landColor(latitude, longitude, x, y) : oceanColor(latitude, x, y)).getRGB());
            }
        }
        Graphics2D coast = texture.createGraphics();
        coast.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        coast.setColor(new Color(130, 198, 188, 90));
        coast.setStroke(new BasicStroke(1.1f));
        try (InputStream input = WorldTextureGenerator.class.getResourceAsStream(GEOMETRY_RESOURCE)) {
            JsonNode root = new ObjectMapper().readTree(input);
            for (JsonNode feature : root.path("features")) {
                JsonNode geometry = feature.path("geometry");
                if (geometry.path("type").asText().equals("Polygon")) {
                    drawOutline(coast, geometry.path("coordinates"));
                } else if (geometry.path("type").asText().equals("MultiPolygon")) {
                    for (JsonNode polygon : geometry.path("coordinates")) drawOutline(coast, polygon);
                }
            }
        } finally {
            coast.dispose();
        }
        return texture;
    }

    public static BufferedImage createLandMask(int width, int height) throws IOException {
        BufferedImage mask = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D maskGraphics = mask.createGraphics();
        maskGraphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        maskGraphics.scale(width / (double) WIDTH, height / (double) HEIGHT);
        maskGraphics.setColor(Color.WHITE);
        try (InputStream input = WorldTextureGenerator.class.getResourceAsStream(GEOMETRY_RESOURCE)) {
            if (input == null) throw new IOException("Bundled world geometry is missing");
            JsonNode root = new ObjectMapper().readTree(input);
            for (JsonNode feature : root.path("features")) {
                JsonNode geometry = feature.path("geometry");
                if (geometry.path("type").asText().equals("Polygon")) {
                    drawPolygon(maskGraphics, geometry.path("coordinates"));
                } else if (geometry.path("type").asText().equals("MultiPolygon")) {
                    for (JsonNode polygon : geometry.path("coordinates")) drawPolygon(maskGraphics, polygon);
                }
            }
        } finally {
            maskGraphics.dispose();
        }

        return mask;
    }

    public static void main(String[] args) throws IOException {
        Path destination = args.length == 0 ? Path.of("src/main/resources/haploearth/world-texture.png") : Path.of(args[0]);
        Files.createDirectories(destination.toAbsolutePath().getParent());
        ImageIO.write(create(), "png", destination.toFile());
        System.out.println("Generated " + destination.toAbsolutePath());
    }

    private static void drawPolygon(Graphics2D graphics, JsonNode rings) {
        Path2D path = new Path2D.Double(Path2D.WIND_EVEN_ODD);
        for (JsonNode ring : rings) appendRing(path, ring);
        graphics.fill(path);
    }

    private static void drawOutline(Graphics2D graphics, JsonNode rings) {
        for (JsonNode ring : rings) {
            Path2D path = new Path2D.Double();
            appendRing(path, ring);
            graphics.draw(path);
        }
    }

    private static void appendRing(Path2D path, JsonNode ring) {
        boolean started = false;
        for (JsonNode coordinate : ring) {
            double longitude = coordinate.get(0).asDouble();
            double latitude = coordinate.get(1).asDouble();
            double x = (longitude + 180) * WIDTH / 360.0;
            double y = (90 - latitude) * HEIGHT / 180.0;
            if (!started) { path.moveTo(x, y); started = true; }
            else path.lineTo(x, y);
        }
        if (started) path.closePath();
    }

    private static Color oceanColor(double latitude, int x, int y) {
        double latitudeLight = Math.max(0, Math.cos(Math.toRadians(latitude)));
        double noise = terrainNoise(x, y) * 3;
        return rgb(5 + noise, 17 + latitudeLight * 16 + noise, 34 + latitudeLight * 25 + noise * 1.5);
    }

    private static Color landColor(double latitude, double longitude, int x, int y) {
        double noise = terrainNoise(x, y);
        double relief = noise * 25 + mountainRelief(latitude, longitude) * 38;
        double desert = Math.max(
                gaussian(latitude, longitude, 22, 8, 12, 36),
                Math.max(gaussian(latitude, longitude, 25, 47, 13, 15),
                Math.max(gaussian(latitude, longitude, -24, 133, 12, 30),
                Math.max(gaussian(latitude, longitude, 42, 93, 8, 24),
                         gaussian(latitude, longitude, 31, -111, 6, 13)))));
        double ice = Math.max(smoothstep(58, 78, latitude), smoothstep(52, 76, -latitude));
        Color temperate = rgb(36 + relief, 84 + relief, 70 + relief * .8);
        Color tropical = rgb(23 + relief * .45, 77 + relief * .9, 68 + relief * .7);
        Color vegetation = mix(temperate, tropical, 1 - smoothstep(4, 27, Math.abs(latitude)));
        Color sand = rgb(137 + relief * .8, 112 + relief * .7, 75 + relief * .55);
        Color polar = rgb(145 + relief * .25, 170 + relief * .2, 164 + relief * .25);
        return mix(mix(vegetation, sand, desert * .87), polar, ice);
    }

    private static double mountainRelief(double latitude, double longitude) {
        double himalaya = ridge(latitude, longitude, 33, 83, 5, 18);
        double andes = ridge(latitude, longitude, -22, -72, 37, 6);
        double rockies = ridge(latitude, longitude, 47, -112, 23, 12);
        double alps = ridge(latitude, longitude, 46, 10, 3, 6);
        return Math.max(Math.max(himalaya, andes), Math.max(rockies, alps));
    }

    private static double ridge(double lat, double lon, double centerLat, double centerLon, double length, double width) {
        double dx = (lon - centerLon) * Math.cos(Math.toRadians(centerLat));
        double dy = lat - centerLat;
        double d = Math.sqrt(dx * dx + dy * dy);
        return Math.exp(-Math.pow(d / width, 2)) * Math.max(.15, 1 - Math.abs(dy) / (length * .8));
    }

    private static double terrainNoise(int x, int y) {
        return (valueNoise(x / 92.0, y / 58.0) - .5) * .9
                + (valueNoise(x / 28.0, y / 24.0) - .5) * .35;
    }

    private static double valueNoise(double x, double y) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
        double tx = smoothstep(0, 1, x - x0), ty = smoothstep(0, 1, y - y0);
        double top = interpolate(hashNoise(x0, y0), hashNoise(x0 + 1, y0), tx);
        double bottom = interpolate(hashNoise(x0, y0 + 1), hashNoise(x0 + 1, y0 + 1), tx);
        return interpolate(top, bottom, ty);
    }

    private static double hashNoise(int x, int y) {
        long value = (long) x * 374761393L + (long) y * 668265263L;
        value = (value ^ (value >>> 13)) * 1274126177L;
        value ^= value >>> 16;
        return (value & 0x7fffffffL) / (double) 0x7fffffffL;
    }

    private static double interpolate(double first, double second, double amount) {
        return first + (second - first) * amount;
    }

    private static double gaussian(double lat, double lon, double centerLat, double centerLon, double radiusLat, double radiusLon) {
        double dx = (lon - centerLon) * Math.cos(Math.toRadians(centerLat));
        double dy = lat - centerLat;
        return Math.exp(-.5 * (dx * dx / (radiusLon * radiusLon) + dy * dy / (radiusLat * radiusLat)));
    }

    private static double smoothstep(double edge0, double edge1, double value) {
        double t = clamp((value - edge0) / (edge1 - edge0));
        return t * t * (3 - 2 * t);
    }

    private static Color rgb(double r, double g, double b) {
        return new Color((float) clamp(r / 255), (float) clamp(g / 255), (float) clamp(b / 255));
    }

    private static Color mix(Color first, Color second, double amount) {
        double t = clamp(amount);
        return rgb(first.getRed() * (1 - t) + second.getRed() * t,
                first.getGreen() * (1 - t) + second.getGreen() * t,
                first.getBlue() * (1 - t) + second.getBlue() * t);
    }

    private static double clamp(double value) { return Math.max(0, Math.min(1, value)); }
}
