package com.company.hris.desktop.controllers;

import java.util.function.Consumer;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

import com.company.hris.contracts.auth.CurrentUserResponse;
import com.company.hris.desktop.services.AuthService;
import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.FxAsync;

public class LoginController {

    @FXML
    private TextField usernameField;
    @FXML
    private PasswordField passwordField;
    @FXML
    private Button signInButton;
    @FXML
    private Label errorLabel;
    @FXML
    private Label serverLabel;
    @FXML
    private Label brandTitle;

    private AuthService authService;
    private Consumer<CurrentUserResponse> onSignedIn;

    public void init(AuthService authService, String applicationName, String serverDescription,
                     Consumer<CurrentUserResponse> onSignedIn) {
        this.authService = authService;
        brandTitle.setText(applicationName);
        this.onSignedIn = onSignedIn;
        serverLabel.setText(serverDescription);
        setError(null);
    }

    @FXML
    private void initialize() {
        signInButton.disableProperty().bind(usernameField.textProperty().isEmpty()
                .or(passwordField.textProperty().isEmpty()));
    }

    @FXML
    private void handleSignIn() {
        if (signInButton.isDisabled()) {
            return;
        }
        setBusy(true);
        setError(null);
        String username = usernameField.getText();
        String password = passwordField.getText();
        FxAsync.run(() -> authService.login(username, password),
                user -> {
                    passwordField.clear();
                    setBusy(false);
                    onSignedIn.accept(user);
                },
                error -> {
                    passwordField.clear();
                    setBusy(false);
                    setError(ErrorMessages.describe(error));
                    passwordField.requestFocus();
                });
    }

    public void showMessage(String message) {
        setError(message);
    }

    private void setBusy(boolean busy) {
        usernameField.setDisable(busy);
        passwordField.setDisable(busy);
        signInButton.setText(busy ? "Signing in…" : "Sign in");
    }

    private void setError(String message) {
        errorLabel.setText(message == null ? "" : message);
        errorLabel.setVisible(message != null);
        errorLabel.setManaged(message != null);
    }
}
