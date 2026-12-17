package com.company.hris.desktop.views.payroll;

import java.util.List;

import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import com.company.hris.contracts.auth.CurrentUserResponse;
import com.company.hris.contracts.auth.PermissionCodes;
import com.company.hris.contracts.payroll.CompanyProfileResponse;
import com.company.hris.contracts.payroll.ContributionBracket;
import com.company.hris.contracts.payroll.ContributionTableResponse;
import com.company.hris.contracts.payroll.PayrollSettingsResponse;
import com.company.hris.contracts.payroll.TaxBracket;
import com.company.hris.contracts.payroll.TaxTableResponse;
import com.company.hris.desktop.components.Dialogs;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.components.NotificationBar;
import com.company.hris.desktop.components.Tables;
import com.company.hris.desktop.services.PayrollService;
import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;
import com.company.hris.desktop.views.View;

/** Payroll settings, government contribution and tax tables, and the company profile on payslips. */
public class PayrollSetupView implements View {

    private final PayrollService service;
    private final boolean canEdit;
    private final boolean canEditCompany;
    private final boolean canReadRules;
    private final VBox root = new VBox(12);
    private final NotificationBar notification = new NotificationBar();
    private final GridPane settingsGrid = Forms.grid();
    private final GridPane companyGrid = Forms.grid();
    private final TableView<ContributionTableResponse> contributionTables = Tables.table("No contribution tables",
            "Add the SSS, PhilHealth and Pag-IBIG tables from the official circulars before computing payroll.");
    private final TableView<ContributionBracket> contributionBrackets = Tables.table("Select a table", "");
    private final TableView<TaxTableResponse> taxTables = Tables.table("No tax tables",
            "Add the BIR withholding tax table for each pay frequency you use.");
    private final TableView<TaxBracket> taxBrackets = Tables.table("Select a table", "");
    private PayrollSettingsResponse settings;
    private CompanyProfileResponse company;

    public PayrollSetupView(PayrollService service, CurrentUserResponse user) {
        this.service = service;
        this.canEdit = user.hasPermission(PermissionCodes.PAYROLL_SETTINGS);
        this.canEditCompany = user.hasPermission(PermissionCodes.COMPANY_MANAGE);
        this.canReadRules = canEdit || user.hasPermission(PermissionCodes.PAYROLL_READ);
        root.getStyleClass().add("content-page");
        root.setPadding(new Insets(24));

        buildContributionTables();
        buildTaxTables();
        TabPane tabs = new TabPane(
                new Tab("Settings", settingsTab()),
                new Tab("Contribution tables", tablesTab(contributionTables, contributionBrackets, false)),
                new Tab("Withholding tax tables", tablesTab(taxTables, taxBrackets, true)),
                new Tab("Company profile", companyTab()));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox panel = new VBox(tabs);
        panel.getStyleClass().add("panel");
        VBox.setVgrow(tabs, Priority.ALWAYS);
        VBox.setVgrow(panel, Priority.ALWAYS);
        root.getChildren().addAll(notification, panel);
    }

    // ------------------------------------------------------------------ settings

    private Node settingsTab() {
        Button edit = new Button("Edit settings");
        edit.getStyleClass().add("button-primary");
        edit.setOnAction(event -> {
            if (settings != null) {
                new PayrollSettingsDialog(window(), service, settings).showAndWait().ifPresent(saved -> {
                    notification.show(NotificationBar.Kind.SUCCESS, "Payroll settings saved. They apply to payroll "
                            + "computed from now on; finalized payrolls keep the settings they used.");
                    load();
                });
            }
        });
        return tab(settingsGrid, canEdit ? edit : null);
    }

    private void showSettings() {
        settingsGrid.getChildren().clear();
        Forms.add(settingsGrid, 0, 0, "Work days per year", Forms.value(settings.workDaysPerYear() == null
                ? "Not set: payroll cannot be computed yet" : settings.workDaysPerYear().toString()));
        Forms.add(settingsGrid, 0, 1, "Hours per day", Forms.value(Format.days(settings.hoursPerDay())));
        Forms.add(settingsGrid, 1, 0, "Rest day", Forms.value(multiplier(settings.restDayRate())));
        Forms.add(settingsGrid, 1, 1, "Overtime, ordinary day", Forms.value(multiplier(settings.overtimeRate())));
        Forms.add(settingsGrid, 2, 0, "Special day", Forms.value(multiplier(settings.specialHolidayRate())));
        Forms.add(settingsGrid, 2, 1, "Special day on rest day",
                Forms.value(multiplier(settings.specialHolidayRestRate())));
        Forms.add(settingsGrid, 3, 0, "Regular holiday", Forms.value(multiplier(settings.regularHolidayRate())));
        Forms.add(settingsGrid, 3, 1, "Regular holiday on rest day",
                Forms.value(multiplier(settings.regularHolidayRestRate())));
        Forms.add(settingsGrid, 4, 0, "Overtime premium on rest day or holiday",
                Forms.value(multiplier(settings.overtimePremiumRate())));
        Forms.add(settingsGrid, 4, 1, "Night differential",
                Forms.value(PayrollText.percent(settings.nightDifferentialRate())));
        Forms.add(settingsGrid, 5, 0, "Separate approver", Forms.value(settings.requireSeparateApprover()
                ? "Required" : "Not required"));
        Forms.add(settingsGrid, 5, 1, "Last changed", Forms.value(settings.updatedBy() == null ? "Not changed yet"
                : Format.dateTime(settings.updatedAt()) + " by " + settings.updatedBy()));
    }

    private static String multiplier(java.math.BigDecimal value) {
        return value.stripTrailingZeros().toPlainString() + " x (" + PayrollText.percent(value) + ")";
    }

    // ------------------------------------------------------------------ tables

    private void buildContributionTables() {
        contributionTables.getColumns().add(Tables.column("Contribution", 110, t -> PayrollText.contribution(t.type())));
        contributionTables.getColumns().add(Tables.column("Effective", 220, t -> effective(t.effectiveFrom(),
                t.effectiveTo())));
        contributionTables.getColumns().add(Tables.column("Brackets", 75, t -> String.valueOf(t.brackets().size())));
        contributionTables.getColumns().add(Tables.column("Source", 260, ContributionTableResponse::source));
        contributionTables.getColumns().add(Tables.column("Added", 160, t -> Format.orDash(t.createdBy()) + "\n"
                + Format.dateTime(t.createdAt())));
        contributionTables.getSelectionModel().selectedItemProperty().addListener((obs, old, t) ->
                contributionBrackets.getItems().setAll(t == null ? List.of() : t.brackets()));

        contributionBrackets.getColumns().add(PayrollText.amount("From", 100, ContributionBracket::lowerBound));
        contributionBrackets.getColumns().add(Tables.column("To", 100, b -> b.upperBound() == null ? "and up"
                : Format.money(b.upperBound())));
        contributionBrackets.getColumns().add(PayrollText.amount("Employee", 85, ContributionBracket::employeeFixed));
        contributionBrackets.getColumns().add(PayrollText.amount("Employer", 85, ContributionBracket::employerFixed));
        contributionBrackets.getColumns().add(PayrollText.amount("EC", 60, ContributionBracket::ecFixed));
        contributionBrackets.getColumns().add(Tables.column("Employee rate", 95,
                b -> PayrollText.percent(b.employeeRate())));
        contributionBrackets.getColumns().add(Tables.column("Employer rate", 95,
                b -> PayrollText.percent(b.employerRate())));
        contributionBrackets.getColumns().add(Tables.column("Base limits", 160, b -> b.baseFloor() == null
                && b.baseCeiling() == null ? "" : Format.money(b.baseFloor()) + " to "
                + (b.baseCeiling() == null ? "no limit" : Format.money(b.baseCeiling()))));
    }

    private void buildTaxTables() {
        taxTables.getColumns().add(Tables.column("Pay frequency", 120, t -> PayrollText.frequency(t.frequency())));
        taxTables.getColumns().add(Tables.column("Effective", 220, t -> effective(t.effectiveFrom(), t.effectiveTo())));
        taxTables.getColumns().add(Tables.column("Brackets", 75, t -> String.valueOf(t.brackets().size())));
        taxTables.getColumns().add(Tables.column("Source", 260, TaxTableResponse::source));
        taxTables.getColumns().add(Tables.column("Added", 160, t -> Format.orDash(t.createdBy()) + "\n"
                + Format.dateTime(t.createdAt())));
        taxTables.getSelectionModel().selectedItemProperty().addListener((obs, old, t) ->
                taxBrackets.getItems().setAll(t == null ? List.of() : t.brackets()));

        taxBrackets.getColumns().add(PayrollText.amount("Taxable from", 120, TaxBracket::lowerBound));
        taxBrackets.getColumns().add(Tables.column("To", 120, b -> b.upperBound() == null ? "and up"
                : Format.money(b.upperBound())));
        taxBrackets.getColumns().add(PayrollText.amount("Base tax", 110, TaxBracket::baseTax));
        taxBrackets.getColumns().add(Tables.column("Plus", 80, b -> PayrollText.percent(b.rate())));
        taxBrackets.getColumns().add(PayrollText.amount("Of the excess over", 140, TaxBracket::excessOver));
    }

    private static String effective(java.time.LocalDate from, java.time.LocalDate to) {
        return to == null ? "From " + Format.date(from) : Format.dateRange(from, to);
    }

    private Node tablesTab(TableView<?> tables, TableView<?> brackets, boolean tax) {
        Button add = new Button("Add table from CSV");
        add.getStyleClass().add("button-primary");
        add.setOnAction(event -> new TableImportDialog(window(), service, tax).showAndWait().ifPresent(saved -> {
            notification.show(NotificationBar.Kind.SUCCESS, "Table added. The table before it now ends the day "
                    + "before the new one starts.");
            load();
        }));
        Button delete = new Button("Delete table");
        delete.getStyleClass().add("button-secondary");
        delete.setOnAction(event -> deleteTable(tax));
        delete.disableProperty().bind(tables.getSelectionModel().selectedItemProperty().isNull());
        Label hint = new Label("Nothing is built in: enter the tables from the official circulars (SSS, PhilHealth, "
                + "Pag-IBIG, BIR). Only the latest table of a kind can be deleted, and only while no computed "
                + "payroll uses it. Select a table to see its brackets.");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        HBox actions = new HBox(8, add, delete);
        actions.getStyleClass().add("toolbar");
        tables.setPrefHeight(200);
        VBox box = new VBox(10, tables, brackets, hint);
        VBox.setVgrow(brackets, Priority.ALWAYS);
        if (canEdit) {
            box.getChildren().addFirst(actions);
        }
        box.getStyleClass().add("tab-content");
        return box;
    }

    private void deleteTable(boolean tax) {
        Object selected = tax ? taxTables.getSelectionModel().getSelectedItem()
                : contributionTables.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        String name = selected instanceof TaxTableResponse t
                ? PayrollText.frequency(t.frequency()) + " tax table from " + Format.date(t.effectiveFrom())
                : PayrollText.contribution(((ContributionTableResponse) selected).type()) + " table from "
                + Format.date(((ContributionTableResponse) selected).effectiveFrom());
        if (!Dialogs.confirm(window(), "Delete table", "Delete the " + name + "? The table before it applies "
                + "again from that date.", "Delete")) {
            return;
        }
        FxAsync.run(() -> {
            if (selected instanceof TaxTableResponse t) {
                service.deleteTaxTable(t.id());
            } else {
                service.deleteContributionTable(((ContributionTableResponse) selected).id());
            }
            return true;
        }, done -> {
            notification.show(NotificationBar.Kind.SUCCESS, "Deleted the " + name + ".");
            load();
        }, error -> notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error)));
    }

    // ------------------------------------------------------------------ company profile

    private Node companyTab() {
        Button edit = new Button("Edit company profile");
        edit.getStyleClass().add("button-primary");
        edit.setOnAction(event -> {
            if (company != null) {
                new CompanyProfileDialog(window(), service, company).showAndWait().ifPresent(saved -> {
                    notification.show(NotificationBar.Kind.SUCCESS, "Company profile saved.");
                    load();
                });
            }
        });
        Label hint = new Label("Payslips show the registered name, address and TIN.");
        hint.getStyleClass().add("hint");
        VBox box = (VBox) tab(companyGrid, canEditCompany ? edit : null);
        box.getChildren().add(hint);
        return box;
    }

    private void showCompany() {
        companyGrid.getChildren().clear();
        if (!company.exists()) {
            companyGrid.add(Forms.value("The company profile has not been entered. Payslips need it."), 0, 0, 4, 1);
            return;
        }
        Forms.wide(companyGrid, 0, "Registered name", Forms.value(company.registeredName()));
        Forms.add(companyGrid, 1, 0, "Trade name", Forms.value(company.tradeName()));
        Forms.add(companyGrid, 1, 1, "TIN", Forms.value(company.tin()));
        Forms.add(companyGrid, 2, 0, "SSS employer no.", Forms.value(company.sssEmployerNo()));
        Forms.add(companyGrid, 2, 1, "PhilHealth employer no.", Forms.value(company.philhealthEmployerNo()));
        Forms.add(companyGrid, 3, 0, "Pag-IBIG employer no.", Forms.value(company.pagibigEmployerNo()));
        Forms.add(companyGrid, 3, 1, "Phone", Forms.value(company.phone()));
        Forms.wide(companyGrid, 4, "Address", Forms.value(String.join(", ", java.util.stream.Stream.of(
                company.addressLine(), company.city(), company.province(), company.postalCode())
                .filter(s -> s != null && !s.isBlank()).toList())));
        Forms.wide(companyGrid, 5, "Email", Forms.value(company.email()));
    }

    // ------------------------------------------------------------------ shared

    private static Node tab(Node content, Button action) {
        VBox box = new VBox(12);
        if (action != null) {
            HBox actions = new HBox(8, action);
            actions.getStyleClass().add("toolbar");
            box.getChildren().add(actions);
        }
        box.getChildren().add(content);
        box.getStyleClass().add("tab-content");
        return box;
    }

    private record Loaded(PayrollSettingsResponse settings, List<ContributionTableResponse> contributions,
                          List<TaxTableResponse> taxes, CompanyProfileResponse company) {
    }

    private void load() {
        FxAsync.run(() -> canReadRules
                ? new Loaded(service.settings(), service.contributionTables(), service.taxTables(), service.company())
                : new Loaded(null, List.of(), List.of(), service.company()), loaded -> {
            settings = loaded.settings();
            company = loaded.company();
            showCompany();
            if (settings == null) {
                settingsGrid.getChildren().setAll(Forms.value("You can see the company profile only."));
                return;
            }
            showSettings();
            contributionTables.getItems().setAll(loaded.contributions());
            taxTables.getItems().setAll(loaded.taxes());
            contributionBrackets.getItems().clear();
            taxBrackets.getItems().clear();
            if (settings.workDaysPerYear() == null) {
                notification.show(NotificationBar.Kind.WARNING, "Payroll cannot be computed until the settings are "
                        + "saved (work days per year) and the contribution and tax tables are entered.");
            }
        }, error -> notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error)));
    }

    private javafx.stage.Window window() {
        return root.getScene() == null ? null : root.getScene().getWindow();
    }

    @Override
    public String title() {
        return "Payroll Setup";
    }

    @Override
    public String description() {
        return "Payroll rules, government tables and the company profile";
    }

    @Override
    public Node root() {
        return root;
    }

    @Override
    public void onShow() {
        load();
    }
}
