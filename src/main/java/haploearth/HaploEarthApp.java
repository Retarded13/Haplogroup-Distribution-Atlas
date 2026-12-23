package haploearth;
import haploearth.data.*;
import haploearth.model.*;
import haploearth.service.*;
import haploearth.view.*;
import java.io.File;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.prefs.Preferences;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javafx.animation.Animation;
import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.chart.*;
import javafx.scene.image.Image;
import javafx.scene.layout.*;
import javafx.scene.image.ImageView;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.concurrent.Task;
import javafx.util.Duration;
import javafx.util.StringConverter;

public final class HaploEarthApp extends Application {
    private final HaploAnalytics analytics = new HaploAnalytics();
    private final AadrAnnoImporter importer = new AadrAnnoImporter();
    private final Preferences preferences = Preferences.userNodeForPackage(HaploEarthApp.class);
    private final ExecutorService renderExecutor = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "haploearth-render");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicReference<RenderRequest> latestRender = new AtomicReference<>();
    private final AtomicBoolean renderWorkerRunning = new AtomicBoolean();
    private final Map<RenderKey, MapResult> renderCache = new LinkedHashMap<>(16, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<RenderKey, MapResult> eldest) {
            return size() > 8;
        }
    };
    private TrendKey trendKey;
    private List<TrendPoint> cachedTrend = List.of();
    private TrendKey displayedRouteKey;
    private ObservationRoute.Trace displayedRoute = ObservationRoute.Trace.EMPTY;
    private ObservationRoute.Trace visibleRoute = ObservationRoute.Trace.EMPTY;
    private final RouteFocus routeFocus = new RouteFocus();
    private List<TrendPoint> displayedTrend;
    private HeatTransition heatTransition;
    private HeatHover heatHover;
    private Dataset dataset = new Dataset("Allen Ancient DNA Resource", "", false, java.time.Instant.now(), List.of());
    private List<Double> timeBins = List.of();
    private GlobeView globe;
    private FlatMapView flatMap;
    private static final String ALL_MARKERS = "Все маркеры";
    private ComboBox<String> markerChoice;
    private Label markerCountBadge;
    private final Map<String, Integer> markerCounts = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private int totalMarkerCount;
    private MenuButton popularMarkers;
    private CatalogKey catalogKey;
    private List<HaploAnalytics.MarkerCount> cachedCatalog = List.of();
    private List<HaploAnalytics.MarkerCount> displayedCatalog;
    private ComboBox<String> lineageChoice;
    private ComboBox<String> populationChoice;
    private TextField searchField;
    private CheckBox qualityOnly;
    private Task<ImportResult> dataTask;
    private Slider timeSlider;
    private ComboBox<Integer> periodChoice;
    private static final int DEFAULT_PERIOD_YEARS = 2_000;
    private ComboBox<String> speedChoice;
    private Label timeLabel;
    private Label statusLabel;
    private Label datasetBadge;
    private Label statSamples;
    private Label statLocations;
    private Label statMarkers;
    private Label statSources;
    private Label detailText;
    private Hyperlink detailSource;
    private TableView<SampleRecord> table;
    private boolean playing, movingSlider;
    private final PauseTransition scrubRender = new PauseTransition(Duration.millis(65));
    private Button playbackButton;
    private TabPane mapTabs, inspectorTabs;
    private ToggleButton heatButton, routeButton;
    private Label routeHint;
    private Button showAllRoutes;
    private Label inspectorTitle, periodLabel;
    private AreaChart<Number, Number> trendChart;
    private RenderRequest pendingRender;
    private long timelineRevision;
    private boolean timelineLoading;
    private boolean updatingControls;

    private final Image logoImage = loadImage("/haploearth/assets/logo-dna.png");
    private final Image playImage = loadImage("/haploearth/assets/play.png");
    private final Image pauseImage = loadImage("/haploearth/assets/pause.png");
    private final Image zoomInImage = loadImage("/haploearth/assets/map-zoom-in-v4.png");
    private final Image zoomOutImage = loadImage("/haploearth/assets/map-zoom-out-v4.png");
    private final Image resetMapImage = loadImage("/haploearth/assets/map-reset-v4.png");

    @Override public void start(Stage stage) {
        BorderPane root = new BorderPane(); root.getStyleClass().add("app-root");
        globe = new GlobeView(); flatMap = new FlatMapView();
        heatTransition = new HeatTransition();
        heatHover = new HeatHover(HaploEarthApp::formatBp, this::selectRoute, () -> { if (playing) stopPlayback(); });
        flatMap.enableHover(heatHover);
        globe.enableHover(heatHover);
        root.setTop(buildHeader(stage));
        root.setLeft(buildFilters());
        root.setCenter(buildMaps(buildInspector()));
        updateLayers();
        root.setBottom(buildTimeline());
        Scene scene = new Scene(root, 1480, 880);
        scene.getStylesheets().add(getClass().getResource("/haploearth.css").toExternalForm());
        stage.getIcons().setAll(logoImage);
        stage.setTitle("Haplo Earth — Атлас гаплогрупп");
        stage.setMinWidth(1120); stage.setMinHeight(720); stage.setScene(scene); stage.show();
        root.requestFocus();
        refreshControls();
        restoreAadr();
    }
    @Override public void stop() {
        timelineRevision++;
        if (dataTask != null) dataTask.cancel();
        if (heatHover != null) heatHover.hide();
        stopPlayback();
        renderExecutor.shutdownNow();
    }
    private Node buildHeader(Stage stage) {
        ImageView mark = iconView(logoImage, 46);
        StackPane logoFrame = new StackPane(mark);
        logoFrame.getStyleClass().add("brand-logo-frame");
        logoFrame.setMinSize(52, 52);
        logoFrame.setPrefSize(52, 52);
        logoFrame.setMaxSize(52, 52);
        Label name = label("Карта древней ДНК", "brand");
        VBox identity = new VBox(3, name, label("Haplo Earth", "app-name"));
        datasetBadge = label("", "dataset-badge");
        searchField = new TextField(); searchField.setPromptText("Место, группа ДНК или номер находки"); searchField.setPrefWidth(270);
        searchField.textProperty().addListener((o,a,b) -> refresh());
        MenuButton data = new MenuButton("Данные AADR");
        MenuItem local = new MenuItem("Открыть аннотацию…");
        local.setOnAction(e -> chooseImport(stage));
        MenuItem aadr = new MenuItem("Обновить из Harvard Dataverse");
        aadr.setOnAction(e -> syncAadr());
        data.getItems().addAll(local, aadr);
        HBox header = new HBox(16, logoFrame, identity, spacer(), datasetBadge, searchField, data);
        header.setAlignment(Pos.CENTER_LEFT); header.getStyleClass().add("topbar"); return header;
    }
    private Node buildFilters() {
        VBox panel = new VBox(9); panel.getStyleClass().addAll("panel", "filters"); panel.setPrefWidth(235); panel.setMinWidth(210); panel.setMaxWidth(235);
        markerChoice = new ComboBox<>(); markerChoice.setEditable(true); markerChoice.setTooltip(new Tooltip("Доступные маркеры для текущих фильтров. Введите точный код и нажмите Enter.")); markerChoice.setMaxWidth(Double.MAX_VALUE);
        lineageChoice = new ComboBox<>(); lineageChoice.setMaxWidth(Double.MAX_VALUE);
        lineageChoice.setConverter(new StringConverter<String>() {
            public String toString(String value) {
                if (value == null) return "";
                return switch (value) {
                    case "Y-ДНК" -> "Отцовская (Y-ДНК)";
                    case "мтДНК" -> "Материнская (мтДНК)";
                    default -> value;
                };
            }
            public String fromString(String value) { return value; }
        });
        populationChoice = new ComboBox<>(); populationChoice.setEditable(true); populationChoice.setMaxWidth(Double.MAX_VALUE);
        markerChoice.setConverter(new StringConverter<String>() {
            public String toString(String value) { return value == null ? "" : value; }
            public String fromString(String value) {
                String search = value == null ? "" : value.strip();
                return markerChoice.getItems().stream().filter(marker -> marker.equalsIgnoreCase(search))
                        .findFirst().orElse(markerChoice.getValue());
            }
        });
        markerChoice.setCellFactory(view -> new ListCell<>() {
            @Override protected void updateItem(String marker, boolean empty) {
                super.updateItem(marker, empty);
                setText(empty || marker == null ? null : marker + "  ·  " + markerCount(marker));
            }
        });
        markerCountBadge = label("0", "dataset-badge");
        markerCountBadge.setTooltip(new Tooltip("Количество записей выбранного маркера в текущем периоде"));
        HBox markerInput = new HBox(6, markerChoice, markerCountBadge);
        markerInput.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(markerChoice, Priority.ALWAYS);
        popularMarkers = new MenuButton("Популярные маркеры");
        popularMarkers.setMaxWidth(Double.MAX_VALUE);
        popularMarkers.setDisable(true);
        popularMarkers.setTooltip(new Tooltip("Восемь групп ДНК с наибольшим числом записей при текущих фильтрах."));
        populationChoice.getEditor().textProperty().addListener((o,a,b) -> { if (!java.util.Objects.equals(populationChoice.getValue(), b)) populationChoice.setValue(b); });
        markerChoice.valueProperty().addListener((o, a, b) -> {
            updateMarkerCountBadge();
            rebuildTimeBins();
        });
        lineageChoice.valueProperty().addListener((o, a, b) -> {
            if (updatingControls) return;
            updatingControls = true;
            markerChoice.setValue(ALL_MARKERS);
            updatingControls = false;
            rebuildTimeBins();
        });
        populationChoice.valueProperty().addListener((o,a,b) -> rebuildTimeBins());
        qualityOnly = new CheckBox("Только проверенные записи"); qualityOnly.setOnAction(e -> rebuildTimeBins());
        periodLabel = label("", "period-value"); periodLabel.setWrapText(true);
        periodChoice = new ComboBox<>(FXCollections.observableArrayList(500, 1_000, DEFAULT_PERIOD_YEARS, 5_000, 10_000));
        periodChoice.setMaxWidth(Double.MAX_VALUE);
        periodChoice.setConverter(new StringConverter<Integer>() {
            public String toString(Integer years) { return years == null ? "" : years + " лет"; }
            public Integer fromString(String value) { return Integer.valueOf(value); }
        });
        periodChoice.setValue(DEFAULT_PERIOD_YEARS);
        periodChoice.valueProperty().addListener((o, a, b) -> refresh());
        VBox period = new VBox(7, label("Сколько лет показать", "field-label"), periodChoice, periodLabel);
        Label groupHelp = label("Гаплогруппа — ветвь одной наследственной линии.", "muted-copy");
        groupHelp.setWrapText(true);
        VBox markerField = field("Группа ДНК (гаплогруппа)", markerInput);
        markerField.getChildren().addAll(popularMarkers, groupHelp);
        searchField.setTooltip(new Tooltip("Поиск сужает только список записей; карта сохраняет выбранные фильтры."));
        Button reset = new Button("Сбросить фильтры"); reset.setMaxWidth(Double.MAX_VALUE); reset.setOnAction(e -> {
            updatingControls = true;
            markerChoice.setValue(ALL_MARKERS);
            lineageChoice.setValue(defaultLineage());
            populationChoice.setValue("Все группы");
            qualityOnly.setSelected(false); searchField.clear(); periodChoice.setValue(DEFAULT_PERIOD_YEARS);
            updatingControls = false; rebuildTimeBins();
        });
        panel.getChildren().addAll(label("Фильтры", "panel-title"), new Separator(),
                field("Линия наследования", lineageChoice), markerField,
                field("Группа образцов AADR", populationChoice), period, qualityOnly, reset);
        BorderPane.setMargin(panel, new Insets(10, 0, 10, 12)); return panel;
    }
    private Node buildMaps(Node inspector) {
        mapTabs = new TabPane(tab("Плоская карта", flatMap), tab("3D-глобус", globe));
        mapTabs.getStyleClass().add("map-tabs");
        heatButton = new ToggleButton("Тепловая карта"); heatButton.setSelected(true);
        heatButton.setOnAction(e -> updateLayers());
        InspectorOverlay overlay = new InspectorOverlay(mapTabs, inspector);
        ToggleButton inspectorButton = new ToggleButton("Записи и график");
        inspectorButton.setOnAction(event -> { heatHover.hide(); overlay.setInspectorVisible(inspectorButton.isSelected()); });
        routeButton = new ToggleButton("Связи находок");
        routeButton.setTooltip(new Tooltip("Соединяет ближайшие находки выбранной гаплогруппы в текущем периоде."));
        routeButton.setOnAction(event -> { updateLayers(); refresh(); });
        routeHint = label("", "route-hint");
        routeHint.setWrapText(true);
        routeHint.managedProperty().bind(routeHint.visibleProperty());
        routeHint.setVisible(false);
        showAllRoutes = new Button("Показать все связи");
        showAllRoutes.managedProperty().bind(showAllRoutes.visibleProperty());
        showAllRoutes.setVisible(false);
        showAllRoutes.setOnAction(event -> {
            heatHover.hide();
            routeFocus.clear();
            renderVisibleRoute();
        });
        HBox layers = new HBox(6, heatButton, routeButton, showAllRoutes); layers.getStyleClass().add("layer-controls");
        Button plus = mapImageButton(zoomInImage, "Увеличить", () -> { if (flatMode()) flatMap.zoomBy(1.3); else globe.zoomBy(1.15); });
        Button minus = mapImageButton(zoomOutImage, "Уменьшить", () -> { if (flatMode()) flatMap.zoomBy(1 / 1.3); else globe.zoomBy(1 / 1.15); });
        Button home = mapImageButton(resetMapImage, "Сбросить вид", () -> { if (flatMode()) flatMap.resetView(); else globe.resetView(); });
        HBox tools = new HBox(6, layers, spacer(), inspectorButton, plus, minus, home); tools.setAlignment(Pos.CENTER_LEFT); tools.getStyleClass().add("map-toolbar");
        VBox map = new VBox(0, overlay, tools, routeHint); VBox.setVgrow(overlay, Priority.ALWAYS);
        map.getStyleClass().add("map-shell"); map.setMinWidth(300);
        BorderPane.setMargin(map, new Insets(10, 10, 10, 10)); return map;
    }
    private boolean flatMode() { return mapTabs.getSelectionModel().getSelectedIndex() == 0; }
    private void updateLayers() {
        boolean markerSelected = historyFilter().hasMarker();
        if (!markerSelected) routeButton.setSelected(false);
        routeButton.setDisable(!markerSelected);
        boolean routeMode = routeButton.isSelected();
        boolean heat = heatButton.isSelected() && !routeMode;
        if (!routeMode) routeFocus.clear();
        heatButton.setDisable(routeMode);
        flatMap.setHeatEnabled(heat);
        globe.setHeatEnabled(heat);
        if (!heat) heatHover.hide();
        updateRoute();
    }

    private void selectRoute(SampleRecord row) {
        if (!routeButton.isSelected() || !routeFocus.select(displayedRoute, row)) return;
        if (playing) stopPlayback();
        renderVisibleRoute();
    }

    private void renderVisibleRoute() {
        visibleRoute = routeFocus.apply(displayedRoute);
        flatMap.setRoute(visibleRoute);
        globe.setRoute(visibleRoute);
        updateRoute();
    }

    private void updateRoute() {
        boolean enabled = routeButton.isSelected();
        HaploFilter filter = historyFilter();
        boolean ready = new TrendKey(dataset, filter).equals(displayedRouteKey);
        flatMap.setRouteVisible(enabled && ready);
        globe.setRouteVisible(enabled && ready);
        routeHint.setVisible(enabled);
        showAllRoutes.setVisible(enabled && routeFocus.active());
        if (!enabled) return;
        if (!filter.hasMarker() || filter.lineageType() == null) {
            routeHint.setText("Выберите отцовскую или материнскую линию и одну группу ДНК в фильтрах.");
        } else if (!ready) {
            routeHint.setText("Ищем датированные находки…");
        } else if (visibleRoute.sites().isEmpty()) {
            routeHint.setText(routeFocus.active() ? "В этом периоде выбранная цепочка не видна."
                    : "В выбранном периоде нет находок этой группы ДНК.");
        } else if (visibleRoute.links().isEmpty()) {
            routeHint.setText("Мест в этом периоде: " + visibleRoute.sites().size()
                    + ". В пределах 600 км от этих находок нет других связанных точек.");
        } else {
            long arrows = visibleRoute.links().stream().filter(ObservationRoute.Link::directed).count();
            String scope = routeFocus.active() ? "Выбранная цепочка · мест: " : "Мест: ";
            routeHint.setText(scope + visibleRoute.sites().size() + " · местных связей: "
                    + visibleRoute.links().size() + " · со стрелками: " + arrows
                    + ". Стрелка показывает порядок дат.");
        }
    }

    private HaploFilter historyFilter() {
        return historyFilter(filterAt(0, ""));
    }

    private static HaploFilter historyFilter(HaploFilter filter) {
        return new HaploFilter(filter.marker(), filter.lineageType(), filter.population(),
                0, 200_000, filter.qualityPassOnly(), "", filter.includeDescendants());
    }

    private Node buildInspector() {
        inspectorTitle = label("Находки", "inspector-title");
        GridPane stats = new GridPane(); stats.setHgap(8); stats.setVgap(8);
        statSamples = stat("записей"); statLocations = stat("мест"); statMarkers = stat("групп ДНК"); statSources = stat("источников");
        stats.add((Node) statSamples.getUserData(), 0, 0); stats.add((Node) statLocations.getUserData(), 1, 0);
        stats.add((Node) statMarkers.getUserData(), 0, 1); stats.add((Node) statSources.getUserData(), 1, 1);
        NumberAxis x = new NumberAxis(), y = new NumberAxis();
        x.setForceZeroInRange(false); x.setTickLabelFormatter(new StringConverter<Number>() {
            public String toString(Number n) { return Math.abs(Math.round(n.doubleValue())) + ""; }
            public Number fromString(String s) { return Double.valueOf(s); }
        });
        x.setLabel("Лет назад (от 1950 года)");
        trendChart = new AreaChart<>(x, y); trendChart.setLegendVisible(false); trendChart.setAnimated(false); trendChart.setCreateSymbols(false);
        trendChart.setPrefHeight(180); trendChart.setMinHeight(115);
        trendChart.setHorizontalGridLinesVisible(true); trendChart.setVerticalGridLinesVisible(false);
        trendChart.getStyleClass().add("trend-chart");
        detailText = label("Выберите запись в таблице.", "detail-copy"); detailText.setWrapText(true);
        detailSource = new Hyperlink(); detailSource.setWrapText(true); detailSource.setVisible(false); detailSource.setManaged(false);
        detailSource.setOnAction(e -> { if (!detailSource.getText().isBlank()) getHostServices().showDocument(detailSource.getText()); });
        VBox details = new VBox(12, detailText, detailSource); details.getStyleClass().add("details-card");
        table = new TableView<>(); table.setPlaceholder(label("Нет записей по выбранным фильтрам", "muted-copy"));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        addColumn("Группа ДНК", SampleRecord::marker); addColumn("Место", SampleRecord::placeLabel); addColumn("Дата", SampleRecord::dateLabel);
        table.getSelectionModel().selectedItemProperty().addListener((o, previous, selected) -> selectRecord(selected));
        table.setMinHeight(100);
        ScrollPane detailScroll = new ScrollPane(details);
        detailScroll.setFitToWidth(true);
        VBox graph = new VBox(8, label("Записи по времени", "section-title"), trendChart);
        VBox.setVgrow(trendChart, Priority.ALWAYS);
        graph.setPadding(new Insets(10, 4, 0, 4));
        inspectorTabs = new TabPane(tab("Сведения", detailScroll), tab("Записи", table), tab("График", graph));
        inspectorTabs.getSelectionModel().select(1);
        inspectorTabs.getStyleClass().add("inspector-tabs"); VBox.setVgrow(inspectorTabs, Priority.ALWAYS);
        VBox panel = new VBox(13, inspectorTitle, stats, new Separator(), inspectorTabs);
        panel.getStyleClass().addAll("panel", "inspector"); panel.setPrefWidth(300); panel.setMinWidth(0);
        return panel;
    }
    private Label stat(String caption) {
        Label value = label("—", "stat-value"); VBox card = new VBox(3, value, label(caption, "stat-caption"));
        card.getStyleClass().add("stat-card"); card.setPrefWidth(123); value.setUserData(card); return value;
    }
    private Node buildTimeline() {
        playbackButton = new Button(); setPlaybackGraphic(false); playbackButton.getStyleClass().add("play-button"); playbackButton.setContentDisplay(ContentDisplay.GRAPHIC_ONLY); playbackButton.setTooltip(new Tooltip("Воспроизвести / пауза")); playbackButton.setOnAction(e -> togglePlayback());
        Button back = mapButton("❮", "Предыдущий срез", () -> step(-1)); Button forward = mapButton("❯", "Следующий срез", () -> step(1));
        timeLabel = label("—", "time-label"); timeLabel.setMinWidth(160);
        playbackButton.setDisable(true);
        timeSlider = new Slider(); timeSlider.setDisable(true); timeSlider.setShowTickMarks(true); timeSlider.setShowTickLabels(true); timeSlider.setMinorTickCount(0);
        timeSlider.setBlockIncrement(1); timeSlider.setSnapToTicks(false); timeSlider.setMaxWidth(Double.MAX_VALUE);
        timeSlider.setLabelFormatter(new StringConverter<Double>() {
            public String toString(Double n) {
                if (timeBins.isEmpty()) return "";
                return formatBp(timeBins.get(Math.max(0, Math.min(timeBins.size() - 1, (int) Math.round(n)))));
            }
            public Double fromString(String s) { return 0.0; }
        });
        scrubRender.setOnFinished(event -> refresh());
        timeSlider.valueProperty().addListener((o, a, b) -> {
            if (movingSlider || timeBins.isEmpty()) return;
            if (playing) stopPlayback();
            updateTimeLabels();
            if (scrubRender.getStatus() != Animation.Status.RUNNING) scrubRender.playFromStart();
        });
        timeSlider.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED, event -> {
            if (playing) {
                stopPlayback();
                refresh();
            }
        });
        HBox.setHgrow(timeSlider, Priority.ALWAYS);
        speedChoice = new ComboBox<>(FXCollections.observableArrayList("0.5×", "1×", "2×", "4×")); speedChoice.setValue("1×"); speedChoice.setPrefWidth(80);
        HBox line = new HBox(10, playbackButton, back, forward, timeLabel, timeSlider, label("Скорость", "muted-copy"), speedChoice); line.setAlignment(Pos.CENTER_LEFT);
        Region ramp = new Region(); ramp.getStyleClass().add("heat-ramp"); ramp.setMinSize(180, 7); ramp.setPrefSize(180, 7); ramp.setMaxHeight(7);
        HBox legend = new HBox(10, label("1", "muted-copy"), ramp, label("128+ записей", "muted-copy"));
        legend.setAlignment(Pos.CENTER_LEFT);
        legend.visibleProperty().bind(routeButton.selectedProperty().not());
        Tooltip.install(legend, new Tooltip("Логарифмическая шкала теплового слоя для выбранного периода."));
        statusLabel = label("Подготовка карты…", "status-label");
        VBox panel = new VBox(9, line, legend, statusLabel); panel.getStyleClass().add("timeline-panel"); return panel;
    }
    private void selectRecord(SampleRecord record) {
        updateDetails(record);
        inspectorTitle.setText(record == null ? "Находки" : record.marker());
        if (record != null) inspectorTabs.getSelectionModel().select(0);
    }
    private static Label label(String text, String style) { Label label = new Label(text); label.getStyleClass().add(style); return label; }
    private static Region spacer() { Region region = new Region(); HBox.setHgrow(region, Priority.ALWAYS); return region; }
    private static VBox field(String name, Node input) { return new VBox(7, label(name, "field-label"), input); }
    private static Tab tab(String name, Node content) { Tab tab = new Tab(name, content); tab.setClosable(false); return tab; }
    private static Button mapButton(String text, String hint, Runnable action) {
        Button button = new Button(text); button.setAccessibleText(hint); button.getStyleClass().add("icon-button"); button.setTooltip(new Tooltip(hint)); button.setOnAction(e -> action.run()); return button;
    }
    private Button mapImageButton(Image image, String hint, Runnable action) {
        Button button = new Button();
        button.getStyleClass().add("map-image-button");
        button.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        button.setGraphic(iconView(image, 40));
        button.setAccessibleText(hint);
        button.setTooltip(new Tooltip(hint));
        button.setOnAction(e -> action.run());
        return button;
    }
    private static Image loadImage(String path) {
        var url = HaploEarthApp.class.getResource(path);
        if (url == null) throw new IllegalStateException("Не найден ресурс " + path);
        Image image = new Image(url.toExternalForm());
        if (image.isError()) throw new IllegalStateException("Не удалось загрузить изображение " + path, image.getException());
        return image;
    }
    private static ImageView iconView(Image image, double size) {
        ImageView view = new ImageView(image);
        view.setPreserveRatio(true);
        view.setFitWidth(size);
        view.setFitHeight(size);
        view.setSmooth(true);
        return view;
    }
    private void setPlaybackGraphic(boolean playing) {
        playbackButton.setText("");
        playbackButton.setGraphic(iconView(playing ? pauseImage : playImage, 42));
        playbackButton.setAccessibleText(playing ? "Пауза" : "Воспроизвести");
    }
    private void refreshControls() {
        updatingControls = true;
        String oldMarker = markerChoice.getValue();
        String oldPopulation = populationChoice.getValue();
        List<String> populations = dataset.populations();
        displayedCatalog = null;
        markerCounts.clear();
        totalMarkerCount = 0;
        updateMarkerCountBadge();
        markerChoice.setItems(FXCollections.observableArrayList(ALL_MARKERS));
        popularMarkers.getItems().clear();
        popularMarkers.setDisable(true);
        populationChoice.setItems(FXCollections.observableArrayList(withAll("Все группы", populations)));
        lineageChoice.setItems(FXCollections.observableArrayList("Все линии", "Y-ДНК", "мтДНК"));
        markerChoice.setValue(dataset.markers().contains(oldMarker) ? oldMarker : ALL_MARKERS);
        populationChoice.setValue(populations.contains(oldPopulation) ? oldPopulation : "Все группы");
        lineageChoice.setValue(defaultLineage());
        String version = dataset.version();
        datasetBadge.setText(version.isBlank() ? "AADR" : "AADR · " + version.split("_", 2)[0]);
        datasetBadge.setTooltip(new Tooltip(version.isBlank() ? "Allen Ancient DNA Resource" : version));
        updatingControls = false;
        rebuildTimeBins();
    }

    private String defaultLineage() {
        return dataset.lineageTypes().contains(LineageType.Y_DNA) ? "Y-ДНК" : "Все линии";
    }

    private void rebuildTimeBins() {
        if (timeSlider == null || updatingControls) return;
        stopPlayback();
        timelineLoading = true;
        heatHover.hide();
        if (!new TrendKey(dataset, historyFilter()).equals(displayedRouteKey)) routeFocus.clear();
        updateLayers();
        playbackButton.setDisable(true);
        timeSlider.setDisable(true);
        long revision = ++timelineRevision;
        Dataset requestedDataset = dataset;
        double previousBp = timeBins.isEmpty() ? requestedDataset.newestBp()
                : TimeAxis.interpolate(timeBins, timeSlider.getValue());
        HaploFilter broad = historyFilter();
        if (dataTask == null) statusLabel.setText("Подготовка временной шкалы…");
        renderExecutor.execute(() -> {
            List<Double> dates = analytics.timeline(requestedDataset, broad);
            List<Double> bins = TimeAxis.regular(dates);
            if (bins.isEmpty()) bins = List.of(requestedDataset.newestBp());
            List<Double> preparedBins = bins;
            Platform.runLater(() -> {
                if (revision != timelineRevision || requestedDataset != dataset) return;
                timeBins = preparedBins;
                playbackButton.setDisable(timeBins.size() < 2);
                timeSlider.setDisable(timeBins.size() < 2);
                movingSlider = true;
                timeSlider.setMin(0);
                timeSlider.setMax(Math.max(0, timeBins.size() - 1));
                timeSlider.setMajorTickUnit(Math.max(1, Math.ceil((timeBins.size() - 1) / 4.0)));
                timeSlider.setValue(TimeAxis.positionOf(timeBins, previousBp));
                movingSlider = false;
                timelineLoading = false;
                refresh();
            });
        });
    }

    private void refresh() {
        if (updatingControls || movingSlider || timelineLoading || timeSlider == null || timeBins.isEmpty()) return;
        if (playing) stopPlayback();
        updateTimeLabels();
        requestFrame((int) Math.round(timeSlider.getValue()), false);
    }

    private void updateTimeLabels() {
        double bp = TimeAxis.interpolate(timeBins, timeSlider.getValue());
        double halfSpan = periodChoice.getValue() / 2;
        timeLabel.setText(formatBp(bp));
        periodLabel.setText(formatBp(bp + halfSpan) + " — " + formatBp(Math.max(0, bp - halfSpan)));
    }

    private void requestFrame(int index, boolean playbackFrame) {
        double bp = playbackFrame ? timeBins.get(index) : TimeAxis.interpolate(timeBins, timeSlider.getValue());
        HaploFilter filter = filterAt(bp, searchField.getText());
        if (routeButton.isSelected()) updateRoute();
        RenderKey key = mapKey(bp);
        if (pendingRender != null && pendingRender.key().equals(key)
                && pendingRender.rowFilter().equals(filter) && pendingRender.playbackFrame() == playbackFrame
                && pendingRender.routeMode() == routeButton.isSelected()) return;
        pendingRender = new RenderRequest(key, filter, index, playbackFrame, routeButton.isSelected());
        if (!playbackFrame && dataTask == null) statusLabel.setText("Обновление карты…");
        latestRender.set(pendingRender);
        startRenderWorker();
    }

    private HaploFilter filterAt(double bp, String search) {
        double halfSpan = periodChoice.getValue() / 2;
        return new HaploFilter(markerChoice.getValue(), parseLineage(lineageChoice.getValue()), populationChoice.getValue(),
                Math.max(0, bp - halfSpan), bp + halfSpan, qualityOnly.isSelected(), search);
    }

    private RenderKey mapKey(double bp) {
        return new RenderKey(dataset, filterAt(bp, ""), dataset.size() > 2_000 ? 5 : 10,
                globe.baseTexture());
    }

    private MapResult calculateMap(RenderKey key) throws java.io.IOException {
        MapResult cached = renderCache.get(key);
        if (cached != null) return cached;
        var points = analytics.aggregate(key.dataset(), key.filter(), key.cellDegrees(), true);
        HeatFrame heat = HeatTextureFactory.frame(points, key.cellDegrees(), key.earthTexture());
        MapResult result = new MapResult(points, heat);
        renderCache.put(key, result);
        return result;
    }

    private List<TrendPoint> trendFor(RenderKey key) {
        TrendKey query = new TrendKey(key.dataset(), historyFilter(key.filter()));
        if (!query.equals(trendKey)) {
            cachedTrend = trend(query.dataset(), analytics.filter(query.dataset(), query.filter()));
            trendKey = query;
        }
        return cachedTrend;
    }

    private List<HaploAnalytics.MarkerCount> catalogFor(RenderRequest request) {
        HaploFilter filter = request.key().filter();
        if (request.routeMode() && filter.lineageType() == null) return List.of();
        HaploFilter context = new HaploFilter("", filter.lineageType(), filter.population(),
                filter.fromBp(), filter.toBp(), filter.qualityPassOnly(), "");
        CatalogKey key = new CatalogKey(request.key().dataset(), context);
        if (!key.equals(catalogKey)) {
            cachedCatalog = analytics.availableMarkers(key.dataset(), key.filter());
            catalogKey = key;
        }
        return cachedCatalog;
    }

    private ObservationRoute.Trace routeFor(RenderRequest request) {
        RenderKey key = request.key();
        HaploFilter filter = key.filter();
        if (!request.routeMode() || !filter.hasMarker() || filter.lineageType() == null) return ObservationRoute.Trace.EMPTY;
        return ObservationRoute.trace(analytics.filter(key.dataset(), filter));
    }

    private int markerCount(String marker) {
        if (marker == null) return 0;
        return ALL_MARKERS.equals(marker) ? totalMarkerCount : markerCounts.getOrDefault(marker, 0);
    }

    private void updateMarkerCountBadge() {
        int count = markerCount(markerChoice.getValue());
        markerCountBadge.setText(Integer.toString(count));
        markerCountBadge.setAccessibleText("Количество записей: " + count);
    }

    private void updateCatalog(List<HaploAnalytics.MarkerCount> catalog) {
        if (catalog.equals(displayedCatalog)) return;
        displayedCatalog = catalog;
        markerCounts.clear();
        totalMarkerCount = 0;
        for (HaploAnalytics.MarkerCount entry : catalog) {
            markerCounts.put(entry.marker(), entry.count());
            totalMarkerCount += entry.count();
        }
        String selected = markerChoice.getValue();
        List<String> options = catalog.stream().map(HaploAnalytics.MarkerCount::marker)
                .sorted(String.CASE_INSENSITIVE_ORDER).toList();
        updatingControls = true;
        markerChoice.setItems(FXCollections.observableArrayList(withAll(ALL_MARKERS, options)));
        markerChoice.setValue(selected == null ? ALL_MARKERS : selected);
        updateMarkerCountBadge();
        updatingControls = false;
        popularMarkers.getItems().setAll(catalog.stream().limit(8).map(marker -> {
            MenuItem entry = new MenuItem(marker.marker() + "  ·  " + marker.count());
            entry.setOnAction(event -> markerChoice.setValue(marker.marker()));
            return entry;
        }).toList());
        popularMarkers.setDisable(catalog.isEmpty());
    }

    private void startRenderWorker() {
        if (renderExecutor.isShutdown() || !renderWorkerRunning.compareAndSet(false, true)) return;
        renderExecutor.execute(() -> {
            RenderRequest request;
            while ((request = latestRender.getAndSet(null)) != null) renderOne(request);
            renderWorkerRunning.set(false);
            if (latestRender.get() != null) Platform.runLater(this::startRenderWorker);
        });
    }

    private void renderOne(RenderRequest request) {
        RenderKey key = request.key();
        try {
            List<SampleRecord> rows = analytics.filter(key.dataset(), request.rowFilter());
            RenderResult result = new RenderResult(rows, calculateMap(key), summarize(rows), trendFor(key), catalogFor(request), routeFor(request));
            Platform.runLater(() -> display(result, request));
        } catch (Exception error) {
            Platform.runLater(() -> {
                if (pendingRender == request) {
                    stopPlayback();
                    showFailure(error);
                }
            });
        }
    }

    private void display(RenderResult result, RenderRequest request) {
        if (pendingRender != request) return;
        boolean advance = request.playbackFrame() && playing;
        double start = timeSlider.getValue();
        flatMap.setHeatTexture(heatTransition.flatImage());
        globe.setHeatTexture(heatTransition.globeImage());
        if (advance && request.index() + 1 < timeBins.size()) prepareNextFrame(request.index() + 1);
        heatTransition.show(result.map().heat(), Duration.millis(advance && start != request.index() ? speedMillis() : 140),
                fraction -> {
                    if (advance) moveSlider(start + (request.index() - start) * fraction);
                }, () -> {
                    if (pendingRender != request) return;
                    if (advance) moveSlider(request.index());
                    presentFrame(result, request);
                    if (advance && playing) advancePlayback(request.index() + 1);
                });
    }

    private void prepareNextFrame(int index) {
        RenderKey key = mapKey(timeBins.get(index));
        renderExecutor.execute(() -> {
            if (latestRender.get() != null) return;
            try {
                calculateMap(key);
            } catch (java.io.IOException ignored) {
            }
        });
    }

    private void presentFrame(RenderResult result, RenderRequest request) {
        List<SampleRecord> rows = result.rows();
        updateCatalog(result.catalog());
        heatHover.setFrame(result.map().points(), request.key().cellDegrees(), heatTransition.flatImage());
        if (request.routeMode()) {
            displayedRoute = result.route();
            displayedRouteKey = new TrendKey(request.key().dataset(), historyFilter(request.key().filter()));
            renderVisibleRoute();
        } else {
            displayedRouteKey = null;
        }
        if (result.trend() != displayedTrend) {
            XYChart.Series<Number, Number> series = new XYChart.Series<>();
            for (TrendPoint point : result.trend()) series.getData().add(new XYChart.Data<>(-point.bp(), point.count()));
            trendChart.getData().setAll(List.of(series));
            displayedTrend = result.trend();
        }
        List<SampleRecord> visibleRows = rows.subList(0, Math.min(rows.size(), 5_000));
        if (!table.getItems().equals(visibleRows)) {
            table.setItems(FXCollections.observableArrayList(visibleRows));
        }
        statSamples.setText(Integer.toString(result.stats().records()));
        statLocations.setText(Long.toString(result.stats().mapSites()));
        statMarkers.setText(Long.toString(result.stats().markers()));
        statSources.setText(Long.toString(result.stats().sources()));
        String preview = rows.size() > 5_000 ? " · в таблице показаны первые 5 000" : "";
        if (dataTask == null && dataset.size() > 0) {
            String empty = !request.routeMode() && request.key().filter().hasMarker() && result.map().points().isEmpty()
                    ? " · у выбранного маркера нет находок в этом периоде" : "";
            statusLabel.setText(rows.size() + " записей · " + result.map().points().size() + " ячеек карты" + empty + preview);
        }
    }

    private static RenderStats summarize(List<SampleRecord> rows) {
        long sites = rows.stream().map(r -> Math.round(r.latitude() * 100) + ":" + Math.round(r.longitude() * 100)).distinct().count();
        long markers = rows.stream().map(SampleRecord::marker).distinct().count();
        long sources = rows.stream().map(r -> r.sourceUrl().isBlank() ? r.publicationDoi() : r.sourceUrl()).filter(s -> !s.isBlank()).distinct().count();
        return new RenderStats(rows.size(), sites, markers, sources);
    }

    private void updateDetails(SampleRecord record) {
        if (record == null) {
            detailText.setText("Выберите строку, чтобы посмотреть источник, дату и качество.");
            detailSource.setText(""); detailSource.setVisible(false); detailSource.setManaged(false);
            return;
        }
        detailText.setText("ID образца: " + record.sampleId() + "\n" + record.marker() + " · " + localizedLineage(record.lineageType()) + "\n"
                + (record.placeLabel().isBlank() ? "Место не указано" : record.placeLabel())
                + String.format(Locale.ROOT, "\nКоординаты: %.5f, %.5f", record.latitude(), record.longitude())
                + "\n" + record.dateLabel() + "  " + localizedUncertainty(record) + "\nКачество: "
                + (record.quality().isBlank() ? "не указано" : record.quality()) + "\nВерсия источника: " + record.sourceVersion());
        detailSource.setText(record.sourceUrl().isBlank() ? (record.publicationDoi().isBlank() ? "" : "https://doi.org/" + record.publicationDoi().replaceFirst("(?i)^https?://doi.org/", "")) : record.sourceUrl());
        detailSource.setVisible(!detailSource.getText().isBlank()); detailSource.setManaged(!detailSource.getText().isBlank());
    }

    private void moveSlider(double position) {
        movingSlider = true;
        timeSlider.setValue(position);
        movingSlider = false;
        updateTimeLabels();
    }

    private void stopPlayback() {
        scrubRender.stop();
        playing = false;
        pendingRender = null;
        latestRender.set(null);
        if (heatTransition != null) heatTransition.stop();
        if (playbackButton != null) setPlaybackGraphic(false);
    }

    private void togglePlayback() {
        if (timelineLoading) return;
        if (playing) {
            stopPlayback();
            refresh();
        } else if (timeBins.size() > 1) {
            scrubRender.stop();
            playing = true;
            setPlaybackGraphic(true);
            if (timeSlider.getValue() >= timeBins.size() - 1) {
                moveSlider(0);
                requestFrame(0, true);
            } else {
                advancePlayback((int) Math.floor(timeSlider.getValue()) + 1);
            }
        }
    }

    private void advancePlayback(int next) {
        if (next >= timeBins.size()) {
            playing = false;
            setPlaybackGraphic(false);
        } else {
            requestFrame(next, true);
        }
    }

    private void step(int delta) {
        if (timelineLoading || timeBins.isEmpty()) return;
        stopPlayback();
        int next = Math.max(0, Math.min(timeBins.size() - 1, (int) Math.round(timeSlider.getValue()) + delta));
        moveSlider(next);
        refresh();
    }

    private double speedMillis() {
        return switch (speedChoice.getValue()) {
            case "0.5×" -> 1400;
            case "2×" -> 350;
            case "4×" -> 175;
            default -> 700;
        };
    }

    private void chooseImport(Stage stage) {
        FileChooser chooser = new FileChooser(); chooser.setTitle("Открыть аннотацию AADR");
        chooser.getExtensionFilters().addAll(new FileChooser.ExtensionFilter("Аннотация AADR", "*.anno"));
        File file = chooser.showOpenDialog(stage); if (file != null) importFile(file.toPath());
    }

    private void restoreAadr() {
        String saved = preferences.get("lastAadrAnnotation", "");
        if (saved.isBlank()) {
            syncAadr();
        } else {
            loadData("Открытие сохранённой аннотации AADR…",
                    () -> importer.importFile(Path.of(saved)), true);
        }
    }

    private void importFile(Path path) {
        if (!path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".anno")) {
            showFailure(new IllegalArgumentException("Выберите файл аннотации AADR с расширением .anno."));
            return;
        }
        loadData("Импорт " + path.getFileName() + "…", () -> importer.importFile(path), false);
    }

    private void syncAadr() {
        loadData("Загрузка аннотации AADR из Harvard Dataverse…", () -> {
            AadrSourceClient client = new AadrSourceClient();
            AadrSourceClient.AadrFile file = client.latestAnnotation();
            Path target = Path.of(System.getProperty("user.home"), ".haplo-earth", "data", "aadr",
                    Long.toString(file.id()), file.fileName());
            return importer.importFile(client.download(file, target));
        }, false);
    }

    private void loadData(String message, java.util.concurrent.Callable<ImportResult> operation,
                          boolean restoring) {
        if (dataTask != null) return;
        Task<ImportResult> task = new Task<>() {
            @Override protected ImportResult call() throws Exception { return operation.call(); }
        };
        dataTask = task;
        statusLabel.setText(message);
        task.setOnSucceeded(event -> {
            dataTask = null;
            ImportResult result = task.getValue();
            if (result.source().getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".anno")) {
                preferences.put("lastAadrAnnotation", result.source().toAbsolutePath().toString());
            }
            showImportResult(result, restoring ? "Открыта сохранённая аннотация" : "Импорт завершён", restoring);
        });
        task.setOnFailed(event -> {
            dataTask = null;
            showFailure(new java.io.IOException(task.getException().getMessage()
                    + "\nВыберите загрузку AADR или импортируйте .anno через меню данных.", task.getException()));
        });
        Thread thread = new Thread(task, "haploearth-data");
        thread.setDaemon(true);
        thread.start();
    }

    private void showImportResult(ImportResult result, String prefix, boolean restoring) {
        setDataset(result.dataset(), prefix + ": " + result.rowsImported() + " записей из "
                + result.rowsRead() + " строк; пропущено строк: " + result.rowsSkipped());
        if (!restoring && !result.warnings().isEmpty()) {
            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.setTitle("Импорт завершён с предупреждениями");
            alert.setHeaderText("Прочитано строк: " + result.rowsRead() + " · записей гаплогрупп: "
                    + result.rowsImported() + " · пропущено строк: " + result.rowsSkipped());
            alert.setContentText(String.join("\n", result.warnings()));
            alert.show();
        }
    }

    private void setDataset(Dataset value, String message) {
        stopPlayback();
        table.getSelectionModel().clearSelection();
        selectRecord(null);
        dataset = value;
        heatHover.setFrame(List.of(), 0, null);
        displayedRouteKey = null;
        displayedRoute = ObservationRoute.Trace.EMPTY;
        routeFocus.clear();
        renderVisibleRoute();
        refreshControls();
        statusLabel.setText(message);
    }
    private void showFailure(Throwable error) {
        String message = error == null || error.getMessage() == null ? "Неизвестная ошибка" : error.getMessage();
        statusLabel.setText("Ошибка: " + message);
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("Не удалось выполнить действие");
        alert.setHeaderText("Действие не выполнено");
        alert.setContentText(message);
        alert.show();
    }

    private void addColumn(String name, java.util.function.Function<SampleRecord, String> formatter) {
        TableColumn<SampleRecord, String> column = new TableColumn<>(name); column.setCellValueFactory(data -> new ReadOnlyStringWrapper(formatter.apply(data.getValue()))); table.getColumns().add(column);
    }

    private LineageType parseLineage(String value) { if ("Y-ДНК".equals(value) || "Y-DNA".equals(value)) return LineageType.Y_DNA; if ("мтДНК".equals(value) || "mtDNA".equals(value)) return LineageType.MT_DNA; return null; }
    private static List<String> withAll(String all, List<String> values) { var result = new java.util.ArrayList<String>(); result.add(all); result.addAll(values); return result; }
    private static String formatBp(double bp) { long year = Math.round(1950 - bp); return year <= 0 ? (1 - year) + " до н.э." : year + " н.э."; }

    private static String localizedUncertainty(SampleRecord record) {
        if (Double.isNaN(record.dateSdBp())) return "погрешность не указана";
        long years = Math.round(record.dateSdBp());
        long lastTwo = years % 100;
        String unit = lastTwo >= 11 && lastTwo <= 14 ? "лет" : switch ((int) (years % 10)) {
            case 1 -> "год";
            case 2, 3, 4 -> "года";
            default -> "лет";
        };
        return "±" + years + " " + unit;
    }

    private static String localizedLineage(LineageType type) {
        return switch (type) { case Y_DNA -> "Y-ДНК"; case MT_DNA -> "мтДНК"; case OTHER -> "Другое"; };
    }

    private record TrendPoint(double bp, int count) { }
    private List<TrendPoint> trend(Dataset source, List<SampleRecord> rows) {
        if (rows.isEmpty()) return List.of();
        double newest = source.newestBp();
        double width = Math.max(1, (source.oldestBp() - newest) / 16);
        int[] counts = new int[16];
        for (SampleRecord record : rows) {
            int bin = Math.min(counts.length - 1, (int) ((record.dateBp() - newest) / width));
            counts[bin]++;
        }
        var result = new java.util.ArrayList<TrendPoint>(counts.length);
        for (int i = counts.length - 1; i >= 0; i--) {
            result.add(new TrendPoint(newest + (i + .5) * width, counts[i]));
        }
        return List.copyOf(result);
    }
    private record RenderKey(Dataset dataset, HaploFilter filter, int cellDegrees, BufferedImage earthTexture) { }
    private record CatalogKey(Dataset dataset, HaploFilter filter) { }
    private record TrendKey(Dataset dataset, HaploFilter filter) { }
    private record MapResult(List<HeatPoint> points, HeatFrame heat) { }
    private record RenderStats(int records, long mapSites, long markers, long sources) { }
    private record RenderResult(List<SampleRecord> rows, MapResult map, RenderStats stats, List<TrendPoint> trend,
                                List<HaploAnalytics.MarkerCount> catalog, ObservationRoute.Trace route) { }
    private record RenderRequest(RenderKey key, HaploFilter rowFilter, int index, boolean playbackFrame, boolean routeMode) { }

    public static void main(String[] args) { launch(args); }
}
