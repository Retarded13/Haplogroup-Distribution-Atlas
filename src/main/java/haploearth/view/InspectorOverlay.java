package haploearth.view;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;

public final class InspectorOverlay extends StackPane {
    private static final double TAB_BAR = 56;
    private final BorderPane drawer;
    private final Label grip = new Label("⋮");
    private double requestedWidth = 330;
    private double dragStart;
    private double dragWidth;

    public InspectorOverlay(Node map, Node inspector) {
        drawer = new BorderPane(inspector);
        drawer.setManaged(false);
        drawer.getStyleClass().add("inspector-drawer");
        drawer.setVisible(false);
        grip.getStyleClass().add("inspector-grip");
        grip.setMinWidth(23);
        grip.setMaxHeight(Double.MAX_VALUE);
        grip.setAlignment(Pos.CENTER);
        grip.setCursor(Cursor.H_RESIZE);
        grip.setFocusTraversable(true);
        grip.setAccessibleText("Ширина панели. Стрелки влево и вправо изменяют размер.");
        Tooltip.install(grip, new Tooltip("Потяните, чтобы увеличить график"));
        grip.setOnMousePressed(event -> {
            if (event.getButton() != MouseButton.PRIMARY) return;
            dragStart = event.getScreenX();
            dragWidth = drawer.getWidth();
            grip.requestFocus();
            event.consume();
        });
        grip.setOnMouseDragged(event -> {
            if (!event.isPrimaryButtonDown()) return;
            resizeDrawer(dragWidth + dragStart - event.getScreenX());
            event.consume();
        });
        grip.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.LEFT) resizeDrawer(drawer.getWidth() + 40);
            else if (event.getCode() == KeyCode.RIGHT) resizeDrawer(drawer.getWidth() - 40);
            else return;
            event.consume();
        });
        BorderPane.setMargin(grip, new Insets(3, 0, 3, 3));
        drawer.setLeft(grip);
        getChildren().addAll(map, drawer);
    }

    public void setInspectorVisible(boolean visible) {
        drawer.setVisible(visible);
        requestLayout();
    }

    private void resizeDrawer(double width) {
        requestedWidth = bounded(width);
        requestLayout();
    }

    private double bounded(double width) {
        double maximum = Math.max(0, getWidth() - 44);
        return Math.max(Math.min(310, maximum), Math.min(maximum, width));
    }

    @Override protected void layoutChildren() {
        super.layoutChildren();
        double width = bounded(requestedWidth);
        drawer.resizeRelocate(getWidth() - width - 8, TAB_BAR, width, Math.max(0, getHeight() - TAB_BAR - 8));
    }
}
