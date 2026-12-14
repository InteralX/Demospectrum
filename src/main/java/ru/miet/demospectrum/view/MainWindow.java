package ru.miet.demospectrum.view;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import javax.swing.BorderFactory;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import ru.miet.demospectrum.config.Preloader;
import ru.miet.demospectrum.service.ErrMsgLog;
import ru.miet.demospectrum.service.FileExportService;
import ru.miet.demospectrum.service.FileImportService;

/**
 * Единственное главное окно приложения.
 * Авторизация и рабочий интерфейс переключаются внутри него через CardLayout.
 */
public class MainWindow extends JFrame {

    private static final String LOGIN_CARD = "LOGIN";
    private static final String MAIN_CARD = "MAIN";

    private final CardLayout cardLayout;
    private final JPanel contentPanel;

    private JLabel statusLabel;
    private JTextArea logArea;

    private JSplitPane mainSplitPane;
    private JScrollPane logScroll;
    private static final int NORMAL_DIVIDER_SIZE = 10;

    public MainWindow() {
        setTitle("Демоспектр — Визуализация демографии России");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1200, 800);
        setMinimumSize(new Dimension(900, 600));
        setLocationRelativeTo(null);

        cardLayout = new CardLayout();
        contentPanel = new JPanel(cardLayout);

        // Экран авторизации
        LoginWindow loginPanel = new LoginWindow(this::showMainContent);
        contentPanel.add(loginPanel, LOGIN_CARD);

        // Основной рабочий интерфейс
        JPanel mainPanel = createMainPanel();
        contentPanel.add(mainPanel, MAIN_CARD);

        setContentPane(contentPanel);
        setJMenuBar(null);
        cardLayout.show(contentPanel, LOGIN_CARD);
    }

    /** Переключение на рабочий интерфейс без создания нового JFrame. */
    private void showMainContent() {
        setJMenuBar(createMenuBar());
        cardLayout.show(contentPanel, MAIN_CARD);

        log("=== Успешная авторизация ===");
        log("Пользователь: " + Preloader.get("user.name")
                + " (" + Preloader.get("user.group") + ")");
        log("=== Программа запущена ===");
        log("Время: " + LocalDateTime.now().format(
                DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));

        revalidate();
        repaint();
    }

    private JPanel createMainPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.add(createCenterPanel(), BorderLayout.CENTER);

        statusLabel = new JLabel("Готов к работе");
        statusLabel.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
        panel.add(statusLabel, BorderLayout.SOUTH);

        return panel;
    }

    /** Создаёт меню программы. */
    private JMenuBar createMenuBar() {
        JMenuBar menuBar = new JMenuBar();

        // Меню «Файл»
        JMenu fileMenu = new JMenu("Файл");

        JMenuItem exportItem = new JMenuItem("Экспорт данных...");
        exportItem.addActionListener(e -> onExportData());

        JMenuItem importItem = new JMenuItem("Импорт данных...");
        importItem.addActionListener(e -> onImportData());

        JMenuItem exitItem = new JMenuItem("Выход");
        exitItem.addActionListener(e -> {
            log("=== Программа завершена ===");
            dispose();
            System.exit(0);
        });

        fileMenu.add(exportItem);
        fileMenu.add(importItem);
        fileMenu.addSeparator();
        fileMenu.add(exitItem);
        menuBar.add(fileMenu);

        // Меню «Отладка» — только для root
        String userGroup = Preloader.get("user.group");
        if ("root".equalsIgnoreCase(userGroup)) {
            JMenu debugMenu = new JMenu("Отладка");

            JMenuItem showConfigItem = new JMenuItem("Показать конфигурацию");
            showConfigItem.addActionListener(e -> showConfigDialog());

            JMenuItem clearLogItem = new JMenuItem("Очистить лог");
            clearLogItem.addActionListener(e -> clearLog());

            debugMenu.add(showConfigItem);
            debugMenu.add(clearLogItem);
            menuBar.add(debugMenu);
        }

        // Меню «О программе»
        JMenu helpMenu = new JMenu("О программе");
        JMenuItem aboutItem = new JMenuItem("О разработчиках");
        aboutItem.addActionListener(e -> showAboutDialog());
        helpMenu.add(aboutItem);
        menuBar.add(helpMenu);

        // Меню «Вид»
        JMenu viewMenu = new JMenu("Вид");

        JMenuItem lightThemeItem = new JMenuItem("Светлая тема");
        lightThemeItem.addActionListener(e -> changeTheme(true));

        JMenuItem darkThemeItem = new JMenuItem("Тёмная тема");
        darkThemeItem.addActionListener(e -> changeTheme(false));

        viewMenu.add(lightThemeItem);
        viewMenu.add(darkThemeItem);
        menuBar.add(viewMenu);

        return menuBar;
    }

    private void changeTheme(boolean light) {
        try {
            if (light) {
                UIManager.setLookAndFeel(new com.formdev.flatlaf.FlatLightLaf());
            } else {
                UIManager.setLookAndFeel(new com.formdev.flatlaf.FlatDarkLaf());
            }

            SwingUtilities.updateComponentTreeUI(this);
            revalidate();
            repaint();
            log(light ? "Включена светлая тема" : "Включена тёмная тема");
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(
                    this,
                    "Ошибка темы: " + ex.getMessage(),
                    "Ошибка",
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    /** Центральная область: MapPanel и лог операций. */
    private JPanel createCenterPanel() {
        JPanel panel = new JPanel(new BorderLayout());

        MapPanel mapPanel = new MapPanel();
        mapPanel.setMapModeListener(this::setMapExpanded);

        logArea = new JTextArea(8, 80);
        logArea.setEditable(false);
        logArea.setFont(new Font("Monospaced", Font.PLAIN, 12));

        logScroll = new JScrollPane(logArea);
        logScroll.setBorder(BorderFactory.createTitledBorder("Лог операций"));

        mainSplitPane = new JSplitPane(
                JSplitPane.VERTICAL_SPLIT,
                mapPanel,
                logScroll
        );
        mainSplitPane.setResizeWeight(0.75);
        mainSplitPane.setDividerLocation(500);

        panel.add(mainSplitPane, BorderLayout.CENTER);
        return panel;
    }

    /**
     * Разворачивает карту на всю рабочую область главного окна.
     * Лог и статусная строка временно скрываются; меню приложения остаётся доступным.
     */
    private void setMapExpanded(boolean expanded) {
        if (mainSplitPane == null || logScroll == null) {
            return;
        }

        if (expanded) {
            // Убираем нижнюю область с логом — карта получает всё доступное место.
            mainSplitPane.setBottomComponent(null);
            mainSplitPane.setDividerSize(0);
            mainSplitPane.setResizeWeight(1.0);

            if (statusLabel != null) {
                statusLabel.setVisible(false);
            }
        } else {
            // Возвращаем обычную рабочую область и лог операций.
            mainSplitPane.setBottomComponent(logScroll);
            mainSplitPane.setDividerSize(NORMAL_DIVIDER_SIZE);
            mainSplitPane.setResizeWeight(0.75);
            mainSplitPane.setDividerLocation(0.75);

            if (statusLabel != null) {
                statusLabel.setVisible(true);
            }
        }

        mainSplitPane.revalidate();
        mainSplitPane.repaint();
        revalidate();
        repaint();
    }

    private void onExportData() {
        try {
            ErrMsgLog logger = new ErrMsgLog();
            logger.action("Экспорт", "Старт экспорта в export.csv");

            FileExportService service = new FileExportService();
            service.exportToCsv("export.csv");

            logger.action("Экспорт", "Успешно завершён: export.csv");
            log("Экспорт завершён: export.csv");

            JOptionPane.showMessageDialog(
                    this,
                    "Данные экспортированы в export.csv",
                    "Экспорт",
                    JOptionPane.INFORMATION_MESSAGE
            );
        } catch (Exception e) {
            new ErrMsgLog().addErrWithLog(e);
            log("Ошибка экспорта: " + e.getMessage());
        }
    }

    private void onImportData() {
        try {
            ErrMsgLog logger = new ErrMsgLog();
            logger.action("Импорт", "Открытие диалога выбора файла");

            JFileChooser chooser = new JFileChooser();
            chooser.setDialogTitle("Выберите CSV для импорта");
            int result = chooser.showOpenDialog(this);

            if (result == JFileChooser.APPROVE_OPTION) {
                String path = chooser.getSelectedFile().getAbsolutePath();
                logger.action("Импорт", "Выбран файл: " + path);

                FileImportService service = new FileImportService();
                int imported = service.importFromCsv(path);

                logger.action("Импорт", "Импортировано записей: " + imported);
                log("Импорт завершён: " + path + " (" + imported + " записей)");

                JOptionPane.showMessageDialog(
                        this,
                        "Импортировано записей: " + imported,
                        "Импорт",
                        JOptionPane.INFORMATION_MESSAGE
                );
            }
        } catch (Exception e) {
            log("Ошибка импорта: " + e.getMessage());
            JOptionPane.showMessageDialog(
                    this,
                    "Ошибка: " + e.getMessage(),
                    "Ошибка импорта",
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    private void showConfigDialog() {
        String configText = "Текущая конфигурация:\n\n"
                + "Пользователь: " + Preloader.get("user.name") + "\n"
                + "Группа: " + Preloader.get("user.group") + "\n"
                + "Отладка: " + Preloader.get("debug.mode") + "\n"
                + "Автотесты: " + Preloader.get("autotest.mode");

        JOptionPane.showMessageDialog(
                this,
                configText,
                "Конфигурация",
                JOptionPane.INFORMATION_MESSAGE
        );
        log("Показана конфигурация");
    }

    private void clearLog() {
        logArea.setText("");
        log("Лог очищен");
    }

    private void showAboutDialog() {
        String message = "«Статистика изменения плотности населения России "
                + "и векторов миграции населения — Демоспектр»\n\n"
                + "Разработчики:\n"
                + "• Виталина Лысковская — Backend/Data\n"
                + "• Павел Елюков — Парсинг городов\n\n"
                + "Группа: ПИН-22 и ПИН-27\n"
                + "Год: 2026";

        JOptionPane.showMessageDialog(
                this,
                message,
                "О разработчиках",
                JOptionPane.INFORMATION_MESSAGE
        );
    }

    /** Добавить сообщение в лог и статусную строку. */
    public void log(String message) {
        if (logArea != null) {
            logArea.append(message + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        }

        if (statusLabel != null) {
            statusLabel.setText(message);
        }
    }

    public void setStatus(String text) {
        if (statusLabel != null) {
            statusLabel.setText(text);
        }
    }
}
