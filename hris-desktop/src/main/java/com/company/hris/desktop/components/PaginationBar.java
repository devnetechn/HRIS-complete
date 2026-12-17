package com.company.hris.desktop.components;

import java.util.function.IntConsumer;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

/** Previous/next paging for server-side paginated tables (zero-based page index). */
public class PaginationBar extends HBox {

    private final Label summary = new Label();
    private final Button previous = new Button("Previous");
    private final Button next = new Button("Next");
    private int page;

    public PaginationBar(IntConsumer onPageRequested) {
        getStyleClass().add("pagination-bar");
        setAlignment(Pos.CENTER_LEFT);
        setSpacing(8);
        summary.getStyleClass().add("text-muted");
        previous.getStyleClass().add("button-secondary");
        next.getStyleClass().add("button-secondary");
        previous.setOnAction(event -> onPageRequested.accept(page - 1));
        next.setOnAction(event -> onPageRequested.accept(page + 1));
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        getChildren().addAll(summary, spacer, previous, next);
        update(0, 0, 0, 0);
    }

    public void update(int page, int size, long totalItems, int totalPages) {
        this.page = page;
        if (totalItems == 0) {
            summary.setText("No records");
        } else {
            long first = (long) page * size + 1;
            long last = Math.min(first + size - 1, totalItems);
            summary.setText(String.format("%,d–%,d of %,d", first, last, totalItems));
        }
        previous.setDisable(page <= 0);
        next.setDisable(page + 1 >= totalPages);
    }
}
