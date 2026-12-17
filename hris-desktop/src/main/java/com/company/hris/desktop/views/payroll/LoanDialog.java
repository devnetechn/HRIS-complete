package com.company.hris.desktop.views.payroll;

import java.util.List;

import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.employee.EmployeeSummaryResponse;
import com.company.hris.contracts.payroll.LoanRequest;
import com.company.hris.contracts.payroll.LoanResponse;
import com.company.hris.contracts.payroll.LoanType;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.PayrollService;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;

/** A loan paid back through payroll deductions. */
class LoanDialog extends FormDialog<LoanResponse> {

    private final PayrollService service;
    private final EmployeeSummaryResponse employee;
    private final ComboBox<LoanType> type = Forms.combo(List.of(LoanType.values()), LoanDialog::typeLabel);
    private final TextField description = Forms.text("e.g. SSS salary loan no. 1234");
    private final TextField principal = Forms.text("Total to pay back");
    private final TextField amortization = Forms.text("Deducted each payroll");
    private final DatePicker start = new DatePicker();

    LoanDialog(Window owner, PayrollService service, EmployeeSummaryResponse employee) {
        super(owner, "Add loan", "Add loan");
        this.service = service;
        this.employee = employee;
        type.setValue(LoanType.SSS_SALARY);
        type.setMaxWidth(Double.MAX_VALUE);
        GridPane grid = Forms.grid();
        Forms.wide(grid, 0, "Employee", Forms.value(employee.fullName() + "   " + employee.employeeNumber()));
        Forms.add(grid, 1, 0, "Loan type", type);
        Forms.add(grid, 1, 1, "First deduction on", start);
        Forms.wide(grid, 2, "Description", description);
        Forms.add(grid, 3, 0, "Total to pay back", principal);
        Forms.add(grid, 3, 1, "Per payroll", amortization);
        Label hint = new Label("Each payroll whose period ends on or after the first deduction date deducts the "
                + "amount per payroll, or the balance when it is smaller. The balance counts finalized payrolls only.");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        grid.add(hint, 0, 4, 4, 1);
        setForm(grid, false);
    }

    static String typeLabel(LoanType type) {
        return switch (type) {
            case SSS_SALARY -> "SSS salary loan";
            case SSS_CALAMITY -> "SSS calamity loan";
            case PAGIBIG_MULTI_PURPOSE -> "Pag-IBIG multi-purpose loan";
            case PAGIBIG_CALAMITY -> "Pag-IBIG calamity loan";
            case COMPANY -> "Company loan";
            case OTHER -> "Other";
        };
    }

    @Override
    protected FxAsync.Work<LoanResponse> submit() {
        LoanRequest request = new LoanRequest(Forms.required(type.getValue(), "Choose the loan type."),
                Forms.required(Forms.read(description), "Enter a description."),
                RunItemDialog.parseAmount(Forms.read(principal)), RunItemDialog.parseAmount(Forms.read(amortization)),
                Forms.required(Forms.date(start), "Enter the date of the first deduction."));
        if (request.amortization().compareTo(request.principal()) > 0) {
            throw new IllegalArgumentException("The amount per payroll cannot exceed the total ("
                    + Format.money(request.principal()) + ").");
        }
        return () -> service.addLoan(employee.id(), request);
    }
}
