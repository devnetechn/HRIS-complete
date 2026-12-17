package com.company.hris.desktop.views.attendance;

import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.attendance.DtrDayResponse;
import com.company.hris.contracts.employee.EmployeeSummaryResponse;
import com.company.hris.contracts.payroll.OvertimeApprovalRequest;
import com.company.hris.contracts.payroll.OvertimeApprovalResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.PayrollService;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;

/** Approves overtime of one date for payroll, up to what the time record shows. */
class OvertimeDialog extends FormDialog<OvertimeApprovalResponse> {

    private final PayrollService service;
    private final EmployeeSummaryResponse employee;
    private final DtrDayResponse day;
    private final TextField duration = Forms.text("h:mm");
    private final TextArea reason = Forms.area("Required: the work done, who asked for it");

    OvertimeDialog(Window owner, PayrollService service, EmployeeSummaryResponse employee, DtrDayResponse day) {
        super(owner, "Approve overtime", "Approve");
        this.service = service;
        this.employee = employee;
        this.day = day;
        duration.setText(Format.minutes(day.approvedOvertimeMinutes() > 0 ? day.approvedOvertimeMinutes()
                : day.overtimeMinutes()));
        GridPane grid = Forms.grid();
        Forms.wide(grid, 0, "Employee", Forms.value(employee.fullName() + "   " + employee.employeeNumber()));
        Forms.add(grid, 1, 0, "Date", Forms.value(Format.day(day.date())));
        Forms.add(grid, 1, 1, "Recorded overtime", Forms.value(Format.minutes(day.overtimeMinutes())));
        Forms.add(grid, 2, 0, "Approve (h:mm)", duration);
        Forms.wide(grid, 3, "Reason", reason);
        Label hint = new Label("Approving again replaces the earlier approval. Payroll pays the approved time at "
                + "the overtime rate of the day.");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        grid.add(hint, 0, 4, 4, 1);
        setForm(grid, false);
    }

    /** "1:30" or "90" (minutes). */
    static int parseMinutes(String text) {
        Forms.required(text, "Enter the overtime to approve.");
        try {
            int minutes;
            if (text.contains(":")) {
                String[] parts = text.trim().split(":");
                int m = Integer.parseInt(parts[1]);
                if (parts.length != 2 || m > 59) {
                    throw new NumberFormatException();
                }
                minutes = Integer.parseInt(parts[0]) * 60 + m;
            } else {
                minutes = Integer.parseInt(text.trim());
            }
            if (minutes <= 0) {
                throw new IllegalArgumentException("The overtime must be more than zero.");
            }
            return minutes;
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
            throw new IllegalArgumentException("Write the overtime as h:mm, e.g. 1:30, or as minutes.");
        }
    }

    @Override
    protected FxAsync.Work<OvertimeApprovalResponse> submit() {
        int minutes = parseMinutes(Forms.read(duration));
        if (minutes > day.overtimeMinutes()) {
            throw new IllegalArgumentException("Only " + Format.minutes(day.overtimeMinutes())
                    + " overtime was recorded on this date.");
        }
        OvertimeApprovalRequest request = new OvertimeApprovalRequest(day.date(), minutes,
                Forms.required(Forms.read(reason), "Enter the reason."));
        return () -> service.approveOvertime(employee.id(), request);
    }
}
