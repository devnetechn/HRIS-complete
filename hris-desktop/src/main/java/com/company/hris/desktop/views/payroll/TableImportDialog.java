package com.company.hris.desktop.views.payroll;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import com.company.hris.contracts.payroll.ContributionTableRequest;
import com.company.hris.contracts.payroll.ContributionType;
import com.company.hris.contracts.payroll.PayFrequency;
import com.company.hris.contracts.payroll.TaxTableRequest;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.PayrollService;
import com.company.hris.desktop.util.FxAsync;

/** Adds a contribution or tax table from a CSV file of brackets. */
class TableImportDialog extends FormDialog<Object> {

    private final PayrollService service;
    private final boolean tax;
    private final ComboBox<ContributionType> type = Forms.combo(List.of(ContributionType.values()),
            PayrollText::contribution);
    private final ComboBox<PayFrequency> frequency = Forms.combo(List.of(PayFrequency.values()),
            PayrollText::frequency);
    private final DatePicker effectiveFrom = new DatePicker();
    private final TextField source = Forms.text(
            "The circular or regulation, e.g. SSS Circular No. 2024-006");
    private final Label file = new Label("No file chosen");
    private String csv;

    TableImportDialog(Window owner, PayrollService service, boolean tax) {
        super(owner, tax ? "Add withholding tax table" : "Add contribution table", "Add table");
        this.service = service;
        this.tax = tax;
        type.setMaxWidth(Double.MAX_VALUE);
        frequency.setMaxWidth(Double.MAX_VALUE);
        frequency.setValue(PayFrequency.SEMI_MONTHLY);
        Button choose = new Button("Choose CSV file...");
        choose.getStyleClass().add("button-secondary");
        choose.setOnAction(event -> choose());
        Button template = new Button("Save blank template...");
        template.getStyleClass().add("button-link");
        template.setOnAction(event -> saveTemplate());
        file.getStyleClass().add("hint");

        GridPane grid = Forms.grid();
        if (tax) {
            Forms.add(grid, 0, 0, "Pay frequency", frequency);
        } else {
            Forms.add(grid, 0, 0, "Contribution", type);
        }
        Forms.add(grid, 0, 1, "Effective from", effectiveFrom);
        Forms.wide(grid, 1, "Source", source);
        HBox files = new HBox(8, choose, file, template);
        files.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        Forms.wide(grid, 2, "Brackets", files);
        Label hint = new Label((tax
                ? "Tax = base tax + rate x (taxable pay - excess over)."
                : "Monthly contribution = the fixed amounts + each rate x the monthly pay, kept between the base "
                + "floor and base ceiling.")
                + " The first row of the file holds the column names: save the blank template to get them. "
                + "The first bracket starts at 0, each next one a centavo after the last, and only the last has "
                + "no upper bound. Rates may be written as 0.05 or 5%. Copy the values from the official "
                + "circular; the table that was in effect before ends the day before this one starts. Reference "
                + "files for the 2025 tables are in the docs/reference-tables folder.");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        grid.add(hint, 0, 3, 4, 1);
        setForm(grid, false);
    }

    private void choose() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Choose the brackets CSV");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV files", "*.csv"));
        java.io.File chosen = chooser.showOpenDialog(getDialogPane().getScene().getWindow());
        if (chosen == null) {
            return;
        }
        try {
            String text = Files.readString(chosen.toPath(), StandardCharsets.UTF_8);
            int count = tax ? BracketCsv.tax(text).size() : BracketCsv.contribution(text).size();
            csv = text;
            file.setText(chosen.getName() + ": " + count + (count == 1 ? " bracket" : " brackets"));
        } catch (IOException e) {
            showError("Could not read " + chosen.getName() + ": " + e.getMessage());
        } catch (IllegalArgumentException e) {
            csv = null;
            file.setText("No file chosen");
            showError(chosen.getName() + ": " + e.getMessage());
        }
    }

    private void saveTemplate() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Save blank template");
        chooser.setInitialFileName(tax ? "tax-brackets.csv" : "contribution-brackets.csv");
        java.io.File target = chooser.showSaveDialog(getDialogPane().getScene().getWindow());
        if (target != null) {
            try {
                Files.writeString(Path.of(target.toURI()), (tax ? BracketCsv.TAX_HEADER
                        : BracketCsv.CONTRIBUTION_HEADER) + System.lineSeparator(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                showError("Could not save the template: " + e.getMessage());
            }
        }
    }

    @Override
    protected FxAsync.Work<Object> submit() {
        java.time.LocalDate from = Forms.required(Forms.date(effectiveFrom), "Enter the date the table takes effect.");
        String sourceText = Forms.required(Forms.read(source), "Enter where the values come from.");
        Forms.required(csv, "Choose the CSV file of brackets.");
        if (tax) {
            TaxTableRequest request = new TaxTableRequest(Forms.required(frequency.getValue(), "Choose the frequency."),
                    from, sourceText, BracketCsv.tax(csv));
            return () -> service.addTaxTable(request);
        }
        ContributionTableRequest request = new ContributionTableRequest(Forms.required(type.getValue(),
                "Choose the contribution."), from, sourceText, BracketCsv.contribution(csv));
        return () -> service.addContributionTable(request);
    }
}
