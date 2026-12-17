package com.company.hris.desktop.views;

import javafx.geometry.Insets;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import com.company.hris.desktop.services.AuthService;
import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.FxAsync;

/**
 * Change-password form. When {@code mandatory} is true (first sign-in) it cannot be cancelled;
 * the only alternative is signing out.
 */
public class ChangePasswordDialog extends Dialog<Boolean> {

    public ChangePasswordDialog(Window owner, AuthService authService, boolean mandatory) {
        initOwner(owner);
        setTitle("Change password");
        setHeaderText(mandatory
                ? "You must set a new password before continuing."
                : "Choose a new password.");
        if (owner != null && owner.getScene() != null) {
            getDialogPane().getStylesheets().addAll(owner.getScene().getStylesheets());
        }

        PasswordField current = new PasswordField();
        PasswordField next = new PasswordField();
        PasswordField confirm = new PasswordField();
        Label hint = new Label("At least 12 characters, including a letter and a digit. A short phrase works well.");
        hint.getStyleClass().add("text-muted");
        hint.setWrapText(true);
        Label error = new Label();
        error.getStyleClass().add("form-error");
        error.setWrapText(true);
        error.setManaged(false);

        VBox form = new VBox(6,
                new Label("Current password"), current,
                new Label("New password"), next,
                new Label("Confirm new password"), confirm,
                hint, error);
        form.setPadding(new Insets(8, 0, 0, 0));
        form.setPrefWidth(380);
        getDialogPane().setContent(form);

        ButtonType save = new ButtonType("Change password", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType(mandatory ? "Sign out" : "Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);
        getDialogPane().getButtonTypes().addAll(save, cancel);

        getDialogPane().lookupButton(save).addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            if (!next.getText().equals(confirm.getText())) {
                showError(error, "The new passwords do not match.");
                return;
            }
            getDialogPane().setDisable(true);
            FxAsync.run(() -> {
                        authService.changePassword(current.getText(), next.getText());
                        return Boolean.TRUE;
                    },
                    ok -> {
                        setResult(Boolean.TRUE);
                        close();
                    },
                    failure -> {
                        getDialogPane().setDisable(false);
                        showError(error, ErrorMessages.describe(failure));
                    });
        });
        setResultConverter(button -> button == save ? Boolean.TRUE : Boolean.FALSE);
    }

    private static void showError(Label label, String message) {
        label.setText(message);
        label.setManaged(true);
        label.setVisible(true);
    }
}
