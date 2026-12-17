package com.company.hris.desktop.components;

import java.util.ArrayList;
import java.util.List;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Left navigation rail with grouped entries and a single selected item. */
public class SidebarNav extends VBox {

    private final List<Button> items = new ArrayList<>();
    private final VBox entries = new VBox(2);

    public SidebarNav(String productName, String companyLine) {
        getStyleClass().add("sidebar");
        setPrefWidth(232);
        setMinWidth(232);

        Label product = new Label(productName);
        product.getStyleClass().add("sidebar-product");
        Label company = new Label(companyLine);
        company.getStyleClass().add("sidebar-company");
        VBox brand = new VBox(2, product, company);
        brand.getStyleClass().add("sidebar-brand");

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        getChildren().addAll(brand, entries, spacer);
    }

    public void addSection(String title) {
        Label label = new Label(title.toUpperCase());
        label.getStyleClass().add("sidebar-section");
        entries.getChildren().add(label);
    }

    public Button addItem(String text, Runnable onSelect) {
        Button item = new Button(text);
        item.getStyleClass().add("sidebar-item");
        item.setMaxWidth(Double.MAX_VALUE);
        item.setAlignment(Pos.CENTER_LEFT);
        item.setOnAction(event -> {
            select(item);
            onSelect.run();
        });
        items.add(item);
        entries.getChildren().add(item);
        return item;
    }

    /** An entry for a module that is not yet available in this release. */
    public void addUnavailableItem(String text, String reason) {
        Button item = new Button(text);
        item.getStyleClass().addAll("sidebar-item", "sidebar-item-unavailable");
        item.setMaxWidth(Double.MAX_VALUE);
        item.setAlignment(Pos.CENTER_LEFT);
        item.setFocusTraversable(false);
        item.setTooltip(new Tooltip(reason));
        item.setOnAction(event -> { });
        entries.getChildren().add(item);
    }

    public void select(Button item) {
        items.forEach(each -> each.getStyleClass().remove("selected"));
        item.getStyleClass().add("selected");
    }
}
