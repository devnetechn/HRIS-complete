package com.company.hris.desktop.views.leave;

import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.leave.LeaveActionRequest;
import com.company.hris.contracts.leave.LeaveRequestResponse;
import com.company.hris.contracts.leave.LeaveStatus;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.LeaveService;
import com.company.hris.desktop.services.LeaveService.Action;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;

/** Approve, reject or cancel one leave. A note is required to reject or cancel. */
class LeaveActionDialog extends FormDialog<LeaveRequestResponse> {

    private final LeaveService service;
    private final LeaveRequestResponse leave;
    private final Action action;
    private final TextArea note;

    LeaveActionDialog(Window owner, LeaveService service, LeaveRequestResponse leave, Action action) {
        super(owner, title(action), title(action));
        this.service = service;
        this.leave = leave;
        this.action = action;
        note = Forms.area(action == Action.APPROVE ? "Optional note" : "Required: the reason");

        GridPane grid = Forms.grid();
        Forms.wide(grid, 0, "Employee", Forms.value(leave.employeeName() + "   " + leave.employeeNumber()));
        Forms.add(grid, 1, 0, "Leave", Forms.value(leave.leaveTypeCode() + "  " + leave.leaveTypeName()));
        Forms.add(grid, 1, 1, "Days", Forms.value(Format.days(leave.days()) + (leave.halfDay() ? " (half day)" : "")));
        Forms.wide(grid, 2, "Dates", Forms.value(Format.dateRange(leave.startDate(), leave.endDate())));
        Forms.wide(grid, 3, "Reason", Forms.value(leave.reason()));
        Forms.wide(grid, 4, action == Action.APPROVE ? "Note" : "Reason for " + (action == Action.REJECT
                ? "rejecting" : "cancelling"), note);
        String hintText = switch (action) {
            case APPROVE -> "Approving deducts the days from the employee's credits when the type uses credits.";
            case REJECT -> "The employee's dates become free again. A rejected leave cannot be reopened.";
            case CANCEL -> leave.status() == LeaveStatus.APPROVED
                    ? "The leave is already approved. Cancelling gives the days back to the employee's credits."
                    : "The leave is withdrawn before a decision.";
        };
        Label hint = new Label(hintText);
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        grid.add(hint, 0, 5, 4, 1);
        setForm(grid, false);
    }

    private static String title(Action action) {
        return switch (action) {
            case APPROVE -> "Approve leave";
            case REJECT -> "Reject leave";
            case CANCEL -> "Cancel leave";
        };
    }

    @Override
    protected FxAsync.Work<LeaveRequestResponse> submit() {
        String text = Forms.read(note);
        if (action != Action.APPROVE) {
            Forms.required(text, "Enter the reason.");
        }
        LeaveActionRequest request = new LeaveActionRequest(text, leave.version());
        return () -> service.act(leave.id(), action, request);
    }
}
