package com.company.hris.desktop.views.attendance;

import java.util.List;

import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.attendance.HolidayRequest;
import com.company.hris.contracts.attendance.HolidayResponse;
import com.company.hris.contracts.attendance.HolidayType;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.AttendanceService;
import com.company.hris.desktop.util.FxAsync;

class HolidayDialog extends FormDialog<HolidayResponse> {

    private final AttendanceService service;
    private final HolidayResponse existing;
    private final DatePicker date = new DatePicker();
    private final TextField name = Forms.text("e.g. Independence Day");
    private final ComboBox<HolidayType> type = Forms.enumCombo(List.of(HolidayType.values()));

    HolidayDialog(Window owner, AttendanceService service, HolidayResponse existing) {
        super(owner, existing == null ? "New holiday" : "Edit holiday", "Save holiday");
        this.service = service;
        this.existing = existing;
        date.setPromptText("MM/DD/YYYY");
        if (existing != null) {
            date.setValue(existing.date());
            name.setText(existing.name());
            type.setValue(existing.type());
        }
        GridPane grid = Forms.grid();
        Forms.add(grid, 0, 0, "Date", date);
        Forms.add(grid, 0, 1, "Type", type);
        Forms.wide(grid, 1, "Name", name);
        Label hint = new Label("Enter holidays as declared for the year by presidential proclamation. "
                + "Regular and special non-working holidays are not counted as absences. A special working "
                + "holiday is an ordinary work day.");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        grid.add(hint, 0, 2, 4, 1);
        setForm(grid, false);
    }

    @Override
    protected FxAsync.Work<HolidayResponse> submit() {
        HolidayRequest request = new HolidayRequest(
                Forms.required(Forms.date(date), "Enter the date."),
                Forms.required(Forms.read(name), "Enter the name."),
                Forms.required(type.getValue(), "Select the holiday type."),
                existing == null ? null : existing.version());
        return () -> service.saveHoliday(existing == null ? null : existing.id(), request);
    }
}
