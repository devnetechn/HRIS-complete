package com.company.hris.desktop.views.employee;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import com.company.hris.contracts.employee.DocumentType;
import com.company.hris.contracts.employee.EmployeeDocumentResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.EmployeeService;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;

class UploadDocumentDialog extends FormDialog<EmployeeDocumentResponse> {

    private static final long MAX_BYTES = 20L * 1024 * 1024;

    private final EmployeeService service;
    private final UUID employeeId;
    private final ComboBox<DocumentType> type = Forms.enumCombo(List.of(DocumentType.values()));
    private final TextField title = Forms.text("e.g. Employment contract 2026");
    private final Label fileLabel = new Label("No file selected");
    private Path file;

    UploadDocumentDialog(Window owner, EmployeeService service, UUID employeeId) {
        super(owner, "Upload document", "Upload");
        this.service = service;
        this.employeeId = employeeId;
        Button browse = new Button("Choose file...");
        browse.getStyleClass().add("button-secondary");
        browse.setOnAction(event -> chooseFile());
        fileLabel.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(fileLabel, Priority.ALWAYS);
        HBox picker = new HBox(8, fileLabel, browse);
        GridPane grid = Forms.grid();
        Forms.wide(grid, 0, "File", picker);
        Forms.add(grid, 1, 0, "Type", type);
        Forms.wide(grid, 2, "Title", title);
        Label hint = new Label("PDF, JPG, PNG, DOCX or XLSX, up to 20 MB. Files are stored encrypted.");
        hint.getStyleClass().add("hint");
        grid.add(hint, 1, 3, 3, 1);
        setForm(grid, false);
    }

    private void chooseFile() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Choose document");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Documents and images",
                "*.pdf", "*.jpg", "*.jpeg", "*.png", "*.docx", "*.xlsx"));
        File chosen = chooser.showOpenDialog(getDialogPane().getScene().getWindow());
        if (chosen == null) {
            return;
        }
        if (chosen.length() > MAX_BYTES) {
            showError(chosen.getName() + " is " + Format.fileSize(chosen.length()) + "; the limit is 20 MB.");
            return;
        }
        file = chosen.toPath();
        fileLabel.setText(chosen.getName() + " (" + Format.fileSize(chosen.length()) + ")");
        if (Forms.read(title) == null) {
            String name = chosen.getName();
            int dot = name.lastIndexOf('.');
            title.setText(dot > 0 ? name.substring(0, dot) : name);
        }
    }

    @Override
    protected FxAsync.Work<EmployeeDocumentResponse> submit() {
        Path selected = Forms.required(file, "Choose the file to upload.");
        DocumentType documentType = Forms.required(type.getValue(), "Select the document type.");
        String documentTitle = Forms.required(Forms.read(title), "Enter a title.");
        return () -> service.upload(employeeId, documentType, documentTitle, selected);
    }
}
