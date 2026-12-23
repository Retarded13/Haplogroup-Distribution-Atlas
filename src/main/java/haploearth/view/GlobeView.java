package haploearth.view;
import java.awt.image.BufferedImage;
import haploearth.service.ObservationRoute;
import java.io.InputStream;
import javax.imageio.ImageIO;
import javafx.geometry.Point3D;
import javafx.scene.*;
import javafx.scene.canvas.Canvas;
import javafx.scene.image.Image;
import javafx.scene.input.MouseButton;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.MeshView;
import javafx.scene.transform.Rotate;
import javafx.scene.transform.Affine;
import javafx.geometry.Point2D;

/** Textured geographic globe. Heat is baked onto its opaque surface, never drawn in screen space. */
public final class GlobeView extends StackPane {
    private static final double RADIUS = 250;
    private static final double BASE_FOV = 30;
    private static final double MAX_DISTANCE_ZOOM = 2.5;
    private static final double MAX_ZOOM = 30;
    // Right-button roll multiplier: smaller means slower (1.0 = original speed).
    private static final double RIGHT_DRAG_SENSITIVITY = 0.35;
    private final Group world = new Group();
    private final Affine orientation = new Affine();
    private Affine grabbedOrientation;
    private Point3D grabbedPoint;
    private Point2D rollStart;
    private MouseButton gestureButton = MouseButton.NONE;
    private final PhongMaterial material = new PhongMaterial(Color.WHITE);
    private final PerspectiveCamera camera = new PerspectiveCamera(true);
    private final SubScene viewport;
    private final Canvas stars = new Canvas();
    private final RouteOverlay route = new RouteOverlay(this::drawRoute);
    private double zoom = 1;
    private final BufferedImage base;
    private final Image baseImage;
    private Image heatImage;
    private boolean showHeat = true;
    public GlobeView() {
        try (InputStream input = textureStream()) {
            base = ImageIO.read(input);
            baseImage = new Image(getClass().getResource(textureResource()).toExternalForm());
        } catch (Exception error) { throw new IllegalStateException("Не удалось прочитать карту Земли", error); }
        MeshView earth = new MeshView(GlobeMesh.create(RADIUS, 192, 96));
        earth.setCullFace(CullFace.BACK);
        material.setDiffuseMap(baseImage);
        material.setSpecularColor(Color.color(.025, .04, .05));
        earth.setMaterial(material);
        world.getChildren().add(earth);
        world.getTransforms().add(orientation);
        resetView();
        AmbientLight ambient = new AmbientLight(Color.color(.58, .60, .63));
        PointLight key = new PointLight(Color.color(.38, .40, .42));
        key.setTranslateX(-450); key.setTranslateY(-350); key.setTranslateZ(-750);
        Group skyRotation = new Group(SkyDome.create());
        skyRotation.getTransforms().add(orientation);
        Group sky = new Group(skyRotation);
        sky.translateZProperty().bind(camera.translateZProperty());
        Group root = new Group(sky, world, ambient, key);
        camera.setNearClip(.1); camera.setFarClip(6000);
        camera.setVerticalFieldOfView(true);
        SubScene scene = new SubScene(root, 1, 1, true, SceneAntialiasing.BALANCED);
        viewport = scene;
        setMinSize(0, 0);
        scene.setManaged(false);
        scene.setFill(Color.TRANSPARENT); scene.setCamera(camera);
        scene.setCursor(Cursor.DEFAULT);
        route.setVisible(false);
        stars.setManaged(false);
        stars.setMouseTransparent(true);
        getChildren().addAll(scene, stars, route);
        javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle();
        clip.widthProperty().bind(widthProperty());
        clip.heightProperty().bind(heightProperty());
        setClip(clip);
        scene.setOnMousePressed(e -> {
            if (gestureButton != MouseButton.NONE) return;
            Point2D cursor = scene.sceneToLocal(e.getSceneX(), e.getSceneY());
            if (e.getButton() == MouseButton.PRIMARY) {
                grabbedPoint = surfacePoint(cursor, scene, false);
                if (grabbedPoint == null) return;
            } else if (e.getButton() == MouseButton.SECONDARY) {
                rollStart = cursor.subtract(scene.getWidth() / 2, scene.getHeight() / 2);
            } else return;
            gestureButton = e.getButton();
            grabbedOrientation = new Affine(orientation);
            scene.setCursor(Cursor.CLOSED_HAND);
        });
        scene.setOnMouseDragged(e -> {
            Point2D cursor = scene.sceneToLocal(e.getSceneX(), e.getSceneY());
            if (gestureButton == MouseButton.SECONDARY && e.isSecondaryButtonDown()) {
                Point2D next = cursor.subtract(scene.getWidth() / 2, scene.getHeight() / 2);
                double angle = GlobeMesh.rollDelta(rollStart, next, RIGHT_DRAG_SENSITIVITY);
                orientation.prepend(new Rotate(angle, Rotate.Z_AXIS));
                rollStart = next;
                drawStars();
                drawRoute();
                e.consume();
            } else if (gestureButton == MouseButton.PRIMARY && e.isPrimaryButtonDown() && grabbedPoint != null) {
                Point3D destination = surfacePoint(cursor, scene, true);
                orientation.setToTransform(grabbedOrientation);
                orientation.prepend(GlobeMesh.grabRotation(grabbedPoint, destination));
                drawStars();
                drawRoute();
            }
        });
        Runnable release = () -> {
            grabbedPoint = null; rollStart = null; gestureButton = MouseButton.NONE;
            scene.setCursor(Cursor.DEFAULT);
        };
        scene.setOnMouseReleased(e -> { if (e.getButton() == gestureButton) release.run(); });
        scene.setOnMouseExited(e -> { if (!e.isPrimaryButtonDown() && !e.isSecondaryButtonDown()) release.run(); });
        scene.addEventHandler(ScrollEvent.SCROLL, e -> {
            release.run();
            zoomBy(e.getDeltaY() > 0 ? 1.1 : 1 / 1.1); e.consume();
        });
    }
    private Point3D surfacePoint(Point2D cursor, SubScene scene, boolean clamp) {
        double distance = -camera.getTranslateZ();
        double focal = scene.getHeight() / (2 * Math.tan(Math.toRadians(camera.getFieldOfView()) / 2));
        Point3D ray = new Point3D((cursor.getX() - scene.getWidth() / 2) / focal,
                (cursor.getY() - scene.getHeight() / 2) / focal, 1).normalize();
        Point3D origin = new Point3D(0, 0, -distance);
        double b = origin.dotProduct(ray);
        double discriminant = b * b - (distance * distance - RADIUS * RADIUS);
        if (discriminant >= 0) return origin.add(ray.multiply(-b - Math.sqrt(discriminant)));
        if (!clamp) return null;
        // Continue along the silhouette when the cursor leaves the globe.
        double z = -RADIUS * RADIUS / distance;
        double rim = Math.sqrt(RADIUS * RADIUS - z * z);
        Point3D direction = new Point3D(ray.getX(), ray.getY(), 0).normalize();
        return new Point3D(direction.getX() * rim, direction.getY() * rim, z);
    }
    private String textureResource() {
        return getClass().getResource("/haploearth/earth-day.jpg") == null
                ? "/haploearth/world-texture.png" : "/haploearth/earth-day.jpg";
    }

    private InputStream textureStream() {
        return getClass().getResourceAsStream(textureResource());
    }

    @Override protected void layoutChildren() {
        double width = Math.max(1, getWidth()), height = Math.max(1, getHeight());
        viewport.setWidth(width);
        viewport.setHeight(height);
        viewport.relocate(0, 0);
        fitCamera(width, height);
        stars.setWidth(width);
        stars.setHeight(height);
        drawStars();
        route.setWidth(width); route.setHeight(height);
        drawRoute();
    }

    static double cameraDistance(double width, double height, double fov, double zoom) {
        double focal = height / (2 * Math.tan(Math.toRadians(fov) / 2));
        double projectedRadius = .41 * Math.min(width, height) * zoom;
        return Math.max(RADIUS * 1.17, Math.hypot(RADIUS, RADIUS * focal / projectedRadius));
    }

    static double fieldOfViewAtZoom(double zoom) {
        double lensZoom = Math.max(1, zoom / MAX_DISTANCE_ZOOM);
        return Math.toDegrees(2 * Math.atan(Math.tan(Math.toRadians(BASE_FOV) / 2) / lensZoom));
    }

    private void fitCamera(double width, double height) {
        camera.setFieldOfView(fieldOfViewAtZoom(zoom));
        double distanceZoom = Math.min(zoom, MAX_DISTANCE_ZOOM);
        camera.setTranslateZ(-cameraDistance(width, height, BASE_FOV, distanceZoom));
    }

    private void drawStars() {
        double focal = stars.getHeight() / (2 * Math.tan(Math.toRadians(camera.getFieldOfView()) / 2));
        double distance = -camera.getTranslateZ();
        double globeRadius = focal * RADIUS / Math.sqrt(distance * distance - RADIUS * RADIUS);
        SkyDome.drawStars(stars.getGraphicsContext2D(), orientation, stars.getWidth(), stars.getHeight(),
                focal, globeRadius);
    }

    public void enableHover(HeatHover hover) { hover.attach(viewport, this::heatLocation, route::findAt, route::hasChain); }

    private Point2D heatLocation(Point2D cursor) {
        if (!showHeat) return null;
        Point3D point = surfacePoint(cursor, viewport, false);
        if (point == null) return null;
        return GlobeMesh.geographic(new Point3D(
                orientation.getMxx() * point.getX() + orientation.getMyx() * point.getY() + orientation.getMzx() * point.getZ(),
                orientation.getMxy() * point.getX() + orientation.getMyy() * point.getY() + orientation.getMzy() * point.getZ(),
                orientation.getMxz() * point.getX() + orientation.getMyz() * point.getY() + orientation.getMzz() * point.getZ()));
    }

    public void setRoute(ObservationRoute.Trace trace) { route.setRoute(trace); drawRoute(); }

    public void setRouteVisible(boolean visible) {
        if (route.isVisible() == visible) return;
        route.setVisible(visible);
        material.setDiffuseColor(visible ? Color.color(.58, .69, .74) : Color.WHITE);
        drawRoute();
    }

    private void drawRoute() {
        if (!route.isVisible()) return;
        double width = viewport.getWidth(), height = viewport.getHeight();
        double distance = -camera.getTranslateZ();
        double focal = height / (2 * Math.tan(Math.toRadians(camera.getFieldOfView()) / 2));
        route.draw(point -> {
            Point3D view = orientation.deltaTransform(point).multiply(RADIUS);
            if (view.getZ() > -RADIUS * RADIUS / distance) return null;
            double scale = focal / (distance + view.getZ());
            return new Point2D(width / 2 + scale * view.getX(), height / 2 + scale * view.getY());
        }, null, 0, zoom);
    }

    public BufferedImage baseTexture() { return base; }
    public void setHeatTexture(Image composite) {
        heatImage = composite;
        material.setDiffuseMap(showHeat ? heatImage : baseImage);
    }
    public void setHeatEnabled(boolean heatEnabled) {
        showHeat = heatEnabled;
        material.setDiffuseMap(showHeat && heatImage != null ? heatImage : baseImage);
    }
    public void resetView() {
        orientation.setToIdentity();
        orientation.append(new Rotate(32, Rotate.X_AXIS));
        orientation.append(new Rotate(25, Rotate.Y_AXIS));
        grabbedPoint = null; rollStart = null; gestureButton = MouseButton.NONE;
        zoom = 1;
        requestLayout();
    }
    public void zoomBy(double factor) {
        zoom = Math.max(.65, Math.min(MAX_ZOOM, zoom * factor));
        requestLayout();
    }
}
