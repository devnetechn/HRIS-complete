package com.company.hris.desktop.views.attendance;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.attendance.ScheduleAssignmentRequest;
import com.company.hris.contracts.attendance.ScheduleAssignmentResponse;
import com.company.hris.contracts.attendance.ShiftResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.AttendanceService;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;

class ScheduleDialog extends FormDialog<ScheduleAssignmentResponse> {

    private final AttendanceService service;
    private final UUID employeeId;
    private final ComboBox<ShiftResponse> shift;
    private final Map<DayOfWeek, CheckBox> restDays = new EnumMap<>(DayOfWeek.class);
    private final DatePicker effectiveFrom = new DatePicker();
    private final TextField reason = Forms.text("e.g. New hire schedule, Transfer to night shift");

    ScheduleDialog(Window owner, AttendanceService service, UUID employeeId, List<ShiftResponse> activeShifts,
                   ScheduleAssignmentResponse current) {
        super(owner, "Assign schedule", "Save schedule");
        this.service = service;
        this.employeeId = employeeId;
        shift = Forms.combo(activeShifts, s -> s.code() + "  (" + Format.time(s.startTime()) + " to "
                + Format.time(s.endTime()) + ")");
        effectiveFrom.setPromptText("MM/DD/YYYY");
        FlowPane days = new FlowPane(12, 6);
        Set<DayOfWeek> currentRest = EnumSet.noneOf(DayOfWeek.class);
        if (current == null) {
            currentRest.addAll(List.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY));
        } else {
            currentRest.addAll(current.restDays());
        }
        for (DayOfWeek day : DayOfWeek.values()) {
            CheckBox box = new CheckBox(day.getDisplayName(TextStyle.SHORT, Locale.ENGLISH));
            box.setSelected(currentRest.contains(day));
            restDays.put(day, box);
            days.getChildren().add(box);
        }
        if (current != null) {
            activeShifts.stream().filter(s -> s.id().equals(current.shiftId())).findFirst().ifPresent(shift::setValue);
        }
        GridPane grid = Forms.grid();
        Forms.wide(grid, 0, "Shift", shift);
        Forms.wide(grid, 1, "Rest days", days);
        Forms.add(grid, 2, 0, "Effective from", effectiveFrom);
        Forms.wide(grid, 3, "Reason", reason);
        Label hint = new Label("The current schedule ends the day before the new one starts. Saved schedules "
                + "cannot be edited or back-dated.");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        grid.add(hint, 0, 4, 4, 1);
        setForm(grid, false);
    }

    @Override
    protected FxAsync.Work<ScheduleAssignmentResponse> submit() {
        ShiftResponse selected = Forms.required(shift.getValue(), "Select a shift.");
        Set<DayOfWeek> rest = EnumSet.noneOf(DayOfWeek.class);
        restDays.forEach((day, box) -> {
            if (box.isSelected()) {
                rest.add(day);
            }
        });
        if (rest.size() == 7) {
            throw new IllegalArgumentException("Leave at least one work day unticked.");
        }
        LocalDate from = Forms.required(Forms.date(effectiveFrom), "Enter the effective date.");
        ScheduleAssignmentRequest request = new ScheduleAssignmentRequest(selected.id(), rest, from,
                Forms.required(Forms.read(reason), "Enter the reason."));
        return () -> service.assignSchedule(employeeId, request);
    }
}
