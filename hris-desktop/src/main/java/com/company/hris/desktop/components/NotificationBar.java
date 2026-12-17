package com.company.hris.desktop.components;

import javafx.animation.PauseTransition;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.util.Duration;

/** Inline status message shown at the top of a view. Errors stay until dismissed. */
public class NotificationBar extends HBox {

    public enum Kind { INFO, SUCCESS, WARNING, ERROR }

    private final Label message = new Label();
    private final PauseTransition autoHide = new PauseTransition(Duration.seconds(6));

    public NotificationBar() {
        getStyleClass().add("notification-bar");
        setAlignment(Pos.CENTER_LEFT);
        message.setWrapText(true);
        HBox.setHgrow(message, Priority.ALWAYS);
        message.setMaxWidth(Double.MAX_VALUE);
        Button close = new Button("Dismiss");
        close.getStyleClass().addAll("button-link", "notification-close");
        close.setOnAction(event -> hide());
        getChildren().addAll(message, close);
        autoHide.setOnFinished(event -> hide());
        hide();
    }

    public void show(Kind kind, String text) {
        getStyleClass().removeIf(style -> style.startsWith("notification-") && !style.equals("notification-bar"));
        getStyleClass().add("notification-" + kind.name().toLowerCase());
        message.setText(text);
        setVisible(true);
        setManaged(true);
        autoHide.stop();
        if (kind == Kind.SUCCESS || kind == Kind.INFO) {
            autoHide.playFromStart();
        }
    }

    public void hide() {
        setVisible(false);
        setManaged(false);
    }
}
