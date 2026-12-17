package com.company.hris.desktop.components;

import java.util.List;
import java.util.function.Function;

import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/**
 * A single-series bar chart drawn with plain nodes: thin bars rounded at the data end, a recessive
 * baseline, a tooltip on every bar (the hit area is the whole column), value labels only on the latest
 * and the largest bar, and a "Table" toggle that shows the same numbers as a table.
 */
public class BarChartView extends VBox {

    /** One bar. {@code tooltip} is the full text shown on hover. */
    public record Bar(String label, double value, String valueText, String tooltip) {
    }

    private final StackPane body = new StackPane();
    private final boolean horizontal;
    private final double plotHeight;
    private List<Bar> bars = List.of();
    private final ToggleButton tableToggle = new ToggleButton("Table");
    private final String valueHeader;
    private String emptyTitle = "No data";
    private String emptyText = "Nothing to show yet.";

    public BarChartView(String title, String valueHeader, boolean horizontal, double plotHeight) {
        super(10);
        this.horizontal = horizontal;
        this.plotHeight = plotHeight;
        this.valueHeader = valueHeader;
        getStyleClass().addAll("panel", "chart-panel");
        Label heading = new Label(title);
        heading.getStyleClass().add("section-title");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        tableToggle.getStyleClass().add("chart-toggle");
        tableToggle.setOnAction(event -> render());
        HBox top = new HBox(8, heading, spacer, tableToggle);
        top.setAlignment(Pos.CENTER_LEFT);
        VBox.setVgrow(body, Priority.ALWAYS);
        getChildren().addAll(top, body);
    }

    /** What to say when there are no bars, or every value is zero. */
    public void setEmptyText(String title, String text) {
        this.emptyTitle = title;
        this.emptyText = text;
        render();
    }

    public void setBars(List<Bar> bars) {
        this.bars = List.copyOf(bars);
        render();
    }

    /** Adds a short line under the chart, such as what the numbers count. */
    public void setCaption(String text) {
        Label caption = new Label(text);
        caption.getStyleClass().add("hint");
        caption.setWrapText(true);
        if (getChildren().size() > 2) {
            getChildren().remove(2);
        }
        getChildren().add(caption);
    }

    private void render() {
        if (bars.isEmpty() || (!tableToggle.isSelected() && bars.stream().allMatch(b -> b.value() == 0))) {
            body.getChildren().setAll(new EmptyState(emptyTitle, emptyText));
            return;
        }
        body.getChildren().setAll(tableToggle.isSelected() ? table() : horizontal ? horizontalBars() : verticalBars());
    }

    private int labelled(int index) {
        int largest = 0;
        for (int i = 1; i < bars.size(); i++) {
            if (bars.get(i).value() > bars.get(largest).value()) {
                largest = i;
            }
        }
        return index == bars.size() - 1 || index == largest ? 1 : 0;
    }

    private double max() {
        return Math.max(1e-9, bars.stream().mapToDouble(Bar::value).max().orElse(0));
    }

    private HBox verticalBars() {
        double max = max();
        HBox row = new HBox(2);
        row.setAlignment(Pos.BOTTOM_LEFT);
        for (int i = 0; i < bars.size(); i++) {
            Bar bar = bars.get(i);
            Region mark = new Region();
            mark.getStyleClass().add("chart-bar");
            double height = bar.value() <= 0 ? 0 : Math.max(2, plotHeight * bar.value() / max);
            mark.setMinHeight(height);
            mark.setPrefHeight(height);
            mark.setMaxHeight(height);
            mark.setMaxWidth(22);
            mark.setPrefWidth(22);
            Label value = new Label(labelled(i) == 1 ? bar.valueText() : "");
            value.getStyleClass().add("chart-value");
            VBox plot = new VBox(2, value, mark);
            plot.setAlignment(Pos.BOTTOM_CENTER);
            plot.setMinHeight(plotHeight + 18);
            plot.setPrefHeight(plotHeight + 18);
            plot.getStyleClass().add("chart-plot");
            Label label = new Label(bar.label());
            label.getStyleClass().add("chart-axis-label");
            VBox column = new VBox(4, plot, label);
            column.setAlignment(Pos.BOTTOM_CENTER);
            column.getStyleClass().add("chart-column");
            HBox.setHgrow(column, Priority.ALWAYS);
            column.setMaxWidth(Double.MAX_VALUE);
            install(column, bar);
            row.getChildren().add(column);
        }
        return row;
    }

    private GridPane horizontalBars() {
        double max = max();
        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(6);
        for (int i = 0; i < bars.size(); i++) {
            Bar bar = bars.get(i);
            Label label = new Label(bar.label());
            label.getStyleClass().add("chart-axis-label");
            label.setMaxWidth(200);
            Region mark = new Region();
            mark.getStyleClass().addAll("chart-bar", "chart-bar-horizontal");
            mark.setMinHeight(12);
            mark.setPrefHeight(12);
            mark.setMaxHeight(12);
            Label value = new Label(bar.valueText());
            value.getStyleClass().add("chart-value");
            HBox track = new HBox(6, mark, value);
            track.setAlignment(Pos.CENTER_LEFT);
            track.getStyleClass().add("chart-column");
            mark.prefWidthProperty().bind(grid.widthProperty().subtract(300).multiply(Math.max(0.01, bar.value() / max)));
            install(track, bar);
            grid.add(label, 0, i);
            grid.add(track, 1, i);
            GridPane.setHgrow(track, Priority.ALWAYS);
        }
        return grid;
    }

    private TableView<Bar> table() {
        TableView<Bar> table = new TableView<>();
        TableColumn<Bar, String> name = new TableColumn<>("");
        name.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().label()));
        TableColumn<Bar, String> value = new TableColumn<>(valueHeader);
        value.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().valueText()));
        value.getStyleClass().add("amount-cell");
        table.getColumns().addAll(List.of(name, value));
        table.getItems().setAll(bars);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPrefHeight(plotHeight + 40);
        return table;
    }

    private static void install(javafx.scene.Node node, Bar bar) {
        Tooltip tip = new Tooltip(bar.tooltip());
        tip.setShowDelay(Duration.millis(80));
        Tooltip.install(node, tip);
    }

    /** Formats values for a caller that has only numbers. */
    public static <T> List<Bar> of(List<T> items, Function<T, String> label, Function<T, Double> value,
                                   Function<T, String> valueText, Function<T, String> tooltip) {
        return items.stream().map(i -> new Bar(label.apply(i), value.apply(i), valueText.apply(i), tooltip.apply(i)))
                .toList();
    }
}
