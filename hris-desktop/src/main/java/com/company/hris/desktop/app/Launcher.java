package com.company.hris.desktop.app;

import javafx.application.Application;

/**
 * Plain entry point so the application can start from the classpath without the JavaFX
 * launcher's module checks (needed for jpackage and IDE runs).
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        Application.launch(HrisDesktopApp.class, args);
    }
}
