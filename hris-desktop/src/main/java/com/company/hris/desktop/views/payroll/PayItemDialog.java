package com.company.hris.desktop.views.payroll;

import java.util.List;

import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.employee.EmployeeSummaryResponse;
import com.company.hris.contracts.payroll.PayItemKind;
import com.company.hris.contracts.payroll.PayItemRequest;
import com.company.hris.contracts.payroll.PayItemResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.PayrollService;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;

/** A recurring allowance or deduction, applied to every payroll while effective. */
class PayItemDialog extends FormDialog<PayItemResponse> {

    private final PayrollService service;
    private final EmployeeSummaryResponse employee;
    private final PayItemResponse existing;
    private final ComboBox<PayItemKind> kind = Forms.combo(List.of(PayItemKind.values()),
            k -> k == PayItemKind.EARNING ? "Allowance (adds to pay)" : "Deduction (subtracts from pay)");
    private final TextField name = Forms.text("e.g. Rice allowance, Uniform deduction");
    private final TextField amount = Forms.text("Per payroll");
    private final CheckBox taxable = new CheckBox("Taxable");
    private final DatePicker from = new DatePicker();
    private final DatePicker to = new DatePicker();

    PayItemDialog(Window owner, PayrollService service, EmployeeSummaryResponse employee, PayItemResponse existing) {
        super(owner, existing == null ? "Add allowance or deduction" : "Edit allowance or deduction", "Save");
        this.service = service;
        this.employee = employee;
        this.existing = existing;
        kind.setMaxWidth(Double.MAX_VALUE);
        kind.valueProperty().addListener((obs, old, value) -> {
            taxable.setDisable(value == PayItemKind.DEDUCTION);
            if (value == PayItemKind.DEDUCTION) {
                taxable.setSelected(false);
            }
        });
        if (existing == null) {
            kind.setValue(PayItemKind.EARNING);
        } else {
            kind.setValue(existing.kind());
            name.setText(existing.name());
            amount.setText(existing.amount().toPlainString());
            taxable.setSelected(existing.taxable());
            from.setValue(existing.effectiveFrom());
            to.setValue(existing.effectiveTo());
        }
        GridPane grid = Forms.grid();
        Forms.wide(grid, 0, "Employee", Forms.value(employee.fullName() + "   " + employee.employeeNumber()));
        Forms.add(grid, 1, 0, "Kind", kind);
        Forms.add(grid, 1, 1, "Amount per payroll", amount);
        Forms.wide(grid, 2, "Name", name);
        Forms.add(grid, 3, 0, "Effective from", from);
        Forms.add(grid, 3, 1, "Until (optional)", to);
        grid.add(taxable, 1, 4, 3, 1);
        Label hint = new Label("Applied in full to every payroll whose period overlaps these dates. Mark an "
                + "allowance taxable unless it is a non-taxable benefit such as de minimis. Changes do not affect "
                + "finalized payrolls.");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        grid.add(hint, 0, 5, 4, 1);
        setForm(grid, false);
    }

    @Override
    protected FxAsync.Work<PayItemResponse> submit() {
        java.time.LocalDate start = Forms.required(Forms.date(from), "Enter the start date.");
        java.time.LocalDate end = Forms.date(to);
        if (end != null && end.isBefore(start)) {
            throw new IllegalArgumentException("The end date (" + Format.date(end) + ") is before the start.");
        }
        PayItemRequest request = new PayItemRequest(Forms.required(kind.getValue(), "Choose the kind."),
                Forms.required(Forms.read(name), "Enter the name."), RunItemDialog.parseAmount(Forms.read(amount)),
                taxable.isSelected() && kind.getValue() == PayItemKind.EARNING, start, end,
                existing == null ? null : existing.version());
        return () -> service.savePayItem(employee.id(), existing == null ? null : existing.id(), request);
    }
}
