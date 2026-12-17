package com.company.hris.desktop.views.payroll;

import java.math.BigDecimal;
import java.util.List;

import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.employee.EmployeeSummaryResponse;
import com.company.hris.contracts.payroll.PayItemKind;
import com.company.hris.contracts.payroll.PayrollRunResponse;
import com.company.hris.contracts.payroll.RunItemRequest;
import com.company.hris.contracts.payroll.RunItemResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.PayrollService;
import com.company.hris.desktop.util.FxAsync;

/** A one-time earning or deduction in a draft payroll: a bonus, or a correction of an earlier payroll. */
class RunItemDialog extends FormDialog<RunItemResponse> {

    private final PayrollService service;
    private final PayrollRunResponse run;
    private final EmployeeSummaryResponse employee;
    private final ComboBox<PayItemKind> kind = Forms.combo(List.of(PayItemKind.values()),
            k -> k == PayItemKind.EARNING ? "Earning (adds to pay)" : "Deduction (subtracts from pay)");
    private final TextField label = Forms.text("e.g. Performance bonus, Underpaid overtime of March 1-15");
    private final TextField amount = Forms.text("0.00");
    private final CheckBox taxable = new CheckBox("Taxable");
    private final TextArea reason = Forms.area("Required: why this is added");

    RunItemDialog(Window owner, PayrollService service, PayrollRunResponse run, EmployeeSummaryResponse employee) {
        super(owner, "Add one-time item", "Add item");
        this.service = service;
        this.run = run;
        this.employee = employee;
        kind.setValue(PayItemKind.EARNING);
        kind.setMaxWidth(Double.MAX_VALUE);
        taxable.setSelected(true);
        kind.valueProperty().addListener((obs, old, value) -> {
            taxable.setDisable(value == PayItemKind.DEDUCTION);
            if (value == PayItemKind.DEDUCTION) {
                taxable.setSelected(false);
            }
        });

        GridPane grid = Forms.grid();
        Forms.wide(grid, 0, "Employee", Forms.value(employee.fullName() + "   " + employee.employeeNumber()));
        Forms.add(grid, 1, 0, "Kind", kind);
        Forms.add(grid, 1, 1, "Amount (PHP)", amount);
        Forms.wide(grid, 2, "Item", label);
        grid.add(taxable, 1, 3, 3, 1);
        Forms.wide(grid, 4, "Reason", reason);
        Label hint = new Label("The employee's pay is computed again right away. Bonuses within the tax-exempt "
                + "ceiling and other non-taxable pay should not be marked taxable.");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        grid.add(hint, 0, 5, 4, 1);
        setForm(grid, false);
    }

    @Override
    protected FxAsync.Work<RunItemResponse> submit() {
        RunItemRequest request = new RunItemRequest(employee.id(), Forms.required(kind.getValue(), "Choose the kind."),
                Forms.required(Forms.read(label), "Enter what the item is."), parseAmount(Forms.read(amount)),
                taxable.isSelected() && kind.getValue() == PayItemKind.EARNING,
                Forms.required(Forms.read(reason), "Enter the reason."));
        return () -> service.addItem(run.id(), request);
    }

    /** A positive amount with at most two decimals; commas are allowed. */
    static BigDecimal parseAmount(String text) {
        Forms.required(text, "Enter the amount.");
        BigDecimal value;
        try {
            value = new BigDecimal(text.replace(",", "").trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("\"" + text + "\" is not an amount.");
        }
        if (value.signum() <= 0) {
            throw new IllegalArgumentException("The amount must be more than zero.");
        }
        if (value.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Use at most two decimals (centavos).");
        }
        return value.setScale(2);
    }
}
