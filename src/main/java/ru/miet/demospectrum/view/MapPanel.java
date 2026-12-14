package ru.miet.demospectrum.view;

import ru.miet.demospectrum.model.City;
import ru.miet.demospectrum.service.ErrMsgLog;
import ru.miet.demospectrum.service.MapDataService;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MapPanel extends JPanel {

    private JTable cityTable;
    private DefaultTableModel tableModel;
    private JLabel infoLabel;
    private JTextField citySearchField;
    private JComboBox<String> regionComboBox;
    private Map<String, Integer> regionMap = new java.util.HashMap<>();
    private int currentRegionId = -1;
    private MapDataService dataService = new MapDataService();

    private int currentYear = 1900;
    private double currentThreshold = 10.0;

    private JSlider yearSlider;
    private JSlider thresholdSlider;
    private JLabel yearLabel;
    private JLabel thresholdLabel;
    private JPanel controlPanel;

    // MainWindow получает уведомление, когда карта переходит в полноразмерный режим.
    private java.util.function.Consumer<Boolean> mapModeListener;

    // Внутренние экраны MapPanel: таблица, карта и график.
    private static final String TABLE_VIEW = "TABLE";
    private static final String MAP_VIEW = "MAP";
    private static final String CHART_VIEW = "CHART";

    private final CardLayout viewCardLayout = new CardLayout();
    private final JPanel viewCards = new JPanel(viewCardLayout);

    private javafx.embed.swing.JFXPanel mapFxPanel;
    private javafx.scene.web.WebEngine mapWebEngine;
    private volatile int mapLoadGeneration = 0;
    private final ExecutorService mapDataExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "map-data-loader");
        thread.setDaemon(true);
        return thread;
    });
    private boolean updatingYearFromMap = false;
    private PopulationChartPanel populationChartPanel;

    private String currentView = TABLE_VIEW;
    private String chartReturnView = TABLE_VIEW;

    public class MapBridge {
        public void openChart(String cityName) {
            SwingUtilities.invokeLater(() -> showChartForCity(cityName));
        }

        public void setYearFromMap(String year) {
            try {
                int y = Integer.parseInt(year);
                currentYear = y;
                SwingUtilities.invokeLater(() -> {
                    updatingYearFromMap = true;
                    try {
                        yearSlider.setValue(y);
                        yearLabel.setText("Год: " + y);
                    } finally {
                        updatingYearFromMap = false;
                    }
                });
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    private final MapBridge mapBridge = new MapBridge();

    public MapPanel() {
        setLayout(new BorderLayout());
        initUI();
    }

    private void initUI() {
        controlPanel = new JPanel();
        controlPanel.setLayout(new BoxLayout(controlPanel, BoxLayout.Y_AXIS));
        controlPanel.setBorder(BorderFactory.createTitledBorder("Фильтры"));

        JPanel searchPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        searchPanel.add(new JLabel("Поиск города:"));
        citySearchField = new JTextField(20);
        JButton searchButton = new JButton("Найти");
        searchButton.addActionListener(e -> searchCity());
        citySearchField.addActionListener(e -> searchCity());
        searchPanel.add(citySearchField);
        searchPanel.add(searchButton);
        controlPanel.add(searchPanel);

        JPanel regionPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        regionPanel.add(new JLabel("Регион:"));
        regionComboBox = new JComboBox<>();
        regionComboBox.addItem("Все регионы");
        regionMap.put("Все регионы", -1);
        try {
            ru.miet.demospectrum.dao.RegionDAO regionDAO = new ru.miet.demospectrum.dao.RegionDAO();
            for (ru.miet.demospectrum.model.Region region : regionDAO.getAll()) {
                regionComboBox.addItem(region.getName());
                regionMap.put(region.getName(), region.getId());
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        regionComboBox.addActionListener(e -> {
            String selected = (String) regionComboBox.getSelectedItem();
            currentRegionId = regionMap.getOrDefault(selected, -1);
            refreshTable();
        });
        regionPanel.add(regionComboBox);
        controlPanel.add(regionPanel);

        JPanel yearPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        yearLabel = new JLabel("Год: " + currentYear);
        yearSlider = new JSlider(1900, 2026, currentYear);
        yearSlider.setMajorTickSpacing(25);
        yearSlider.setPaintTicks(true);
        yearSlider.setPreferredSize(new Dimension(400, 50));
        yearSlider.addChangeListener(e -> {
            currentYear = yearSlider.getValue();
            yearLabel.setText("Год: " + currentYear);
            if (!updatingYearFromMap) refreshTable();
        });
        yearPanel.add(yearLabel);
        yearPanel.add(yearSlider);
        controlPanel.add(yearPanel);

        JPanel thresholdPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        thresholdLabel = new JLabel("Порог аномалии: " + (int)currentThreshold + "%");
        thresholdSlider = new JSlider(5, 50, (int)currentThreshold);
        thresholdSlider.setMajorTickSpacing(5);
        thresholdSlider.setPaintTicks(true);
        thresholdSlider.setPreferredSize(new Dimension(400, 50));
        thresholdSlider.addChangeListener(e -> {
            currentThreshold = thresholdSlider.getValue();
            thresholdLabel.setText("Порог аномалии: " + (int)currentThreshold + "%");
            refreshTable();
        });
        thresholdPanel.add(thresholdLabel);
        thresholdPanel.add(thresholdSlider);
        controlPanel.add(thresholdPanel);

        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JButton openMapButton = new JButton("Показать карту");
        openMapButton.addActionListener(e -> openMapInBrowser());
        buttonPanel.add(openMapButton);
        controlPanel.add(buttonPanel);

        add(controlPanel, BorderLayout.NORTH);

        String[] columns = {"Город", "Широта", "Долгота", "Изменение (%)"};
        tableModel = new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        };
        cityTable = new JTable(tableModel);
        cityTable.addMouseListener(new java.awt.event.MouseAdapter() {
            public void mouseClicked(java.awt.event.MouseEvent evt) {
                if (evt.getClickCount() == 2) {
                    int row = cityTable.getSelectedRow();
                    if (row != -1) {
                        String cityName = (String) tableModel.getValueAt(row, 0);
                        showChartForCity(cityName);
                    }
                }
            }
        });
        // Экран таблицы городов.
        JPanel tableView = new JPanel(new BorderLayout());
        tableView.add(new JScrollPane(cityTable), BorderLayout.CENTER);

        infoLabel = new JLabel("Загрузка данных...");
        infoLabel.setBorder(BorderFactory.createEmptyBorder(5, 5, 5, 5));
        tableView.add(infoLabel, BorderLayout.SOUTH);

        // Остальные экраны создаются один раз и переключаются внутри MapPanel.
        JPanel mapView = createMapView();
        JPanel chartView = createChartView();

        viewCards.add(tableView, TABLE_VIEW);
        viewCards.add(mapView, MAP_VIEW);
        viewCards.add(chartView, CHART_VIEW);

        add(viewCards, BorderLayout.CENTER);
        refreshTable();
    }

    /** Создаёт внутреннюю панель карты. */
    private JPanel createMapView() {
        JPanel panel = new JPanel(new BorderLayout());

        JButton backButton = new JButton("← Назад к таблице");
        backButton.addActionListener(e -> showView(TABLE_VIEW));

        JPanel topPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        topPanel.add(backButton);
        panel.add(topPanel, BorderLayout.NORTH);

        // JavaFX WebView будет размещён в этом JFXPanel.
        mapFxPanel = new javafx.embed.swing.JFXPanel();
        panel.add(mapFxPanel, BorderLayout.CENTER);

        return panel;
    }

    /** Создаёт внутреннюю панель графика населения. */
    private JPanel createChartView() {
        JPanel panel = new JPanel(new BorderLayout());

        JButton backButton = new JButton("← Назад");
        backButton.addActionListener(e -> showView(chartReturnView));

        JPanel topPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        topPanel.add(backButton);
        panel.add(topPanel, BorderLayout.NORTH);

        populationChartPanel = new PopulationChartPanel();
        panel.add(populationChartPanel, BorderLayout.CENTER);

        return panel;
    }

    /** Устанавливает обработчик включения/выключения полноразмерной карты. */
    public void setMapModeListener(java.util.function.Consumer<Boolean> listener) {
        this.mapModeListener = listener;
    }

    /** Переключает экран внутри MapPanel без создания нового окна. */
    private void showView(String view) {
        String previousView = currentView;
        currentView = view;

        // В режиме карты скрываем фильтры, чтобы WebView занял всю область MapPanel.
        boolean mapMode = MAP_VIEW.equals(view);
        if (controlPanel != null) {
            controlPanel.setVisible(!mapMode);
        }

        viewCardLayout.show(viewCards, view);
        if (TABLE_VIEW.equals(view) && !TABLE_VIEW.equals(previousView)) {
            // Таблица обновляется при возврате с карты/графика, а не на каждом кадре анимации.
            refreshTable();
        }

        if (mapModeListener != null) {
            mapModeListener.accept(mapMode);
        }

        revalidate();
        repaint();
    }

    private void searchCity() {
        String query = citySearchField.getText().trim();
        if (query.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Введите название города.", "Поиск", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String normalizedQuery = query.toLowerCase(java.util.Locale.ROOT);
        for (int row = 0; row < tableModel.getRowCount(); row++) {
            String cityName = String.valueOf(tableModel.getValueAt(row, 0));
            if (cityName.toLowerCase(java.util.Locale.ROOT).contains(normalizedQuery)) {
                cityTable.setRowSelectionInterval(row, row);
                cityTable.scrollRectToVisible(cityTable.getCellRect(row, 0, true));
                openMapInBrowser(cityName);
                return;
            }
        }
        JOptionPane.showMessageDialog(this, "Город «" + query + "» не найден.", "Поиск", JOptionPane.INFORMATION_MESSAGE);
    }

    private void refreshTable() {
        ErrMsgLog logger = new ErrMsgLog();
        try {
            List<City> cities = dataService.loadCitiesFiltered(currentYear, currentThreshold, currentRegionId);
            tableModel.setRowCount(0);
            for (City city : cities) {
                double change = city.getChangePercent();
                tableModel.addRow(new Object[]{
                        city.getName(), city.getLatitude(), city.getLongitude(), String.format("%.2f", change)
                });
            }
            infoLabel.setText("Год: " + currentYear + " | Порог: " + currentThreshold + "% | Найдено городов: " + cities.size());
        } catch (Exception e) {
            logger.addErrWithLog(e);
            infoLabel.setText("Ошибка загрузки: " + e.getMessage());
        }
    }

    private void openMapInBrowser() {
        openMapInBrowser(null);
    }

    private void openMapInBrowser(String focusCity) {
        final int generation = ++mapLoadGeneration;
        pendingFocusCity = focusCity;
        try {
            int port = ru.miet.demospectrum.service.TileProxyServer.start();
            final int requestedYear = currentYear;
            final double requestedThreshold = currentThreshold;
            final int requestedRegion = currentRegionId;

            // Не загружаем сразу 127 лет. HTML карты создаётся практически сразу,
            // а данные поступают постепенно в фоновом потоке.
            double[] regionCenter = dataService.getRegionCenter(requestedRegion);
            final double centerLat = regionCenter[0];
            final double centerLon = regionCenter[1];
            final int zoomLevel = (requestedRegion == -1) ? 3 : 6;

            String html = generateHtml(new LinkedHashMap<>(), port, focusCity,
                    centerLat, centerLon, zoomLevel);
            showView(MAP_VIEW);

            javafx.application.Platform.runLater(() -> {
                if (generation != mapLoadGeneration) return;
                javafx.scene.web.WebView webView = new javafx.scene.web.WebView();
                mapWebEngine = webView.getEngine();
                javafx.scene.web.WebEngine engine = mapWebEngine;

                webView.widthProperty().addListener((obs, oldVal, newVal) -> {
                    if (engine.getDocument() != null) engine.executeScript("if (window.map) map.invalidateSize(true);");
                });
                webView.heightProperty().addListener((obs, oldVal, newVal) -> {
                    if (engine.getDocument() != null) engine.executeScript("if (window.map) map.invalidateSize(true);");
                });

                engine.getLoadWorker().stateProperty().addListener((obs, oldState, newState) -> {
                    if (newState == javafx.concurrent.Worker.State.SUCCEEDED && generation == mapLoadGeneration) {
                        netscape.javascript.JSObject window =
                                (netscape.javascript.JSObject) engine.executeScript("window");
                        window.setMember("javaApp", mapBridge);
                        engine.executeScript("map.invalidateSize(true);");
                        loadMapYearsInBackground(generation, requestedYear, requestedThreshold, requestedRegion);
                    }
                });
                engine.loadContent(html);
                mapFxPanel.setScene(new javafx.scene.Scene(webView));
            });
        } catch (Exception e) {
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this,
                    "Ошибка карты: " + e.getMessage()));
        }
    }

    /** Последовательно загружает годы в фоне и добавляет их в уже открытую карту. */
    private void loadMapYearsInBackground(int generation, int firstYear,
                                          double threshold, int regionId) {
        mapDataExecutor.submit(() -> {
            for (int offset = 0; offset <= 2026 - 1900; offset++) {
                if (generation != mapLoadGeneration) return;
                int year = (firstYear + offset - 1900) % 127 + 1900;
                try {
                    List<City> cities = dataService.loadCitiesFiltered(year, threshold, regionId);
                    String jsArray = citiesToJsArray(cities);
                    javafx.application.Platform.runLater(() -> {
                        if (generation != mapLoadGeneration || mapWebEngine == null) return;
                        try {
                            mapWebEngine.executeScript("addCitiesForYear(" + year + ", " + jsArray + ");");
                            if (year == currentYear && focusCityNeedsCenter()) {
                                // Для поиска города центрируем карту после получения координат.
                                if (cities != null) {
                                    for (City city : cities) {
                                        if (city.getName().equalsIgnoreCase(pendingFocusCity)) {
                                            mapWebEngine.executeScript(String.format(java.util.Locale.US,
                                                    "map.setView([%.6f, %.6f], 10);",
                                                    city.getLatitude(), city.getLongitude()));
                                            pendingFocusCity = null;
                                            break;
                                        }
                                    }
                                }
                            }
                        } catch (Exception ex) {
                            ex.printStackTrace();
                        }
                    });
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            }
        });
    }

    private volatile String pendingFocusCity;

    private boolean focusCityNeedsCenter() {
        return pendingFocusCity != null && !pendingFocusCity.isEmpty();
    }

    /** Безопасная сериализация данных города в JavaScript-массив. */
    private String citiesToJsArray(List<City> cities) {
        if (cities == null || cities.isEmpty()) return "[]";
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < cities.size(); i++) {
            City city = cities.get(i);
            if (i > 0) json.append(',');
            json.append("{name:").append(toJsString(city.getName()))
                    .append(",lat:").append(String.format(java.util.Locale.US, "%.6f", city.getLatitude()))
                    .append(",lon:").append(String.format(java.util.Locale.US, "%.6f", city.getLongitude()))
                    .append(",change:").append(String.format(java.util.Locale.US, "%.2f", city.getChangePercent()))
                    .append('}');
        }
        return json.append(']').toString();
    }

    private String toJsString(String value) {
        if (value == null) return "''";
        StringBuilder out = new StringBuilder("'");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\': out.append("\\\\"); break;
                case '\'': out.append("\\'"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '<': out.append("\\x3C"); break;
                default: out.append(c);
            }
        }
        return out.append('\'').toString();
    }

    private String generateHtml(Map<Integer, List<City>> citiesByYear, int port, String focusCity, double centerLat, double centerLon, int zoomLevel) {
        StringBuilder html = new StringBuilder();
        html.append("<!DOCTYPE html><html><head><meta charset='utf-8'/>");
        html.append("<title>Демоспектр — Карта</title>");
        html.append("<link rel='stylesheet' href='https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.css'/>");
        html.append("<script>window.L_DISABLE_3D = true;</script>");
        html.append("<script src='https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.js'></script>");
        // Плагин для стрелок
        html.append("<script src='https://unpkg.com/leaflet-polylinedecorator@1.6.0/dist/leaflet.polylineDecorator.js'></script>");

        html.append("<style>");
        html.append("  * { box-sizing: border-box; }");
        html.append("  html, body, #map { margin: 0; padding: 0; width: 100%; height: 100%; overflow: hidden; background: #e5e3df; font-family: sans-serif; }");
        html.append("  .chart-btn { margin-top: 6px; padding: 4px 10px; background: #2b7de9; color: white; border: none; border-radius: 4px; cursor: pointer; font-size: 12px; }");
        html.append("  .chart-btn:hover { background: #1b66c9; }");
        html.append("  .legend { background: rgba(255, 255, 255, 0.92); padding: 10px 12px; border-radius: 6px; box-shadow: 0 1px 5px rgba(0,0,0,0.3); line-height: 20px; font-size: 12px; color: #333; }");
        html.append("  .legend i { width: 12px; height: 12px; float: left; margin-right: 8px; margin-top: 4px; border-radius: 50%; border: 1px solid #fff; box-shadow: 0 0 2px rgba(0,0,0,0.4); }");
        html.append("  .controls-bar { position: absolute; top: 10px; right: 15px; z-index: 1000; display: flex; align-items: center; gap: 10px; background: rgba(255,255,255,0.92); padding: 8px 14px; border-radius: 6px; box-shadow: 0 2px 6px rgba(0,0,0,0.3); }");
        html.append("  .play-btn { padding: 6px 14px; background: #2b7de9; color: white; border: none; border-radius: 4px; font-weight: bold; cursor: pointer; }");
        html.append("  .play-btn:hover { background: #1b66c9; }");
        html.append("  .year-display { font-weight: bold; font-size: 16px; color: #222; min-width: 45px; text-align: center; }");
        html.append("  #timeline { width: 180px; cursor: pointer; }");
        html.append("</style>");

        html.append("</head><body><div id='map'></div>");
        html.append("<div class='controls-bar'>");
        html.append("  <button id='play-btn' class='play-btn' onclick='toggleAnimation()'>▶ Play</button>");
        html.append("  <input id='timeline' type='range' min='1900' max='2026' value='").append(currentYear).append("' oninput='onSliderChange(this.value)'>");
        html.append("  <div id='year-display' class='year-display'>").append(currentYear).append("</div>");
        html.append("  <button id='migration-btn' class='play-btn' style='background: #8e44ad;' onclick='toggleMigration()'>Потоки</button>");
        html.append("</div>");
        html.append("<script>");

        html.append("var map = L.map('map', { zoomAnimation: false, fadeAnimation: false, markerZoomAnimation: false });");
        html.append("map.setView([").append(String.format(java.util.Locale.US, "%.6f, %.6f", centerLat, centerLon)).append("], ").append(zoomLevel).append(");");

        html.append("var currentYear = ").append(currentYear).append(";");
        html.append("var isPlaying = false;");
        html.append("var playInterval = null;");
        html.append("var markersLayer = L.layerGroup().addTo(map);");
        html.append("var regionsLayer = null;");
        html.append("var migrationLayer = L.layerGroup().addTo(map);");
        html.append("var migrationVisible = true;");

        // Данные о городах по годам
        html.append("var citiesByYear = {");
        int yearIdx = 0;
        for (Map.Entry<Integer, List<City>> entry : citiesByYear.entrySet()) {
            if (yearIdx > 0) html.append(",");
            html.append("\"").append(entry.getKey()).append("\":[");
            List<City> list = entry.getValue();
            for (int i = 0; i < list.size(); i++) {
                City city = list.get(i);
                if (i > 0) html.append(",");
                html.append(String.format(java.util.Locale.US, "{name:'%s', lat:%.6f, lon:%.6f, change:%.2f}",
                        city.getName().replace("'", "\\'").replace("\"", "&quot;"),
                        city.getLatitude(), city.getLongitude(), city.getChangePercent()));
            }
            html.append("]");
            yearIdx++;
        }
        html.append("};");
        html.append("function addCitiesForYear(year, cities) {");
        html.append("  citiesByYear[year] = cities || [];");
        html.append("  if (parseInt(year, 10) === currentYear) updateMapForYear(currentYear);");
        html.append("}");

        double midLevel = currentThreshold * 1.5;
        double highLevel = currentThreshold * 2.5;

        html.append("function getColor(absChange) {");
        html.append("  if (absChange < ").append(String.format(java.util.Locale.US, "%.2f", currentThreshold * 1.2)).append(") return '#a8dadc';");
        html.append("  if (absChange >= ").append(String.format(java.util.Locale.US, "%.2f", highLevel)).append(") return '#e63946';");
        html.append("  if (absChange >= ").append(String.format(java.util.Locale.US, "%.2f", midLevel)).append(") return '#f4a261';");
        html.append("  return '#2a9d8f';");
        html.append("}");

        // Отрисовка динамических стрелок миграции
        html.append("function drawMigration() {");
        html.append("  migrationLayer.clearLayers();");
        html.append("  if (!migrationVisible) return;");
        html.append("  var activeCities = citiesByYear[currentYear] || [];");
        html.append("  if (activeCities.length < 2) return;");

        // Сортируем города: от самого сильного падения до самого сильного роста
        html.append("  var sorted = [...activeCities].sort((a, b) => a.change - b.change);");

        // Берем топ-5 доноров и топ-5 реципиентов
        html.append("  var donors = sorted.slice(0, 5).filter(c => c.change < -5.0);");
        html.append("  var recipients = sorted.slice(-5).filter(c => c.change > 5.0);");

        html.append("  donors.forEach(function(d) {");
        html.append("    recipients.forEach(function(r) {");
        html.append("      var volume = (Math.abs(d.change) + r.change) / 2.0;");
        html.append("      if (volume < 5.0) return;");
        html.append("      var weight = Math.max(1, Math.min(8, volume / 5.0));");

        // Рисуем линию
        html.append("      var line = L.polyline([[d.lat, d.lon], [r.lat, r.lon]], {");
        html.append("        color: '#8e44ad', weight: weight, opacity: 0.7");
        html.append("      }).addTo(migrationLayer);");

        // Добавляем стрелку на конце
        html.append("      if (typeof L.Symbol !== 'undefined') {");
        html.append("        L.polylineDecorator(line, {");
        html.append("          patterns: [{ offset: '100%', repeat: 0, symbol: L.Symbol.arrowHead({ pixelSize: 10 + weight, polygon: false, pathOptions: { stroke: true, color: '#8e44ad', weight: 2 } }) }]");
        html.append("        }).addTo(migrationLayer);");
        html.append("      }");

        html.append("    });");
        html.append("  });");
        html.append("}");

        html.append("function toggleMigration() {");
        html.append("  var btn = document.getElementById('migration-btn');");
        html.append("  if (migrationVisible) {");
        html.append("    migrationVisible = false;");
        html.append("    migrationLayer.clearLayers();");
        html.append("    btn.innerText = 'Потоки (выкл)';");
        html.append("  } else {");
        html.append("    migrationVisible = true;");
        html.append("    drawMigration();");
        html.append("    btn.innerText = 'Потоки';");
        html.append("  }");
        html.append("}");

        // Обновление карты
        html.append("function updateMapForYear(year) {");
        html.append("  currentYear = parseInt(year, 10);");
        html.append("  if (window.javaApp && window.javaApp.setYearFromMap) {");
        html.append("      window.javaApp.setYearFromMap(currentYear.toString());");
        html.append("  }");
        html.append("  document.getElementById('year-display').innerText = currentYear;");
        html.append("  document.getElementById('timeline').value = currentYear;");
        html.append("  var activeCities = citiesByYear[currentYear] || [];");

        html.append("  markersLayer.clearLayers();");
        html.append("  activeCities.forEach(function(c) {");
        html.append("    var col = getColor(Math.abs(c.change));");
        html.append("    var radius = Math.max(4, Math.min(20, Math.sqrt(Math.abs(c.change)) * 2.5));");
        html.append("    var safeName = String(c.name).replace(/[&<>\"']/g, function(ch) { return {'&':'&amp;','<':'&lt;','>':'&gt;','\"':'&quot;',\"'\":'&#39;'}[ch]; });");
        html.append("    var encodedName = encodeURIComponent(c.name);");
        html.append("    var popup = '<b>' + safeName + '</b><br>Год: ' + currentYear + '<br>Аномалия: <b style=\"color:' + col + ';\">' + c.change + '%</b><br>' +");
        html.append("      '<button class=\"chart-btn\" onclick=\"javaApp.openChart(decodeURIComponent(\\'' + encodedName + '\\'))\">Открыть график</button>';");
        html.append("    L.circleMarker([c.lat, c.lon], { radius: radius, fillColor: col, color: '#fff', weight: 1.5, fillOpacity: 1 })");
        html.append("      .bindPopup(popup).addTo(markersLayer);");
        html.append("  });");

        html.append("  if (regionsLayer) {");
        html.append("    regionsLayer.setStyle(function(feature) {");
        html.append("      var matched = activeCities.filter(function(c) { return isCityInFeature(c, feature); });");
        html.append("      if (matched.length === 0) {");
        html.append("        return { color: '#555555', weight: 1, fillColor: '#cbd5e1', fillOpacity: 0.15 };");
        html.append("      }");
        html.append("      var maxAnomaly = Math.max.apply(null, matched.map(function(c) { return Math.abs(c.change); }));");
        html.append("      return { color: '#333333', weight: 1.5, fillColor: getColor(maxAnomaly), fillOpacity: 0.45 };");
        html.append("    });");
        html.append("  }");

        // Пересчет миграции
        html.append("  drawMigration();");
        html.append("}");

        html.append("function onSliderChange(val) {");
        html.append("  if (isPlaying) { toggleAnimation(); }");
        html.append("  updateMapForYear(val);");
        html.append("}");

        html.append("function toggleAnimation() {");
        html.append("  var btn = document.getElementById('play-btn');");
        html.append("  if (isPlaying) {");
        html.append("    clearInterval(playInterval);");
        html.append("    isPlaying = false;");
        html.append("    btn.innerText = '▶ Play';");
        html.append("  } else {");
        html.append("    isPlaying = true;");
        html.append("    btn.innerText = '⏸ Pause';");
        html.append("    playInterval = setInterval(function() {");
        html.append("      var nextYear = currentYear + 1;");
        html.append("      if (nextYear > 2026) { nextYear = 1900; }");
        html.append("      updateMapForYear(nextYear);");
        html.append("    }, 400);");
        html.append("  }");
        html.append("}");

        // Первичная отрисовка
        html.append("updateMapForYear(currentYear);");

        // Загрузка регионов
        html.append("fetch('http://127.0.0.1:").append(port).append("/regions.json')");
        html.append("  .then(function(r) { return r.json(); })");
        html.append("  .then(function(regionsData) {");
        html.append("    regionsLayer = L.geoJSON(regionsData, { interactive: false }).addTo(map).bringToBack();");
        html.append("    updateMapForYear(currentYear);");
        html.append("  })");
        html.append("  .catch(function(err) { console.error('Ошибка GeoJSON:', err); });");

        // Слой тайлов
        html.append("L.tileLayer('http://127.0.0.1:").append(port).append("/tiles/{z}/{x}/{y}.png', {");
        html.append("  maxZoom: 18, attribution: '© OpenStreetMap contributors'");
        html.append("}).addTo(map);");

        // Легенда
        html.append("var legend = L.control({position: 'bottomleft'});");
        html.append("legend.onAdd = function(map) {");
        html.append("  var div = L.DomUtil.create('div', 'legend');");
        html.append(String.format(java.util.Locale.US,
                "  div.innerHTML = '<b>Уровень аномалии</b><br>' +"
                        + "'<i style=\"background:#a8dadc\"></i> Около порога<br>' +"
                        + "'<i style=\"background:#2a9d8f\"></i> Мало (%.1f%% – %.1f%%)<br>' +"
                        + "'<i style=\"background:#f4a261\"></i> Средне (%.1f%% – %.1f%%)<br>' +"
                        + "'<i style=\"background:#e63946\"></i> Много (> %.1f%%)<br>' +"
                        + "'<span style=\"font-size:10px; color:#666;\">Размер кружка = площадь аномалии</span><br>' +"
                        + "'<span style=\"font-size:10px; color:#8e44ad;\">Фиолетовые стрелки = потоки миграции</span>';",
                currentThreshold, midLevel, midLevel, highLevel, highLevel));
        html.append("  return div;");
        html.append("};");
        html.append("legend.addTo(map);");

        // Геометрические функции
        html.append("function isPointInRing(pt, ring) {");
        html.append("  if (!ring || ring.length < 3) return false;");
        html.append("  var x = pt[0], y = pt[1], inside = false;");
        html.append("  for (var i = 0, j = ring.length - 1; i < ring.length; j = i++) {");
        html.append("    var xi = ring[i][0], yi = ring[i][1];");
        html.append("    var xj = ring[j][0], yj = ring[j][1];");
        html.append("    var intersect = ((yi > y) !== (yj > y)) && (x < (xj - xi) * (y - yi) / (yj - yi) + xi);");
        html.append("    if (intersect) inside = !inside;");
        html.append("  }");
        html.append("  return inside;");
        html.append("}");

        html.append("function isCityInFeature(city, feature) {");
        html.append("  var geom = feature.geometry;");
        html.append("  if (!geom || !geom.coordinates) return false;");
        html.append("  var pt = [city.lon, city.lat];");
        html.append("  if (geom.type === 'Polygon') return isPointInRing(pt, geom.coordinates[0]);");
        html.append("  if (geom.type === 'MultiPolygon') {");
        html.append("    for (var i = 0; i < geom.coordinates.length; i++) {");
        html.append("      if (isPointInRing(pt, geom.coordinates[i][0])) return true;");
        html.append("    }");
        html.append("  }");
        html.append("  return false;");
        html.append("}");

        html.append("</script></body></html>");
        return html.toString();
    }

    private void showChartForCity(String cityName) {
        try {
            int cityId = -1;
            List<City> cities = dataService.loadAllCitiesForChart();
            for (City c : cities) {
                if (c.getName().equals(cityName)) {
                    cityId = c.getId();
                    break;
                }
            }
            if (cityId == -1) {
                JOptionPane.showMessageDialog(this, "Город не найден!");
                return;
            }

            ru.miet.demospectrum.dao.PopulationDAO pDao = new ru.miet.demospectrum.dao.PopulationDAO();
            List<ru.miet.demospectrum.model.PopulationRecord> records = pDao.getByCityId(cityId);

            // Запоминаем экран, с которого был открыт график.
            chartReturnView = currentView;

            // Используем встроенную панель графика.
            populationChartPanel.setData(cityName, records);
            showView(CHART_VIEW);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Ошибка при построении графика: " + ex.getMessage());
        }
    }
}