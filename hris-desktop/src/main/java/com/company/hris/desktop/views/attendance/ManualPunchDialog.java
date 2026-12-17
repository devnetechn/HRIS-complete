package com.company.hris.desktop.views.attendance;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.attendance.ManualPunchRequest;
import com.company.hris.contracts.attendance.PunchResponse;
import com.company.hris.contracts.attendance.PunchType;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.AttendanceService;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;

class ManualPunchDialog extends FormDialog<PunchResponse> {

    private final AttendanceService service;
    private final UUID employeeId;
    private final DatePicker date = new DatePicker();
    private final TextField time = Forms.text("e.g. 08:00 or 17:30");
    private final ComboBox<PunchType> type = Forms.enumCombo(List.of(PunchType.IN, PunchType.OUT));
    private final TextField reason = Forms.text("e.g. Forgot to scan, scanner offline");

    ManualPunchDialog(Window owner, AttendanceService service, UUID employeeId, String employeeName,
                      LocalDate defaultDate) {
        super(owner, "Add punch for " + employeeName, "Add punch");
        this.service = service;
        this.employeeId = employeeId;
        date.setPromptText("MM/DD/YYYY");
        date.setValue(defaultDate);
        type.setValue(PunchType.IN);
        GridPane grid = Forms.grid();
        Forms.add(grid, 0, 0, "Date", date);
        Forms.add(grid, 0, 1, "Time", time);
        Forms.add(grid, 1, 0, "Type", type);
        Forms.wide(grid, 2, "Reason", reason);
        Label hint = new Label("Manual punches are recorded with your name and the reason, and appear in the audit "
                + "log. For a night shift, enter the date the time-out actually happened.");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        grid.add(hint, 0, 3, 4, 1);
        setForm(grid, false);
    }

    @Override
    protected FxAsync.Work<PunchResponse> submit() {
        LocalDate day = Forms.required(Forms.date(date), "Enter the date.");
        LocalDateTime when = day.atTime(Format.parseTime(Forms.required(Forms.read(time), "Enter the time.")));
        ManualPunchRequest request = new ManualPunchRequest(when,
                Forms.required(type.getValue(), "Select IN or OUT."),
                Forms.required(Forms.read(reason), "Enter the reason."));
        return () -> service.addPunch(employeeId, request);
    }
}
