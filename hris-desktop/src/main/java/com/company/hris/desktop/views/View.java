package com.company.hris.desktop.views;

import javafx.scene.Node;

/** A screen shown in the main content area. */
public interface View {

    String title();

    String description();

    Node root();

    /** Called each time the view is shown; reload data here. */
    default void onShow() {
    }
}
