package haploearth.view;

import haploearth.model.HeatPoint;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.List;
import javax.imageio.ImageIO;
import javafx.geometry.Point3D;
import javafx.scene.shape.TriangleMesh;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MapRenderingTest {
    @Test void routeFindsStaySmallAndShrinkWhenZoomingOut() {
        assertEquals(RouteOverlay.pointRadius(1), RouteOverlay.pointRadius(.65), 1e-9);
        assertTrue(RouteOverlay.pointRadius(1) < RouteOverlay.pointRadius(30));
        assertTrue(RouteOverlay.pointRadius(30) < 2.1);
    }

    @Test void routeLinkPickingMeasuresTheActualSegment() {
        var a = new javafx.geometry.Point2D(0, 0);
        var b = new javafx.geometry.Point2D(10, 0);
        assertEquals(3, RouteOverlay.segmentDistance(new javafx.geometry.Point2D(5, 3), a, b), 1e-9);
        assertEquals(5, RouteOverlay.segmentDistance(new javafx.geometry.Point2D(13, 4), a, b), 1e-9);
    }

    @Test void connectedBranchesShareAColorAndSeparateGroupsGetDifferentColors() {
        var a = new Point3D(1, 0, 0);
        var b = new Point3D(2, 0, 0);
        var c = new Point3D(3, 0, 0);
        var d = new Point3D(4, 0, 0);
        var e = new Point3D(5, 0, 0);
        var f = new Point3D(6, 0, 0);
        var branch = List.of(new RoutePalette.Connection(a, b), new RoutePalette.Connection(b, c),
                new RoutePalette.Connection(b, d), new RoutePalette.Connection(e, f));
        var colors = RoutePalette.assign(branch, java.util.Map.of());
        assertEquals(2, new java.util.HashSet<>(colors.values()).size());
        for (var edge : branch) assertEquals(colors.get(edge.start()), colors.get(edge.end()));
        assertNotEquals(colors.get(a), colors.get(e));
    }

    @Test void aGrowingGroupKeepsItsColorAndSeparatedGroupsDoNotShareIt() {
        var a = new Point3D(1, 0, 0);
        var b = new Point3D(2, 0, 0);
        var c = new Point3D(3, 0, 0);
        var d = new Point3D(4, 0, 0);
        var e = new Point3D(5, 0, 0);
        var first = RoutePalette.assign(List.of(new RoutePalette.Connection(a, b)), java.util.Map.of());
        var grown = RoutePalette.assign(List.of(new RoutePalette.Connection(b, c),
                new RoutePalette.Connection(c, d), new RoutePalette.Connection(d, e)), first);
        assertEquals(first.get(b), grown.get(e));
        var split = RoutePalette.assign(List.of(new RoutePalette.Connection(b, c),
                new RoutePalette.Connection(d, e)), grown);
        assertEquals(split.get(b), split.get(c));
        assertEquals(split.get(d), split.get(e));
        assertNotEquals(split.get(b), split.get(d));
        assertTrue(split.containsValue(grown.get(e)));
    }

    @Test void closeGlobeZoomNarrowsTheLensWithoutChangingNormalView() {
        assertEquals(30, GlobeView.fieldOfViewAtZoom(1), 1e-9);
        assertEquals(30, GlobeView.fieldOfViewAtZoom(2.5), 1e-9);
        double closeFov = GlobeView.fieldOfViewAtZoom(30);
        assertTrue(closeFov > 0 && closeFov < 10);
        assertEquals(12, Math.tan(Math.toRadians(15)) / Math.tan(Math.toRadians(closeFov / 2)), 1e-9);
    }

    @Test void newRelationshipLinesFadeInAndReachFullOpacity() {
        long start = 1_000_000_000;
        assertEquals(0, RouteOverlay.opacityAt(start, start - 1), 1e-9);
        assertEquals(0, RouteOverlay.opacityAt(start, start), 1e-9);
        assertEquals(.5, RouteOverlay.opacityAt(start, start + 140_000_000), 1e-9);
        assertEquals(1, RouteOverlay.opacityAt(start, start + 280_000_000), 1e-9);
        assertEquals(1, RouteOverlay.opacityAt(start, start + 900_000_000), 1e-9);
    }

    @Test void joiningRouteCrossesTheShortSideOfTheDateLine() {
        var start = GlobeMesh.project(0, 178, 1);
        var end = GlobeMesh.project(0, -178, 1);
        var arc = RouteOverlay.arc(start, end);
        assertEquals(start, arc.getFirst());
        assertEquals(end, arc.getLast());
        assertTrue(arc.stream().allMatch(p -> Math.abs(GlobeMesh.geographic(p).getX()) >= 177.99));
        assertTrue(RouteOverlay.arc(start, start.multiply(-1)).stream()
                .allMatch(p -> Math.abs(p.magnitude() - 1) < 1e-8));
    }

    @Test void pickingFindsNearbyHeatAcrossDateLineAndRejectsDistantCells() {
        HeatPoint near = point(65, 179);
        HeatPoint far = point(60, -125);
        assertSame(near, HeatHover.nearest(List.of(far, near), 65, -179, 6));
        assertNull(HeatHover.nearest(List.of(far, near), 14, -179, 6));
    }

    @Test void timeInterpolationPreservesFlatOpacityAndAnOpaqueGlobe() throws Exception {
        var base = new BufferedImage(4, 2, BufferedImage.TYPE_INT_RGB);
        HeatFrame empty = HeatTextureFactory.frame(List.of(), 10, base);
        HeatFrame warm = HeatTextureFactory.frame(List.of(point(0, 10)), 10, base);
        int width = HeatTextureFactory.FRAME_WIDTH;
        int pixel = HeatTextureFactory.FRAME_HEIGHT / 2 * width + (int) (190.0 / 360 * width);

        assertEquals(0, empty.flat()[pixel]);
        int alpha = warm.flat()[pixel] >>> 24;
        assertTrue(alpha > 200);
        assertEquals(alpha / 2, HeatTransition.blend(empty.flat()[pixel], warm.flat()[pixel], 128) >>> 24);
        int globePixel = HeatTextureFactory.GLOBE_HEIGHT / 2 * HeatTextureFactory.GLOBE_WIDTH
                + (int) (190.0 / 360 * HeatTextureFactory.GLOBE_WIDTH);
        assertTrue(warm.globe()[globePixel] != empty.globe()[globePixel]);
        assertEquals(255, HeatTransition.blend(empty.globe()[globePixel], warm.globe()[globePixel], 128) >>> 24);
        assertEquals(empty.flat()[pixel], HeatTransition.blend(empty.flat()[pixel], warm.flat()[pixel], 0));
        assertEquals(warm.flat()[pixel], HeatTransition.blend(empty.flat()[pixel], warm.flat()[pixel], 256));
    }

    @Test void neighboringHotCellsMergeAcrossTheirMidpoint() throws Exception {
        var image = heat(List.of(point(48, 10), point(48, 20)));
        int y = (int) ((90 - 48.0) / 180 * image.getHeight());
        int center = (int) (195.0 / 360 * image.getWidth());
        for (int x = center - 10; x <= center + 10; x++) {
            int pixel = image.getRGB(x, y);
            assertTrue(pixel >>> 24 > 200);
            assertTrue((pixel >> 16 & 255) > 225);
            assertTrue((pixel >> 8 & 255) < 80, "The boundary must remain in the hot band");
        }
    }

    @Test void globeFitsTheShortSideAtDefaultZoom() {
        for (double[] size : List.of(new double[]{300, 720}, new double[]{640, 480}, new double[]{1_200, 400})) {
            double width = size[0], height = size[1];
            double distance = GlobeView.cameraDistance(width, height, 30, 1);
            double focal = height / (2 * Math.tan(Math.toRadians(15)));
            double diameter = 2 * focal * 250 / Math.sqrt(distance * distance - 250 * 250);
            assertEquals(.82 * Math.min(width, height), diameter, .01);
            assertTrue(GlobeView.cameraDistance(width, height, 30, 1.3) < distance);
        }
    }

    private HeatPoint point(double latitude, double longitude) {
        return new HeatPoint(latitude, longitude, 100, 25, 25, "test", 1000, false);
    }
    private BufferedImage heat(List<HeatPoint> points) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(HeatTextureFactory.create(points, 10)));
    }
    private int alpha(BufferedImage image, double latitude, double longitude) {
        int x = Math.min(image.getWidth() - 1, (int) ((longitude + 180) / 360 * image.getWidth()));
        int y = Math.min(image.getHeight() - 1, (int) ((90 - latitude) / 180 * image.getHeight()));
        return image.getRGB(x, y) >>> 24;
    }

    @Test void heatWrapsTheDatelineAndDoesNotMirrorLatitude() throws Exception {
        BufferedImage image = heat(List.of(point(67, 179)));
        assertTrue(alpha(image, 67, 179) > 200);
        assertTrue(alpha(image, 67, -179) > 200);
        assertEquals(0, alpha(image, -67, 179));
        assertEquals(0, alpha(image, 0, 0));
        int center = image.getRGB((int) (359.0 / 360 * image.getWidth()), (int) ((90 - 67.0) / 180 * image.getHeight()));
        assertTrue((center >> 16 & 255) > (center >> 8 & 255), "Peak should be red");
    }

    @Test void overlappingIdenticalPointsDoNotInventHigherIntensity() throws Exception {
        HeatPoint point = new HeatPoint(0, 0, 40, 10, 25, "test", 1000, false);
        assertArrayEquals(HeatTextureFactory.create(List.of(point), 10),
                HeatTextureFactory.create(List.of(point, point), 10));
    }

    @Test void polarHeatReachesGreenlandButDoesNotPaintTheArcticOcean() throws Exception {
        BufferedImage image = heat(List.of(point(90, 0)));
        assertTrue(alpha(image, 79, -40) > 200);
        assertEquals(0, alpha(image, 79, -150));
        assertEquals(0, alpha(image, 50, 0));
    }

    @Test void heatIsClippedToLandOnBothMaps() throws Exception {
        BufferedImage image = heat(List.of(point(0, 10)));
        assertTrue(alpha(image, 0, 10) > 200);
        assertEquals(0, alpha(image, 0, -5), "Heat must stop at the Atlantic coast");
    }

    @Test void grabRotationKeepsTheCapturedSurfacePointUnderTheCursor() {
        var initial = new javafx.scene.transform.Affine();
        initial.append(new javafx.scene.transform.Rotate(32, javafx.scene.transform.Rotate.X_AXIS));
        initial.append(new javafx.scene.transform.Rotate(25, javafx.scene.transform.Rotate.Y_AXIS));
        Point3D anchor = GlobeMesh.project(40, 30, 250);
        Point3D from = initial.transform(anchor);
        for (Point3D to : List.of(new Point3D(80, 50, -230), new Point3D(-90, -60, -220), from, from.multiply(-1))) {
            var orientation = new javafx.scene.transform.Affine(initial);
            orientation.prepend(GlobeMesh.grabRotation(from, to));
            assertTrue(orientation.transform(anchor).normalize().distance(to.normalize()) < 1e-7);
        }
    }

    @Test void composedEarthIsOpaqueIncludingTransparentHeatPixels() throws Exception {
        BufferedImage base = new BufferedImage(4, 2, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 2; y++) for (int x = 0; x < 4; x++) base.setRGB(x, y, 0x123456);
        BufferedImage transparent = new BufferedImage(4, 2, BufferedImage.TYPE_INT_ARGB);
        transparent.setRGB(0, 0, 0x80ff0000);
        BufferedImage result = ImageIO.read(new ByteArrayInputStream(
                HeatTextureFactory.compose(base, HeatTextureFactory.encode(transparent))));
        assertEquals(0xff123456, result.getRGB(3, 1));
        assertEquals(255, result.getRGB(0, 0) >>> 24);
        assertTrue((result.getRGB(0, 0) >> 16 & 255) > 0x12);
    }

    @Test void globeCoordinatesAndTriangleWindingMatchTheGeographicTexture() {
        assertTrue(GlobeMesh.project(0, 0, 1).getZ() < 0, "Greenwich faces the camera");
        assertTrue(GlobeMesh.project(0, 30, 1).getX() > 0, "East must appear on the right");
        assertTrue(GlobeMesh.project(90, 0, 1).getY() < 0, "North is up");
        TriangleMesh mesh = GlobeMesh.create(1, 16, 8);
        assertEquals(17 * 9, mesh.getPoints().size() / 3);
        assertEquals(16 * 14, mesh.getFaces().size() / 6);
        for (int i = 0; i < mesh.getFaces().size(); i += 6) {
            Point3D a = vertex(mesh, mesh.getFaces().get(i));
            Point3D b = vertex(mesh, mesh.getFaces().get(i + 2));
            Point3D c = vertex(mesh, mesh.getFaces().get(i + 4));
            assertTrue(b.subtract(a).crossProduct(c.subtract(a)).dotProduct(a) > 1e-6, "Outward-facing triangles");
        }
        int equatorGreenwich = (4 * 17 + 8) * 2;
        assertEquals(.5, mesh.getTexCoords().get(equatorGreenwich), 1e-6);
        assertEquals(.5, mesh.getTexCoords().get(equatorGreenwich + 1), 1e-6);
    }
    @Test void rightDragRollsTheDiskWithoutMovingItsCentre() {
        var from = new javafx.geometry.Point2D(100, 0);
        var to = new javafx.geometry.Point2D(0, 100);
        double angle = GlobeMesh.rollAngle(from, to);
        assertEquals(90, angle, 1e-9);
        var rotation = new javafx.scene.transform.Rotate(angle, javafx.scene.transform.Rotate.Z_AXIS);
        assertTrue(rotation.transform(new Point3D(100, 0, -250)).distance(new Point3D(0, 100, -250)) < 1e-8);
        assertEquals(new Point3D(0, 0, -250), rotation.transform(new Point3D(0, 0, -250)));
        assertTrue(Math.abs(GlobeMesh.rollAngle(new javafx.geometry.Point2D(-100, 1), new javafx.geometry.Point2D(-100, -1))) < 2);
        assertTrue(Double.isFinite(GlobeMesh.rollAngle(javafx.geometry.Point2D.ZERO, to)));
    }
    @Test void rightDragSensitivityIsLinearAndCannotJumpNearTheCentre() {
        var a = new javafx.geometry.Point2D(200, 0);
        var b = new javafx.geometry.Point2D(200, 20);
        assertEquals(GlobeMesh.rollDelta(a, b, 1) * .35, GlobeMesh.rollDelta(a, b, .35), 1e-9);
        assertEquals(0, GlobeMesh.rollDelta(a, b, 0), 1e-9);
        assertTrue(Math.abs(GlobeMesh.rollDelta(new javafx.geometry.Point2D(-13, 0), new javafx.geometry.Point2D(13, 0), .35)) < 4);
    }
    @Test void starsFollowTheSameViewRotationAndHideBehindTheCamera() {
        var direction = new Point3D(.05, 0, 1);
        var origin = GlobeMesh.projectStar(direction, new javafx.scene.transform.Affine(), 800, 600, 30);
        var rolled = GlobeMesh.projectStar(direction, new javafx.scene.transform.Rotate(90, javafx.scene.transform.Rotate.Z_AXIS), 800, 600, 30);
        assertNotNull(origin); assertNotNull(rolled);
        assertEquals(300, origin.getY(), 1e-8);
        assertEquals(400, rolled.getX(), 1e-8);
        assertEquals(origin.getX() - 400, rolled.getY() - 300, 1e-8);
        assertNull(GlobeMesh.projectStar(direction, new javafx.scene.transform.Rotate(180, javafx.scene.transform.Rotate.Y_AXIS), 800, 600, 30));
    }
    private Point3D vertex(TriangleMesh mesh, int index) {
        return new Point3D(mesh.getPoints().get(index * 3), mesh.getPoints().get(index * 3 + 1), mesh.getPoints().get(index * 3 + 2));
    }
}
