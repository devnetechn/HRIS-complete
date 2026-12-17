package com.company.hris.desktop.components;

import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;

public class EmptyState extends VBox {

    public EmptyState(String title, String description) {
        getStyleClass().add("empty-state");
        setAlignment(Pos.CENTER);
        setSpacing(6);
        Label heading = new Label(title);
        heading.getStyleClass().add("empty-state-title");
        Label body = new Label(description);
        body.getStyleClass().add("text-muted");
        body.setWrapText(true);
        body.setMaxWidth(420);
        getChildren().addAll(heading, body);
    }
}
