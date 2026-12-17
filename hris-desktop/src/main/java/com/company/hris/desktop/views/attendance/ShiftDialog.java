package com.company.hris.desktop.views.attendance;

import java.time.LocalTime;

import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.attendance.ShiftRequest;
import com.company.hris.contracts.attendance.ShiftResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.AttendanceService;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;

class ShiftDialog extends FormDialog<ShiftResponse> {

    private final AttendanceService service;
    private final ShiftResponse existing;
    private final TextField code = Forms.text("e.g. DAY-8-5");
    private final TextField name = Forms.text("e.g. Day shift 8:00 AM to 5:00 PM");
    private final TextField start = Forms.text("08:00");
    private final TextField end = Forms.text("17:00");
    private final TextField breakStart = Forms.text("12:00, or blank for no break");
    private final Spinner<Integer> breakMinutes = new Spinner<>(0, 240, 60, 15);
    private final Spinner<Integer> graceMinutes = new Spinner<>(0, 60, 0, 1);
    private final CheckBox active = new CheckBox("Active");

    ShiftDialog(Window owner, AttendanceService service, ShiftResponse existing) {
        super(owner, existing == null ? "New shift" : "Edit shift", "Save shift");
        this.service = service;
        this.existing = existing;
        breakMinutes.setEditable(true);
        graceMinutes.setEditable(true);
        active.setSelected(true);
        if (existing != null) {
            code.setText(existing.code());
            name.setText(existing.name());
            start.setText(existing.startTime().toString());
            end.setText(existing.endTime().toString());
            breakStart.setText(existing.breakStart() == null ? "" : existing.breakStart().toString());
            breakMinutes.getValueFactory().setValue(existing.breakMinutes());
            graceMinutes.getValueFactory().setValue(existing.graceMinutes());
            active.setSelected(existing.active());
        }
        GridPane grid = Forms.grid();
        Forms.add(grid, 0, 0, "Code", code);
        Forms.add(grid, 0, 1, "Name", name);
        Forms.add(grid, 1, 0, "Start time", start);
        Forms.add(grid, 1, 1, "End time", end);
        Forms.add(grid, 2, 0, "Break start", breakStart);
        Forms.add(grid, 2, 1, "Break (minutes)", breakMinutes);
        Forms.add(grid, 3, 0, "Grace (minutes)", graceMinutes);
        Forms.add(grid, 3, 1, "Status", active);
        Label hint = new Label("Use 24-hour time. An end time earlier than the start time means the shift ends the "
                + "next day. The break is unpaid. Arriving within the grace period is not counted as late. "
                + "Once employees are assigned, only the name and status can change; create a new shift instead.");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        grid.add(hint, 0, 4, 4, 1);
        setForm(grid, false);
    }

    @Override
    protected FxAsync.Work<ShiftResponse> submit() {
        String codeText = Forms.required(Forms.read(code), "Enter a code.");
        String nameText = Forms.required(Forms.read(name), "Enter a name.");
        LocalTime startTime = Format.parseTime(Forms.required(Forms.read(start), "Enter the start time."));
        LocalTime endTime = Format.parseTime(Forms.required(Forms.read(end), "Enter the end time."));
        String breakText = Forms.read(breakStart);
        LocalTime breakTime = breakText == null ? null : Format.parseTime(breakText);
        int breakLength = breakTime == null ? 0 : breakMinutes.getValue();
        if (breakTime != null && breakLength == 0) {
            throw new IllegalArgumentException("Enter the break length, or clear the break start.");
        }
        ShiftRequest request = new ShiftRequest(codeText, nameText, startTime, endTime, breakTime, breakLength,
                graceMinutes.getValue(), active.isSelected(), existing == null ? null : existing.version());
        return () -> service.saveShift(existing == null ? null : existing.id(), request);
    }
}
