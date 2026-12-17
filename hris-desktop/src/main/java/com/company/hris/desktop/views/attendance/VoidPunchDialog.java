package com.company.hris.desktop.views.attendance;

import java.util.UUID;

import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.attendance.PunchResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.AttendanceService;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;

class VoidPunchDialog extends FormDialog<PunchResponse> {

    private final AttendanceService service;
    private final UUID employeeId;
    private final PunchResponse punch;
    private final TextField reason = Forms.text("e.g. Duplicate scan, scanned by another employee");

    VoidPunchDialog(Window owner, AttendanceService service, UUID employeeId, PunchResponse punch) {
        super(owner, "Void punch", "Void punch");
        this.service = service;
        this.employeeId = employeeId;
        this.punch = punch;
        GridPane grid = Forms.grid();
        Forms.add(grid, 0, 0, "Punch", Forms.value(Format.dateTime(punch.punchTime()) + "  "
                + Format.label(punch.type())));
        Forms.add(grid, 0, 1, "Source", Forms.value(AttendanceView.sourceLabel(punch.source())));
        Forms.wide(grid, 1, "Reason", reason);
        javafx.scene.control.Label hint = new javafx.scene.control.Label("The punch is kept for the record but no "
                + "longer counts in the time record. This cannot be undone; add a manual punch if needed.");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        grid.add(hint, 0, 2, 4, 1);
        setForm(grid, false);
    }

    @Override
    protected FxAsync.Work<PunchResponse> submit() {
        String text = Forms.required(Forms.read(reason), "Enter the reason.");
        return () -> service.voidPunch(employeeId, punch.id(), text);
    }
}
