package com.company.hris.desktop.components;

import javafx.event.ActionEvent;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.FxAsync;

/**
 * A modal form that saves through the API. The dialog stays open while saving and when the
 * server rejects the input, showing the server's message above the form.
 */
public abstract class FormDialog<R> extends Dialog<R> {

    private final Label error = new Label();
    private final ButtonType saveType;
    private final VBox body = new VBox(12);

    protected FormDialog(Window owner, String title, String saveLabel) {
        initOwner(owner);
        setTitle(title);
        setHeaderText(title);
        setResizable(true);
        saveType = new ButtonType(saveLabel, ButtonBar.ButtonData.OK_DONE);
        getDialogPane().getButtonTypes().addAll(saveType, ButtonType.CANCEL);
        if (owner != null && owner.getScene() != null) {
            getDialogPane().getStylesheets().addAll(owner.getScene().getStylesheets());
        }
        error.getStyleClass().add("form-error-banner");
        error.setWrapText(true);
        error.setMaxWidth(Double.MAX_VALUE);
        hideError();
        body.getChildren().add(error);
        body.setPrefWidth(660);
        body.setPadding(new javafx.geometry.Insets(16, 20, 8, 20));

        Button save = (Button) getDialogPane().lookupButton(saveType);
        save.addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            submitAsync();
        });
        setResultConverter(button -> null);
    }

    /** Sets the form. Long forms scroll. */
    protected void setForm(Node form, boolean scroll) {
        body.getChildren().add(form);
        if (scroll) {
            ScrollPane pane = new ScrollPane(body);
            pane.setFitToWidth(true);
            pane.setPrefViewportHeight(560);
            pane.setPrefViewportWidth(700);
            pane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
            pane.getStyleClass().add("form-scroll");
            getDialogPane().setContent(pane);
        } else {
            getDialogPane().setContent(body);
        }
    }

    /**
     * Validates the input. Returns the save call, or null after calling {@link #showError}
     * when the input is incomplete.
     */
    protected abstract FxAsync.Work<R> submit();

    protected void showError(String message) {
        error.setText(message);
        error.setVisible(true);
        error.setManaged(true);
    }

    private void hideError() {
        error.setVisible(false);
        error.setManaged(false);
    }

    private void submitAsync() {
        hideError();
        FxAsync.Work<R> work;
        try {
            work = submit();
        } catch (IllegalArgumentException e) {
            showError(e.getMessage());
            return;
        }
        if (work == null) {
            return;
        }
        setSaving(true);
        FxAsync.run(work, result -> {
            setSaving(false);
            setResult(result);
            close();
        }, failure -> {
            setSaving(false);
            showError(ErrorMessages.describe(failure));
        });
    }

    private void setSaving(boolean saving) {
        getDialogPane().lookupButton(saveType).setDisable(saving);
        getDialogPane().lookupButton(ButtonType.CANCEL).setDisable(saving);
        body.setDisable(saving);
    }
}
