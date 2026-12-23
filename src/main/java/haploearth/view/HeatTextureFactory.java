package haploearth.view;
import haploearth.model.HeatPoint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.List;
import javax.imageio.ImageIO;
public final class HeatTextureFactory {
    static final int WIDTH = 1536, HEIGHT = 768;
    static final int FRAME_WIDTH = 768, FRAME_HEIGHT = 384;
    static final int GLOBE_WIDTH = 1536, GLOBE_HEIGHT = 768;
    private static BufferedImage landMask;
    private HeatTextureFactory() { }
    private static synchronized BufferedImage landMask() throws IOException {
        if (landMask == null) landMask = WorldTextureGenerator.createLandMask(WIDTH, HEIGHT);
        return landMask;
    }
    public static byte[] create(List<HeatPoint> points, int cellDegrees) throws IOException {
        return create(points, cellDegrees, false);
    }
    private static BufferedImage previewMask;
    public static byte[] create(List<HeatPoint> points, int cellDegrees, boolean preview) throws IOException {
        return encode(raster(points, cellDegrees, preview));
    }

    public static HeatFrame frame(List<HeatPoint> points, int cellDegrees, BufferedImage base) throws IOException {
        BufferedImage heat = raster(points, cellDegrees, true);
        BufferedImage globe = composite(base, heat, GLOBE_WIDTH, GLOBE_HEIGHT);
        return new HeatFrame(((DataBufferInt) heat.getRaster().getDataBuffer()).getData(),
                ((DataBufferInt) globe.getRaster().getDataBuffer()).getData());
    }

    private static BufferedImage raster(List<HeatPoint> points, int cellDegrees, boolean preview) throws IOException {
        final int width = preview ? FRAME_WIDTH : WIDTH, height = preview ? FRAME_HEIGHT : HEIGHT;
        BufferedImage mask;
        synchronized (HeatTextureFactory.class) {
            if (preview && previewMask == null) previewMask = WorldTextureGenerator.createLandMask(width, height);
            mask = preview ? previewMask : landMask();
        }
        float[] field = new float[width * height];
        double sigma = Math.toRadians(Math.max(1, Math.min(30, cellDegrees)) * .7);
        double cutoff = sigma * 3;
        for (HeatPoint point : new LinkedHashSet<>(points)) {
            double lat = Math.toRadians(point.latitude()), lon = Math.toRadians(point.longitude());
            int top = Math.max(0, (int) Math.floor((90 - point.latitude() - Math.toDegrees(cutoff)) / 180 * height));
            int bottom = Math.min(height - 1, (int) Math.ceil((90 - point.latitude() + Math.toDegrees(cutoff)) / 180 * height));
            double span = Math.abs(lat) + cutoff >= Math.PI / 2 ? Math.PI
                    : Math.asin(Math.min(1, Math.sin(cutoff) / Math.cos(lat)));
            int cx = (int) Math.floor((point.longitude() + 180) / 360 * width);
            int dx = (int) Math.ceil(span / (2 * Math.PI) * width) + 1;
            int left = span == Math.PI ? 0 : cx - dx;
            int right = span == Math.PI ? width - 1 : cx + dx;
            double sinCenter = Math.sin(lat), cosCenter = Math.cos(lat);
            double[] longitudeCosines = new double[right - left + 1];
            for (int xx = left; xx <= right; xx++) {
                double pixelLon = (xx + .5) / width * 2 * Math.PI - Math.PI;
                longitudeCosines[xx - left] = Math.cos(pixelLon - lon);
            }
            for (int y = top; y <= bottom; y++) {
                double pixelLat = Math.toRadians(90 - (y + .5) / height * 180);
                double sinLat = Math.sin(pixelLat), cosLat = Math.cos(pixelLat);
                for (int xx = left; xx <= right; xx++) {
                    int x = Math.floorMod(xx, width);
                    double cosine = sinCenter * sinLat + cosCenter * cosLat * longitudeCosines[xx - left];
                    double distance = Math.acos(Math.max(-1, Math.min(1, cosine)));
                    if (distance > cutoff) continue;
                    float value = (float) (point.sharePercent() / 100 * Math.exp(-distance * distance / (2 * sigma * sigma)));
                    int index = y * width + x;
                    field[index] += value * value * value;
                }
            }
        }
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB_PRE);
        for (int i = 0; i < field.length; i++) {
            if (field[i] < .015 * .015 * .015) continue;
            double value = Math.min(1, Math.cbrt(field[i]));
            int alpha = (int) Math.round(255 * Math.min(1, (value - .015) / .18) * .90);
            int x = i % width, y = i / width;
            alpha = alpha * (mask.getRGB(x, y) & 255) / 255;
            if (alpha > 0) image.setRGB(x, y, alpha << 24 | HeatColorScale.rgb(value * 100));
        }
        return image;
    }
    public static byte[] compose(BufferedImage base, byte[] heat) throws IOException {
        return compose(base, heat, false);
    }
    public static byte[] compose(BufferedImage base, byte[] heat, boolean preview) throws IOException {
        int width = preview ? Math.min(1536, base.getWidth()) : base.getWidth();
        int height = preview ? Math.max(1, (int) ((double) base.getHeight() * width / base.getWidth())) : base.getHeight();
        BufferedImage layer = heat == null ? null : ImageIO.read(new ByteArrayInputStream(heat));
        return encode(composite(base, layer, width, height));
    }

    private static BufferedImage composite(BufferedImage base, BufferedImage heat, int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(base, 0, 0, width, height, null);
        if (heat != null) g.drawImage(heat, 0, 0, width, height, null);
        g.dispose();
        return image;
    }
    public static byte[] encode(BufferedImage image) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }
}
