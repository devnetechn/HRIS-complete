package com.company.hris.desktop.components;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Wraps content and overlays a busy indicator while a background call is running. */
public class LoadingPane extends StackPane {

    private final VBox overlay;

    public LoadingPane(Node content) {
        ProgressIndicator spinner = new ProgressIndicator();
        spinner.setPrefSize(32, 32);
        Label label = new Label("Loading…");
        label.getStyleClass().add("text-muted");
        overlay = new VBox(10, spinner, label);
        overlay.setAlignment(Pos.CENTER);
        overlay.getStyleClass().add("loading-overlay");
        overlay.setVisible(false);
        getChildren().addAll(content, overlay);
    }

    public void setLoading(boolean loading) {
        overlay.setVisible(loading);
    }
}
