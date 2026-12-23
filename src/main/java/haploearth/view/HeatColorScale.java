package haploearth.view;
import javafx.scene.paint.Color;
public final class HeatColorScale {
    private static final int[] COLORS = {0x20cfbf, 0x39db83, 0xc4ed42, 0xffd33c, 0xff792f, 0xf33649};
    private HeatColorScale() { }
    public static int rgb(double value) {
        double position = Math.max(0, Math.min(100, value)) / 100 * (COLORS.length - 1);
        int i = Math.min(COLORS.length - 2, (int) position);
        double f = position - i;
        int rgb = 0;
        for (int shift : new int[]{16, 8, 0}) {
            int a = COLORS[i] >> shift & 255, b = COLORS[i + 1] >> shift & 255;
            rgb |= (int) Math.round(a + (b - a) * f) << shift;
        }
        return rgb;
    }
    public static Color color(double value) {
        int rgb = rgb(value);
        return Color.rgb(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255);
    }
}
