package com.company.hris.desktop.views.payroll;

import java.util.List;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import com.company.hris.contracts.auth.CurrentUserResponse;
import com.company.hris.contracts.auth.PermissionCodes;
import com.company.hris.contracts.employee.EmployeeSummaryResponse;
import com.company.hris.contracts.payroll.LoanResponse;
import com.company.hris.contracts.payroll.LoanStatus;
import com.company.hris.contracts.payroll.PayItemKind;
import com.company.hris.contracts.payroll.PayItemResponse;
import com.company.hris.desktop.components.Dialogs;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.components.NotificationBar;
import com.company.hris.desktop.components.Tables;
import com.company.hris.desktop.services.EmployeeService;
import com.company.hris.desktop.services.PayrollService;
import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;
import com.company.hris.desktop.views.View;
import com.company.hris.desktop.views.employee.EmployeePickerDialog;

/** One employee's loans and recurring allowances and deductions. */
public class EmployeePayView implements View {

    private final PayrollService service;
    private final EmployeeService employees;
    private final boolean canEdit;
    private final VBox root = new VBox(12);
    private final NotificationBar notification = new NotificationBar();
    private final Label employeeLabel = new Label("No employee selected");
    private final TableView<LoanResponse> loans = Tables.table("No loans", "Loans deducted through payroll appear here.");
    private final TableView<PayItemResponse> items = Tables.table("No allowances or deductions",
            "Recurring allowances and deductions applied to every payroll appear here.");
    private final Button addLoan = new Button("Add loan");
    private final Button stopLoan = new Button("Stop deductions");
    private final Button addItem = new Button("Add");
    private final Button editItem = new Button("Edit");
    private final Button deleteItem = new Button("Delete");
    private EmployeeSummaryResponse employee;

    public EmployeePayView(PayrollService service, EmployeeService employees, CurrentUserResponse user) {
        this.service = service;
        this.employees = employees;
        this.canEdit = user.hasPermission(PermissionCodes.PAYROLL_PREPARE);
        root.getStyleClass().add("content-page");
        root.setPadding(new Insets(24));

        Button choose = new Button("Choose employee");
        choose.getStyleClass().add("button-primary");
        choose.setOnAction(event -> chooseEmployee());
        employeeLabel.getStyleClass().add("profile-name");
        HBox employeeBar = new HBox(12, choose, employeeLabel);
        employeeBar.setAlignment(Pos.CENTER_LEFT);

        buildLoans();
        buildItems();
        VBox loanPanel = section("Loans", loans, addLoan, stopLoan);
        VBox itemPanel = section("Recurring allowances and deductions", items, addItem, editItem, deleteItem);
        VBox.setVgrow(loanPanel, Priority.ALWAYS);
        VBox.setVgrow(itemPanel, Priority.ALWAYS);

        VBox panel = new VBox(16, employeeBar, loanPanel, itemPanel);
        panel.getStyleClass().add("panel");
        VBox.setVgrow(panel, Priority.ALWAYS);
        root.getChildren().addAll(notification, panel);

        addLoan.setOnAction(event -> new LoanDialog(window(), service, employee).showAndWait().ifPresent(saved -> {
            notification.show(NotificationBar.Kind.SUCCESS, "Loan added. Payroll deducts "
                    + Format.money(saved.amortization()) + " each pay period from " + Format.date(saved.startDate())
                    + ".");
            reload();
        }));
        stopLoan.setOnAction(event -> {
            LoanResponse selected = loans.getSelectionModel().getSelectedItem();
            if (selected != null) {
                new StopLoanDialog(window(), service, selected).showAndWait().ifPresent(saved -> reload());
            }
        });
        addItem.setOnAction(event -> editItem(null));
        editItem.setOnAction(event -> editItem(items.getSelectionModel().getSelectedItem()));
        deleteItem.setOnAction(event -> deleteItem());
        loans.getSelectionModel().selectedItemProperty().addListener((obs, old, value) -> updateButtons());
        items.getSelectionModel().selectedItemProperty().addListener((obs, old, value) -> updateButtons());
        Tables.onOpen(items, this::editItem);
        updateButtons();
    }

    private VBox section(String title, TableView<?> table, Button... actions) {
        HBox bar = new HBox(8);
        bar.getStyleClass().add("toolbar");
        bar.getChildren().add(Forms.section(title));
        if (canEdit) {
            javafx.scene.layout.Region spacer = new javafx.scene.layout.Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            bar.getChildren().add(spacer);
            for (Button action : actions) {
                action.getStyleClass().add("button-secondary");
                bar.getChildren().add(action);
            }
        }
        VBox box = new VBox(8, bar, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        return box;
    }

    private void buildLoans() {
        loans.getColumns().add(Tables.column("Loan", 230, l -> LoanDialog.typeLabel(l.loanType()) + "\n"
                + l.description()));
        loans.getColumns().add(PayrollText.amount("Total", 105, LoanResponse::principal));
        loans.getColumns().add(PayrollText.amount("Per payroll", 100, LoanResponse::amortization));
        loans.getColumns().add(Tables.column("From", 105, l -> Format.date(l.startDate())));
        loans.getColumns().add(PayrollText.amount("Paid", 100, LoanResponse::paid));
        loans.getColumns().add(PayrollText.amount("Balance", 100, LoanResponse::balance));
        loans.getColumns().add(Tables.column("Status", 220, l -> l.status() == LoanStatus.STOPPED
                ? "Stopped: " + l.stopReason() : l.balance().signum() == 0 ? "Paid" : "Deducting"));
        loans.setRowFactory(view -> new TableRow<>() {
            @Override
            protected void updateItem(LoanResponse item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().remove("row-muted");
                if (!empty && item != null && (item.status() == LoanStatus.STOPPED || item.balance().signum() == 0)) {
                    getStyleClass().add("row-muted");
                }
            }
        });
    }

    private void buildItems() {
        items.getColumns().add(Tables.column("Kind", 100, i -> i.kind() == PayItemKind.EARNING ? "Allowance"
                : "Deduction"));
        items.getColumns().add(Tables.column("Name", 220, PayItemResponse::name));
        items.getColumns().add(PayrollText.amount("Per payroll", 110, PayItemResponse::amount));
        items.getColumns().add(Tables.column("Taxable", 70, i -> i.kind() == PayItemKind.EARNING
                ? (i.taxable() ? "Yes" : "No") : ""));
        items.getColumns().add(Tables.column("Effective", 220, i -> i.effectiveTo() == null
                ? "From " + Format.date(i.effectiveFrom()) : Format.dateRange(i.effectiveFrom(), i.effectiveTo())));
    }

    private void updateButtons() {
        boolean chosen = employee != null;
        addLoan.setDisable(!chosen);
        addItem.setDisable(!chosen);
        LoanResponse loan = loans.getSelectionModel().getSelectedItem();
        stopLoan.setDisable(loan == null || loan.status() == LoanStatus.STOPPED || loan.balance().signum() == 0);
        boolean item = items.getSelectionModel().getSelectedItem() != null;
        editItem.setDisable(!item);
        deleteItem.setDisable(!item);
    }

    private void chooseEmployee() {
        new EmployeePickerDialog(window(), employees, null, "Loans and allowances of", false).showAndWait()
                .ifPresent(selected -> {
                    employee = selected;
                    employeeLabel.setText(selected.fullName() + "   " + selected.employeeNumber());
                    reload();
                });
    }

    private record Loaded(List<LoanResponse> loans, List<PayItemResponse> items) {
    }

    private void reload() {
        if (employee == null) {
            return;
        }
        FxAsync.run(() -> new Loaded(service.loans(employee.id()), service.payItems(employee.id())), loaded -> {
            loans.getItems().setAll(loaded.loans());
            items.getItems().setAll(loaded.items());
            updateButtons();
        }, error -> notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error)));
    }

    private void editItem(PayItemResponse existing) {
        if (employee == null || !canEdit) {
            return;
        }
        new PayItemDialog(window(), service, employee, existing).showAndWait().ifPresent(saved -> {
            notification.show(NotificationBar.Kind.SUCCESS, saved.name() + " saved. It applies to payroll computed "
                    + "from now on.");
            reload();
        });
    }

    private void deleteItem() {
        PayItemResponse selected = items.getSelectionModel().getSelectedItem();
        if (selected == null || !Dialogs.confirm(window(), "Delete", "Delete " + selected.name() + "? Finalized "
                + "payrolls keep what they paid. To stop it from a date instead, edit it and set an end date.",
                "Delete")) {
            return;
        }
        FxAsync.run(() -> {
            service.deletePayItem(employee.id(), selected.id());
            return true;
        }, done -> reload(), error -> notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error)));
    }

    private javafx.stage.Window window() {
        return root.getScene() == null ? null : root.getScene().getWindow();
    }

    @Override
    public String title() {
        return "Loans and Allowances";
    }

    @Override
    public String description() {
        return "Employee loans and recurring allowances and deductions";
    }

    @Override
    public Node root() {
        return root;
    }

    @Override
    public void onShow() {
        reload();
    }
}
