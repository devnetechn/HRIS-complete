package com.company.hris.desktop.views.payroll;

import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.payroll.PayrollActionRequest;
import com.company.hris.contracts.payroll.PayrollRunResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.PayrollService;
import com.company.hris.desktop.services.PayrollService.Action;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;

/** Submit, approve, return, finalize or cancel a payroll. Returning and cancelling need a reason. */
class PayrollActionDialog extends FormDialog<PayrollRunResponse> {

    private final PayrollService service;
    private final PayrollRunResponse run;
    private final Action action;
    private final TextArea note;

    PayrollActionDialog(Window owner, PayrollService service, PayrollRunResponse run, Action action) {
        super(owner, title(action), title(action));
        this.service = service;
        this.run = run;
        this.action = action;
        note = Forms.area(needsNote(action) ? "Required: the reason" : "Optional note");

        GridPane grid = Forms.grid();
        Forms.add(grid, 0, 0, "Pay period", Forms.value(PayrollText.period(run)));
        Forms.add(grid, 0, 1, "Pay date", Forms.value(Format.date(run.payDate())));
        Forms.add(grid, 1, 0, "Employees", Forms.value(String.valueOf(run.employeeCount())));
        Forms.add(grid, 1, 1, "Net pay", Forms.value("PHP " + Format.money(run.totalNet())));
        Forms.wide(grid, 2, needsNote(action) ? "Reason" : "Note", note);
        Label hint = new Label(switch (action) {
            case SUBMIT -> "The payroll is computed again from the current time records, then sent for approval. "
                    + "It cannot change while it waits.";
            case APPROVE -> "Approving confirms the figures. Finalizing is the last step.";
            case FINALIZE -> "A finalized payroll can never change. Loan balances and the month's contributions "
                    + "count it from now on. Corrections go into a later payroll as one-time items.";
            case RETURN -> "The payroll goes back to draft so it can be corrected and submitted again.";
            case CANCEL -> "The payroll is kept on record as cancelled, and its dates can be paid by a new payroll.";
            case COMPUTE -> "";
        });
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        grid.add(hint, 0, 3, 4, 1);
        setForm(grid, false);
    }

    private static boolean needsNote(Action action) {
        return action == Action.RETURN || action == Action.CANCEL;
    }

    private static String title(Action action) {
        return switch (action) {
            case COMPUTE -> "Compute payroll";
            case SUBMIT -> "Submit for approval";
            case APPROVE -> "Approve payroll";
            case RETURN -> "Return to draft";
            case FINALIZE -> "Finalize payroll";
            case CANCEL -> "Cancel payroll";
        };
    }

    @Override
    protected FxAsync.Work<PayrollRunResponse> submit() {
        String text = Forms.read(note);
        if (needsNote(action)) {
            Forms.required(text, "Enter the reason.");
        }
        PayrollActionRequest request = new PayrollActionRequest(text, run.version());
        return () -> service.act(run.id(), action, request);
    }
}
