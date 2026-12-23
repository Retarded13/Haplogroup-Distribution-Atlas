package haploearth.view;

import haploearth.model.HeatPoint;
import haploearth.model.LineageType;
import haploearth.model.SampleRecord;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.DoubleFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import javafx.animation.PauseTransition;
import javafx.animation.Animation.Status;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.VBox;
import javafx.stage.Popup;
import javafx.util.Duration;

public final class HeatHover {
    private final Popup popup = new Popup();
    private final Label label = new Label();
    private final Button selectChain = new Button("Выбрать перемещение этой линии");
    private final VBox card;
    private final PauseTransition dismiss;
    private final PauseTransition delay;
    private final DoubleFunction<String> formatDate;
    private List<HeatPoint> points;
    private Image texture;
    private int cellDegrees;
    private Object current;
    private Node anchor;
    private double screenX;
    private double screenY;
    private boolean pinned;
    private final Runnable pause;

    public HeatHover(DoubleFunction<String> formatDate, Consumer<SampleRecord> selectRoute, Runnable pause) {
        this.card = new VBox(8, this.label, this.selectChain);
        this.dismiss = new PauseTransition(Duration.millis(350.0));
        this.delay = new PauseTransition(Duration.millis(250.0));
        this.points = List.of();
        this.formatDate = formatDate;
        this.card.setStyle("-fx-background-color: #132732; -fx-background-radius: 8; -fx-border-color: #557a83; -fx-border-radius: 8; -fx-padding: 10 13;");
        this.label.setStyle("-fx-text-fill: #eef7fc; -fx-font-size: 12px; -fx-line-spacing: 3px;");
        this.label.setWrapText(true);
        this.label.setMaxWidth(320.0);
        this.selectChain.setStyle("-fx-background-color: #244853; -fx-text-fill: #e7f6f7; -fx-padding: 7 11;");
        this.selectChain.managedProperty().bind(this.selectChain.visibleProperty());
        this.selectChain.setVisible(false);
        this.selectChain.setOnAction(event -> {
            if (this.current instanceof SampleRecord row) {
                this.hide();
                selectRoute.accept(row);
            }
        });
        this.card.setOnMouseEntered(event -> this.dismiss.stop());
        this.card.setOnMouseExited(event -> {
            if (!this.pinned) {
                this.dismiss.playFromStart();
            }

        });
        this.popup.getContent().add(this.card);
        this.popup.setAutoFix(true);
        this.popup.setAutoHide(true);
        this.popup.setConsumeAutoHidingEvents(false);
        this.popup.setOnHidden(event -> this.reset());
        this.delay.setOnFinished(event -> this.show());
        this.dismiss.setOnFinished(event -> this.hide());
        this.pause = pause;
    }

    public void attach(Node view, Function<Point2D, Point2D> geographic, Function<Point2D, SampleRecord> routeFind, Predicate<SampleRecord> selectable) {
        view.addEventHandler(MouseEvent.MOUSE_MOVED, event -> {
            if (!this.pinned) {
                Point2D local = view.screenToLocal(event.getScreenX(), event.getScreenY());
                SampleRecord find = local == null ? null : routeFind.apply(local);
                HeatPoint heat = find == null && local != null ? this.sample(geographic.apply(local)) : null;
                Object next = find != null ? find : heat;
                if (next == null) {
                    this.leave();
                } else {
                    this.dismiss.stop();
                    this.anchor = view;
                    this.screenX = event.getScreenX();
                    this.screenY = event.getScreenY();
                    if (!next.equals(this.current)) {
                        this.current = next;
                        this.label.setText(find != null ? this.findText(find) : this.heatText(heat));
                        this.selectChain.setVisible(find != null && selectable.test(find));
                        if (!this.popup.isShowing()) {
                            this.delay.playFromStart();
                        }
                    }

                    if (find == null && this.popup.isShowing()) {
                        this.popup.setAnchorX(this.screenX + 12.0);
                        this.popup.setAnchorY(this.screenY - this.card.getHeight() - 13.0);
                    }
                }
            }
        });
        view.addEventHandler(MouseEvent.MOUSE_EXITED, event -> {
            if (!this.pinned) {
                this.leave();
            }

        });
        view.addEventHandler(MouseEvent.MOUSE_PRESSED, event -> this.hide());
        view.addEventHandler(ScrollEvent.SCROLL, event -> this.hide());
        view.addEventHandler(MouseEvent.MOUSE_CLICKED, event -> {
            if (event.getButton() == MouseButton.PRIMARY && event.isStillSincePress()) {
                Point2D local = view.screenToLocal(event.getScreenX(), event.getScreenY());
                SampleRecord find = local == null ? null : routeFind.apply(local);
                if (find != null) {
                    this.hide();
                    this.pause.run();
                    this.pinned = true;
                    this.current = find;
                    this.anchor = view;
                    this.screenX = event.getScreenX();
                    this.screenY = event.getScreenY();
                    this.label.setText(this.findText(find));
                    this.selectChain.setVisible(selectable.test(find));
                    this.show();
                }
            }
        });
    }

    private void leave() {
        this.delay.stop();
        if (this.popup.isShowing() && this.current instanceof SampleRecord) {
            if (this.dismiss.getStatus() != Status.RUNNING) {
                this.dismiss.playFromStart();
            }
        } else {
            this.hide();
        }
    }

    private void show() {
        if (this.anchor != null && this.anchor.getScene() != null && this.anchor.getScene().getWindow().isShowing()) {
            this.popup.show(this.anchor, this.screenX + 10.0, this.screenY - this.card.prefHeight(346.0) - 8.0);
        }
    }

    private String heatText(HeatPoint point) {
        String name = !point.marker().isBlank() && !point.marker().equals("Все маркеры") ? "Группа ДНК " + point.marker() : "Все выбранные группы";
        return name + "\nТип: " + lineageLabel(point) + "\nЗаписей в этой области: " + point.selectedCount() + "\nСредняя дата: " + this.formatDate.apply(point.representativeBp()) + String.format(Locale.ROOT, "\nЦентр области: %.1f°, %.1f°", point.latitude(), point.longitude());
    }

    private String findText(SampleRecord row) {
        String type = switch (row.lineageType()) {
            case Y_DNA -> "Y-ДНК · отцовская линия";
            case MT_DNA -> "мтДНК · материнская линия";
            case OTHER -> "Другая линия";
        };
        return "Группа ДНК " + row.marker() + "\nТип: " + type
                + "\nДата находки: " + formatDate.apply(row.dateBp())
                + (Double.isNaN(row.dateSdBp()) ? "" : " ± " + Math.round(row.dateSdBp()) + " лет")
                + (row.placeLabel().isBlank() ? "" : "\n" + row.placeLabel())
                + "\nОбразец: " + row.sampleId();
    }

    static String lineageLabel(HeatPoint point) {
        boolean y = point.lineageTypes().contains(LineageType.Y_DNA);
        boolean mt = point.lineageTypes().contains(LineageType.MT_DNA);
        if (y && mt) {
            return "Y-ДНК и мтДНК";
        } else if (y) {
            return "Y-ДНК · отцовская линия";
        } else {
            return mt ? "мтДНК · материнская линия" : "Не указан";
        }
    }

    public void setFrame(List<HeatPoint> points, int cellDegrees, Image texture) {
        if (this.points != points || this.cellDegrees != cellDegrees || this.texture != texture) {
            this.hide();
            this.points = points;
            this.cellDegrees = cellDegrees;
            this.texture = texture;
        }
    }

    public void hide() {
        this.popup.hide();
        this.reset();
    }

    private void reset() {
        this.delay.stop();
        this.dismiss.stop();
        this.pinned = false;
        this.current = null;
        this.anchor = null;
    }

    private HeatPoint sample(Point2D location) {
        if (location != null && this.texture != null && !this.points.isEmpty()) {
            double lon = location.getX();
            double lat = location.getY();
            int x = Math.min((int) this.texture.getWidth() - 1, (int) ((lon + 180.0) * this.texture.getWidth() / 360.0));
            int y = Math.min((int) this.texture.getHeight() - 1, (int) ((90.0 - lat) * this.texture.getHeight() / 180.0));
            return this.texture.getPixelReader().getArgb(Math.max(0, x), Math.max(0, y)) >>> 24 < 20 ? null : nearest(this.points, lat, lon, (double)this.cellDegrees * 2.1);
        } else {
            return null;
        }
    }

    static HeatPoint nearest(List<HeatPoint> points, double lat, double lon, double radius) {
        double phi = Math.toRadians(lat);
        double lambda = Math.toRadians(lon);
        double limit = Math.cos(Math.toRadians(radius));
        HeatPoint result = null;

        for (HeatPoint point : points) {
            double p = Math.toRadians(point.latitude());
            double q = Math.toRadians(point.longitude());
            double closeness = Math.sin(phi) * Math.sin(p) + Math.cos(phi) * Math.cos(p) * Math.cos(lambda - q);
            if (closeness > limit) {
                result = point;
                limit = closeness;
            }
        }

        return result;
    }
}
