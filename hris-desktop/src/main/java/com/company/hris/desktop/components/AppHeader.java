package com.company.hris.desktop.components;

import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

public class AppHeader extends HBox {

    private final Label title = new Label();
    private final Label subtitle = new Label();

    public AppHeader(String userDisplayName, String userRoles, Runnable onChangePassword, Runnable onSignOut) {
        getStyleClass().add("app-header");
        setAlignment(Pos.CENTER_LEFT);

        title.getStyleClass().add("header-title");
        subtitle.getStyleClass().add("header-subtitle");
        VBox titles = new VBox(2, title, subtitle);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        MenuItem roles = new MenuItem(userRoles);
        roles.setDisable(true);
        MenuItem changePassword = new MenuItem("Change password…");
        changePassword.setOnAction(event -> onChangePassword.run());
        MenuItem signOut = new MenuItem("Sign out");
        signOut.setOnAction(event -> onSignOut.run());
        MenuButton userMenu = new MenuButton(userDisplayName);
        userMenu.getStyleClass().add("user-menu");
        userMenu.getItems().addAll(roles, new SeparatorMenuItem(), changePassword, signOut);

        getChildren().addAll(titles, spacer, userMenu);
    }

    public void setTitle(String text, String description) {
        title.setText(text);
        subtitle.setText(description == null ? "" : description);
        subtitle.setVisible(description != null && !description.isBlank());
        subtitle.setManaged(subtitle.isVisible());
    }
}
