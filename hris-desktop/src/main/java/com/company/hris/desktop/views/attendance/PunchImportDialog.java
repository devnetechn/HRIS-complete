package com.company.hris.desktop.views.attendance;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import com.company.hris.contracts.attendance.PunchImportResult;
import com.company.hris.contracts.attendance.PunchImportResult.RowError;
import com.company.hris.desktop.components.NotificationBar;
import com.company.hris.desktop.components.Tables;
import com.company.hris.desktop.services.AttendanceService;
import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.FxAsync;

/** Explains the import template (CSV or Excel), saves a blank copy, and imports a file. Returns true if punches were stored. */
class PunchImportDialog extends Dialog<Boolean> {

    static final String TEMPLATE = "employee_number,date,time,type\r\n";

    private final AttendanceService service;
    private final NotificationBar status = new NotificationBar();
    private final TableView<RowError> errors = Tables.table("No problems", "");
    private final Button choose = new Button("Choose file...");
    private boolean imported;

    PunchImportDialog(Window owner, AttendanceService service) {
        this.service = service;
        initOwner(owner);
        setTitle("Import punches");
        setHeaderText("Import punches from an Excel or CSV file");
        setResizable(true);
        if (owner != null && owner.getScene() != null) {
            getDialogPane().getStylesheets().addAll(owner.getScene().getStylesheets());
        }
        getDialogPane().getButtonTypes().add(ButtonType.CLOSE);

        Label format = new Label("""
                Use an Excel file (.xlsx or .xls, first sheet) or a CSV file. The first row must have the \
                columns employee_number, date, time and type.
                  - date: 2026-03-02 (or 3/2/2026)
                  - time: company time, 24-hour like 07:58 or 17:04 (5:04 PM also works)
                  - type: IN, OUT, or blank
                Every row is checked first. If any row has a problem, nothing is imported and the problems are \
                listed below. Punches that are already stored are skipped, so importing the same file twice \
                is safe. Excel date and time cells are read as they appear in Excel.""");
        format.setWrapText(true);
        format.getStyleClass().add("hint");

        Button template = new Button("Save blank template...");
        template.getStyleClass().add("button-secondary");
        template.setOnAction(event -> saveTemplate());
        choose.getStyleClass().add("button-primary");
        choose.setOnAction(event -> chooseAndImport());

        errors.getColumns().add(Tables.column("Line", 70, e -> e.line() == 0 ? "" : String.valueOf(e.line())));
        errors.getColumns().add(Tables.column("Problem", 480, RowError::message));
        errors.setPrefHeight(240);
        errors.setVisible(false);
        errors.setManaged(false);

        VBox content = new VBox(12, format, new HBox(8, template, choose), status, errors);
        VBox.setVgrow(errors, Priority.ALWAYS);
        content.setPrefWidth(640);
        content.setPadding(new javafx.geometry.Insets(16, 20, 8, 20));
        getDialogPane().setContent(content);
        setResultConverter(button -> imported);
    }

    private void saveTemplate() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Save punch import template");
        chooser.setInitialFileName("punch-import-template.csv");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV file", "*.csv"));
        File file = chooser.showSaveDialog(getDialogPane().getScene().getWindow());
        if (file == null) {
            return;
        }
        try {
            Files.writeString(file.toPath(), TEMPLATE, StandardCharsets.UTF_8);
            status.show(NotificationBar.Kind.SUCCESS, "Template saved to " + file.getName() + ".");
        } catch (IOException e) {
            status.show(NotificationBar.Kind.ERROR, "Could not save the template: " + e.getMessage());
        }
    }

    private void chooseAndImport() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Choose punch file");
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("Excel or CSV file", "*.xlsx", "*.xls", "*.csv"),
                new FileChooser.ExtensionFilter("Excel file", "*.xlsx", "*.xls"),
                new FileChooser.ExtensionFilter("CSV file", "*.csv"));
        File file = chooser.showOpenDialog(getDialogPane().getScene().getWindow());
        if (file == null) {
            return;
        }
        choose.setDisable(true);
        status.show(NotificationBar.Kind.INFO, "Importing " + file.getName() + "...");
        FxAsync.run(() -> service.importPunches(file.toPath()), this::showResult, error -> {
            choose.setDisable(false);
            status.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error));
        });
    }

    private void showResult(PunchImportResult result) {
        choose.setDisable(false);
        errors.getItems().setAll(result.errors());
        errors.setVisible(!result.errors().isEmpty());
        errors.setManaged(!result.errors().isEmpty());
        if (result.committed()) {
            imported = imported || result.inserted() > 0;
            status.show(NotificationBar.Kind.SUCCESS, result.fileName() + ": " + result.totalRows() + " rows read, "
                    + result.inserted() + " new punches stored, " + result.duplicates() + " already on file.");
        } else {
            status.show(NotificationBar.Kind.ERROR, result.fileName() + " was not imported. Fix the "
                    + result.errors().size() + " problem(s) below and import the file again.");
        }
    }
}
