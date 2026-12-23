package haploearth.view;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Random;
import javafx.geometry.Point3D;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.FillRule;
import javafx.scene.shape.MeshView;
import javafx.scene.transform.Transform;

/** Camera-centred sky at infinity: translation never produces artificial stellar parallax. */
final class SkyDome {
    private static final Color[] STAR_COLORS = {
        Color.web("#b4d2ff"), Color.web("#eaf1ff"), Color.web("#ffddac")
    };
    private static final Star[] STARS = stars();
    private static Image texture;
    private SkyDome() { }

    static MeshView create() {
        MeshView dome = new MeshView(GlobeMesh.create(2800, 128, 64));
        dome.setCullFace(CullFace.FRONT);
        dome.setMouseTransparent(true);
        PhongMaterial material = new PhongMaterial(Color.BLACK);
        material.setSpecularColor(Color.BLACK);
        material.setSelfIlluminationMap(texture());
        dome.setMaterial(material);
        return dome;
    }

    private static synchronized Image texture() {
        if (texture != null) return texture;
        try {
            return texture = new Image(new ByteArrayInputStream(HeatTextureFactory.encode(panorama())));
        } catch (java.io.IOException error) { throw new IllegalStateException("Cannot create sky panorama", error); }
    }

    private static BufferedImage panorama() {
        int width = 1024, height = 512;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            double lat = Math.PI * (.5 - (y + .5) / height);
            for (int x = 0; x < width; x++) {
                double lon = (x + .5) / width * Math.PI * 2;
                double bandLat = .42 * Math.sin(lon + .8);
                double distance = lat - bandLat;
                double band = Math.exp(-distance * distance / .026);
                double detail = .55 + .22 * Math.sin(lon * 19 + Math.sin(lat * 27))
                        + .14 * Math.sin(lon * 57 - lat * 71) + .09 * Math.cos(lon * 113 + lat * 97);
                double dust = 1 - .65 * Math.exp(-Math.pow(distance + .025 * Math.sin(lon * 31), 2) / .0015);
                double glow = band * detail * dust;
                int red = (int) (3 + 46 * glow), green = (int) (5 + 43 * glow), blue = (int) (10 + 56 * glow);
                image.setRGB(x, y, red << 16 | green << 8 | blue);
            }
        }
        return image;
    }

    private record Star(Point3D direction, double radius, RadialGradient light) { }

    private static Star[] stars() {
        Random random = new Random(1739);
        Star[] stars = new Star[38000];
        RadialGradient[][] lights = new RadialGradient[STAR_COLORS.length][5];
        for (int color = 0; color < STAR_COLORS.length; color++) {
            Color tint = STAR_COLORS[color];
            for (int level = 0; level < lights[color].length; level++) {
                double brightness = .28 + level * .18;
                lights[color][level] = new RadialGradient(0, 0, .5, .5, .5, true, CycleMethod.NO_CYCLE,
                        new Stop(0, tint.interpolate(Color.WHITE, .55).deriveColor(0, 1, 1, brightness)),
                        new Stop(.18, tint.deriveColor(0, 1, 1, brightness * .86)),
                        new Stop(.48, tint.deriveColor(0, 1, 1, brightness * .17)),
                        new Stop(1, tint.deriveColor(0, 1, 1, 0)));
            }
        }
        for (int i = 0; i < stars.length; i++) {
            double lon = random.nextDouble() * Math.PI * 2;
            double lat = random.nextDouble() < .62
                    ? .42 * Math.sin(lon + .8) + random.nextGaussian() * .10
                    : Math.asin(random.nextDouble() * 2 - 1);
            double magnitude = random.nextDouble();
            int level = magnitude > .996 ? 4 : magnitude > .94 ? 3 : magnitude > .70 ? 2 : magnitude > .34 ? 1 : 0;
            double radius = .9 + level * .55 + random.nextDouble() * .35;
            stars[i] = new Star(GlobeMesh.project(Math.toDegrees(lat), Math.toDegrees(lon) - 180, 1),
                    radius, lights[random.nextInt(STAR_COLORS.length)][level]);
        }
        return stars;
    }

    /** Draws stellar cores and halos in screen pixels so camera zoom never enlarges texture texels. */
    static void drawStars(GraphicsContext graphics, Transform rotation, double width, double height,
                          double focal, double globeRadius) {
        graphics.clearRect(0, 0, width, height);
        double centerX = width / 2, centerY = height / 2;
        if (globeRadius >= Math.hypot(centerX, centerY)) return;

        graphics.save();
        graphics.setFillRule(FillRule.EVEN_ODD);
        graphics.beginPath();
        graphics.rect(0, 0, width, height);
        graphics.moveTo(centerX + globeRadius, centerY);
        graphics.arc(centerX, centerY, globeRadius, globeRadius, 0, 360);
        graphics.closePath();
        graphics.clip();

        for (Star star : STARS) {
            Point3D view = rotation.deltaTransform(star.direction());
            if (view.getZ() <= 0) continue;
            double x = centerX + focal * view.getX() / view.getZ();
            double y = centerY + focal * view.getY() / view.getZ();
            double radius = star.radius();
            if (x < -radius || x > width + radius || y < -radius || y > height + radius) continue;
            if (Math.hypot(x - centerX, y - centerY) + radius <= globeRadius) continue;
            graphics.setFill(star.light());
            graphics.fillOval(x - radius, y - radius, 2 * radius, 2 * radius);
        }
        graphics.restore();
    }
}
