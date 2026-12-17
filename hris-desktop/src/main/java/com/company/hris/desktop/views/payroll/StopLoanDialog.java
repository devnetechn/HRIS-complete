package com.company.hris.desktop.views.payroll;

import javafx.scene.control.TextArea;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.payroll.LoanResponse;
import com.company.hris.contracts.payroll.StopLoanRequest;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.PayrollService;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;

/** Stops a loan's deductions, for example when it was paid outside payroll. */
class StopLoanDialog extends FormDialog<LoanResponse> {

    private final PayrollService service;
    private final LoanResponse loan;
    private final TextArea reason = Forms.area("Required: why deductions stop");

    StopLoanDialog(Window owner, PayrollService service, LoanResponse loan) {
        super(owner, "Stop loan deductions", "Stop deductions");
        this.service = service;
        this.loan = loan;
        GridPane grid = Forms.grid();
        Forms.wide(grid, 0, "Loan", Forms.value(loan.description()));
        Forms.add(grid, 1, 0, "Paid", Forms.value(Format.money(loan.paid())));
        Forms.add(grid, 1, 1, "Balance", Forms.value(Format.money(loan.balance())));
        Forms.wide(grid, 2, "Reason", reason);
        setForm(grid, false);
    }

    @Override
    protected FxAsync.Work<LoanResponse> submit() {
        StopLoanRequest request = new StopLoanRequest(Forms.required(Forms.read(reason), "Enter the reason."),
                loan.version());
        return () -> service.stopLoan(loan.employeeId(), loan.id(), request);
    }
}
