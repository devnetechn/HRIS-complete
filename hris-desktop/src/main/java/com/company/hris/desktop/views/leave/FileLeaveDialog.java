package com.company.hris.desktop.views.leave;

import java.time.LocalDate;
import java.util.List;

import javafx.animation.PauseTransition;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;
import javafx.util.Duration;

import com.company.hris.contracts.employee.EmployeeSummaryResponse;
import com.company.hris.contracts.leave.FileLeaveRequest;
import com.company.hris.contracts.leave.LeavePreviewResponse;
import com.company.hris.contracts.leave.LeaveRequestResponse;
import com.company.hris.contracts.leave.LeaveTypeResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.LeaveService;
import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;

/** Files a leave for an employee, showing the days it would take before saving. */
class FileLeaveDialog extends FormDialog<LeaveRequestResponse> {

    private final LeaveService service;
    private final EmployeeSummaryResponse employee;
    private final ComboBox<LeaveTypeResponse> type;
    private final DatePicker start = new DatePicker();
    private final DatePicker end = new DatePicker();
    private final CheckBox halfDay = new CheckBox("Half day");
    private final TextArea reason = Forms.area("Reason given by the employee");
    private final Label days = new Label();
    private final PauseTransition debounce = new PauseTransition(Duration.millis(300));
    private int previewSequence;

    FileLeaveDialog(Window owner, LeaveService service, EmployeeSummaryResponse employee,
                    List<LeaveTypeResponse> types) {
        super(owner, "File leave", "File leave");
        this.service = service;
        this.employee = employee;
        type = Forms.combo(types, t -> t.code() + "  " + t.name() + (t.paid() ? "" : " (unpaid)"));
        start.setPromptText("MM/DD/YYYY");
        end.setPromptText("MM/DD/YYYY");
        days.getStyleClass().add("field-value");
        days.setWrapText(true);

        GridPane grid = Forms.grid();
        Forms.wide(grid, 0, "Employee", Forms.value(employee.fullName() + "   " + employee.employeeNumber()));
        Forms.wide(grid, 1, "Leave type", type);
        Forms.add(grid, 2, 0, "From", start);
        Forms.add(grid, 2, 1, "To", end);
        Forms.wide(grid, 3, "", halfDay);
        Forms.wide(grid, 4, "Reason", reason);
        Forms.wide(grid, 5, "Days", days);
        Label hint = new Label("The days are counted from the employee's schedule and the holiday calendar. "
                + "The leave waits for approval; credits are deducted when it is approved.");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        grid.add(hint, 0, 6, 4, 1);
        setForm(grid, false);

        debounce.setOnFinished(event -> preview());
        type.valueProperty().addListener((obs, old, value) -> changed());
        start.valueProperty().addListener((obs, old, value) -> {
            if (value != null && (end.getValue() == null || end.getValue().isBefore(value))) {
                end.setValue(value);
            }
            changed();
        });
        end.valueProperty().addListener((obs, old, value) -> changed());
        halfDay.selectedProperty().addListener((obs, old, value) -> changed());
        changed();
    }

    private void changed() {
        LeaveTypeResponse selected = type.getValue();
        boolean single = start.getValue() != null && start.getValue().equals(end.getValue());
        boolean allowHalf = selected != null && selected.allowHalfDay() && single;
        if (!allowHalf && halfDay.isSelected()) {
            halfDay.setSelected(false);
        }
        halfDay.setDisable(!allowHalf);
        debounce.playFromStart();
    }

    private void preview() {
        LeaveTypeResponse selected = type.getValue();
        LocalDate from = start.getValue();
        LocalDate to = end.getValue();
        if (selected == null || from == null || to == null) {
            days.setText("Choose the leave type and dates.");
            return;
        }
        int sequence = ++previewSequence;
        FileLeaveRequest request = new FileLeaveRequest(selected.id(), from, to, halfDay.isSelected(), "preview");
        days.setText("Counting...");
        FxAsync.run(() -> service.preview(employee.id(), request), result -> {
            if (sequence == previewSequence) {
                days.setText(describe(result));
            }
        }, error -> {
            if (sequence == previewSequence) {
                days.setText(ErrorMessages.describe(error));
            }
        });
    }

    private static String describe(LeavePreviewResponse preview) {
        String text = Format.days(preview.days()) + (preview.days().compareTo(java.math.BigDecimal.ONE) == 0
                ? " day" : " days");
        if (preview.available() != null) {
            text += ". Available credits: " + Format.days(preview.available());
            if (preview.available().compareTo(preview.days()) < 0) {
                text += " (not enough)";
            }
        }
        return text + ".";
    }

    @Override
    protected FxAsync.Work<LeaveRequestResponse> submit() {
        LeaveTypeResponse selected = Forms.required(type.getValue(), "Choose the leave type.");
        LocalDate from = Forms.required(Forms.date(start), "Enter the first day of the leave.");
        LocalDate to = Forms.required(Forms.date(end), "Enter the last day of the leave.");
        String text = Forms.required(Forms.read(reason), "Enter the reason.");
        FileLeaveRequest request = new FileLeaveRequest(selected.id(), from, to, halfDay.isSelected(), text);
        return () -> service.file(employee.id(), request);
    }
}
