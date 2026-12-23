package haploearth.view;

import java.nio.IntBuffer;
import java.util.function.DoubleConsumer;
import javafx.animation.Interpolator;
import javafx.animation.Transition;
import javafx.scene.image.Image;
import javafx.scene.image.PixelBuffer;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.util.Duration;

public final class HeatTransition {
    private final Surface flat = new Surface(HeatTextureFactory.FRAME_WIDTH, HeatTextureFactory.FRAME_HEIGHT);
    private final Surface globe = new Surface(HeatTextureFactory.GLOBE_WIDTH, HeatTextureFactory.GLOBE_HEIGHT);
    private HeatFrame settled;
    private Transition animation;
    private boolean initialized;

    public Image flatImage() { return flat.image; }
    public Image globeImage() { return globe.image; }

    public void stop() {
        if (animation == null) return;
        Transition previous = animation;
        animation = null;
        settled = null;
        previous.stop();
    }

    public void show(HeatFrame frame, Duration duration, DoubleConsumer progress, Runnable finished) {
        stop();
        if (!initialized) {
            flat.write(frame.flat());
            globe.write(frame.globe());
            initialized = true;
            settled = frame;
            progress.accept(1);
            finished.run();
            return;
        }

        int[] fromFlat = settled == null ? flat.pixels.clone() : settled.flat();
        int[] fromGlobe = settled == null ? globe.pixels.clone() : settled.globe();
        boolean sameFrame = settled == frame;
        animation = new Transition() {
            {
                setCycleDuration(duration);
                setInterpolator(Interpolator.LINEAR);
            }

            @Override protected void interpolate(double fraction) {
                if (animation != this) return;
                if (!sameFrame) {
                    int weight = (int) Math.round(fraction * 256);
                    flat.mix(fromFlat, frame.flat(), weight);
                    globe.mix(fromGlobe, frame.globe(), weight);
                }
                progress.accept(fraction);
            }
        };
        animation.setOnFinished(event -> {
            settled = frame;
            animation = null;
            finished.run();
        });
        animation.play();
    }

    static int blend(int from, int to, int weight) {
        int rest = 256 - weight;
        int rb = ((from & 0x00ff00ff) * rest + (to & 0x00ff00ff) * weight) >>> 8 & 0x00ff00ff;
        int ag = ((from >>> 8 & 0x00ff00ff) * rest + (to >>> 8 & 0x00ff00ff) * weight) & 0xff00ff00;
        return rb | ag;
    }

    private static final class Surface {
        final int[] pixels;
        final PixelBuffer<IntBuffer> buffer;
        final WritableImage image;

        Surface(int width, int height) {
            pixels = new int[width * height];
            buffer = new PixelBuffer<>(width, height, IntBuffer.wrap(pixels), PixelFormat.getIntArgbPreInstance());
            image = new WritableImage(buffer);
        }

        void write(int[] source) {
            buffer.updateBuffer(ignored -> {
                System.arraycopy(source, 0, pixels, 0, pixels.length);
                return null;
            });
        }

        void mix(int[] from, int[] to, int weight) {
            buffer.updateBuffer(ignored -> {
                for (int i = 0; i < pixels.length; i++) pixels[i] = blend(from[i], to[i], weight);
                return null;
            });
        }
    }
}
