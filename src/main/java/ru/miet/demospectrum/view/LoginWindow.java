package ru.miet.demospectrum.view;

import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import ru.miet.demospectrum.config.Preloader;
import ru.miet.demospectrum.service.ErrMsgLog;

/**
 * Панель авторизации, отображаемая внутри MainWindow.
 */
public class LoginWindow extends JPanel {

    private final Runnable onLoginSuccess;

    private JTextField loginField;
    private JPasswordField passwordField;

    public LoginWindow(Runnable onLoginSuccess) {
        this.onLoginSuccess = onLoginSuccess;

        setLayout(new BorderLayout());
        initComponents();
    }

    private void initComponents() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        JLabel titleLabel = new JLabel("Вход в систему", SwingConstants.CENTER);
        titleLabel.setFont(new Font("Arial", Font.BOLD, 18));

        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;
        panel.add(titleLabel, gbc);

        gbc.gridwidth = 1;
        gbc.gridx = 0;
        gbc.gridy = 1;
        panel.add(new JLabel("Логин:"), gbc);

        gbc.gridx = 1;
        loginField = new JTextField(15);
        panel.add(loginField, gbc);

        gbc.gridx = 0;
        gbc.gridy = 2;
        panel.add(new JLabel("Пароль:"), gbc);

        gbc.gridx = 1;
        passwordField = new JPasswordField(15);
        panel.add(passwordField, gbc);

        gbc.gridx = 0;
        gbc.gridy = 3;
        gbc.gridwidth = 2;

        JButton loginButton = new JButton("Войти");
        loginButton.addActionListener(e -> onLogin());
        panel.add(loginButton, gbc);

        JButton exitButton = new JButton("Выход");
        exitButton.addActionListener(e -> {
            Window window = SwingUtilities.getWindowAncestor(this);
            if (window != null) {
                window.dispose();
            }
        });

        gbc.gridy = 4;
        panel.add(exitButton, gbc);

        // Enter в поле пароля запускает авторизацию
        passwordField.addActionListener(e -> onLogin());

        add(panel, BorderLayout.CENTER);
    }

    /** Проверка логина и пароля. */
    private void onLogin() {
        String login = loginField.getText().trim();
        String password = new String(passwordField.getPassword());

        ErrMsgLog logger = new ErrMsgLog();

        if (login.isEmpty() || password.isEmpty()) {
            logger.warn("Попытка входа с пустым логином или паролем");
            showError("Введите логин и пароль!");
            return;
        }

        String expectedLogin = Preloader.get("user.name");
        String expectedPassword = Preloader.get("user.password");

        if (login.equals(expectedLogin) && password.equals(expectedPassword)) {
            logger.info("Успешный вход: " + login);
            onLoginSuccess.run();
        } else {
            logger.warn("Неудачная попытка входа: логин='" + login + "'");
            showError("Неверный логин или пароль!");
            passwordField.setText("");
        }
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(
                this,
                message,
                "Ошибка входа",
                JOptionPane.ERROR_MESSAGE
        );
    }
}
