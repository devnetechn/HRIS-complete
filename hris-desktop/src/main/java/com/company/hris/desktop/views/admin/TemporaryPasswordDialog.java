package com.company.hris.desktop.views.admin;

import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import com.company.hris.contracts.admin.TemporaryPasswordResponse;

/** Shows a temporary password once. It is not stored anywhere it can be read again. */
class TemporaryPasswordDialog extends Dialog<Void> {

    TemporaryPasswordDialog(Window owner, TemporaryPasswordResponse response) {
        initOwner(owner);
        setTitle("Temporary password");
        setHeaderText("Temporary password for " + response.user().username());
        if (owner != null && owner.getScene() != null) {
            getDialogPane().getStylesheets().addAll(owner.getScene().getStylesheets());
        }
        TextField password = new TextField(response.temporaryPassword());
        password.setEditable(false);
        password.getStyleClass().add("temporary-password");
        password.setPrefColumnCount(22);
        Button copy = new Button("Copy");
        copy.getStyleClass().add("button-secondary");
        copy.setOnAction(event -> {
            ClipboardContent content = new ClipboardContent();
            content.putString(response.temporaryPassword());
            Clipboard.getSystemClipboard().setContent(content);
            copy.setText("Copied");
        });
        Label note = new Label("Give this password to the user in person or by phone, not by email. It is shown "
                + "only now. The user must choose a new password when they sign in. If it is lost, reset the "
                + "password again.");
        note.setWrapText(true);
        note.setMaxWidth(460);
        VBox body = new VBox(14, new HBox(8, password, copy), note);
        body.setPadding(new Insets(16, 20, 8, 20));
        getDialogPane().setContent(body);
        getDialogPane().getButtonTypes().add(ButtonType.OK);
        setOnHidden(event -> password.clear());
    }
}
