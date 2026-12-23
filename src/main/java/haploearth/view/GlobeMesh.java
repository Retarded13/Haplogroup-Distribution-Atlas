package haploearth.view;
import javafx.geometry.Point3D;
import javafx.geometry.Point2D;
import javafx.scene.shape.TriangleMesh;
import javafx.scene.transform.Rotate;
final class GlobeMesh {
    private GlobeMesh() { }
    static Point3D project(double latitude, double longitude, double radius) {
        double lat = Math.toRadians(latitude), lon = Math.toRadians(longitude);
        return new Point3D(radius * Math.cos(lat) * Math.sin(lon),
                -radius * Math.sin(lat), -radius * Math.cos(lat) * Math.cos(lon));
    }
    static Point2D geographic(Point3D vector) {
        Point3D point = vector.normalize();
        return new Point2D(Math.toDegrees(Math.atan2(point.getX(), -point.getZ())),
                Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, -point.getY())))));
    }

    static Rotate grabRotation(Point3D from, Point3D to) {
        Point3D a = from.normalize(), b = to.normalize();
        Point3D axis = a.crossProduct(b);
        double cosine = Math.max(-1, Math.min(1, a.dotProduct(b)));
        if (axis.magnitude() < 1e-8) {
            if (cosine > 0) return new Rotate(0);
            axis = a.crossProduct(Math.abs(a.getX()) < .8 ? Rotate.X_AXIS : Rotate.Y_AXIS);
        }
        return new Rotate(Math.toDegrees(Math.acos(cosine)), axis);
    }
    static double rollAngle(Point2D from, Point2D to) {
        if (from.magnitude() < 12 || to.magnitude() < 12) return (to.getX() - from.getX()) * .4;
        double angle = Math.toDegrees(Math.atan2(to.getY(), to.getX()) - Math.atan2(from.getY(), from.getX()));
        return Math.IEEEremainder(angle, 360);
    }
    static double rollDelta(Point2D from, Point2D to, double sensitivity) {
        double limit = from.distance(to) * .4;
        return Math.max(-limit, Math.min(limit, rollAngle(from, to))) * sensitivity;
    }
    static Point2D projectStar(Point3D direction, javafx.scene.transform.Transform rotation,
                               double width, double height, double fieldOfView) {
        Point3D view = rotation.deltaTransform(direction);
        if (view.getZ() <= 0) return null;
        double focal = height / (2 * Math.tan(Math.toRadians(fieldOfView) / 2));
        double x = width / 2 + focal * view.getX() / view.getZ();
        double y = height / 2 + focal * view.getY() / view.getZ();
        return x >= 0 && x <= width && y >= 0 && y <= height ? new Point2D(x, y) : null;
    }
    static TriangleMesh create(double radius, int columns, int rows) {
        TriangleMesh mesh = new TriangleMesh();
        for (int row = 0; row <= rows; row++) {
            for (int column = 0; column <= columns; column++) {
                float u = column / (float) columns, v = row / (float) rows;
                Point3D p = project(90 - v * 180, u * 360 - 180, radius);
                mesh.getPoints().addAll((float) p.getX(), (float) p.getY(), (float) p.getZ());
                mesh.getTexCoords().addAll(u, v);
            }
        }
        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                int a = row * (columns + 1) + column, b = a + 1, c = a + columns + 1, d = c + 1;
                if (row > 0) face(mesh, a, c, b);
                if (row < rows - 1) face(mesh, b, c, d);
            }
        }
        return mesh;
    }
    private static void face(TriangleMesh mesh, int a, int b, int c) {
        mesh.getFaces().addAll(a, a, b, b, c, c);
        mesh.getFaceSmoothingGroups().addAll(1);
    }
}
