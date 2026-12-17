package com.company.hris.desktop.views.employee;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.employee.CompensationRateRequest;
import com.company.hris.contracts.employee.CompensationRateResponse;
import com.company.hris.contracts.employee.RateType;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.EmployeeService;
import com.company.hris.desktop.util.FxAsync;

class CompensationRateDialog extends FormDialog<CompensationRateResponse> {

    private final EmployeeService service;
    private final UUID employeeId;
    private final ComboBox<RateType> rateType = Forms.enumCombo(List.of(RateType.values()));
    private final TextField amount = Forms.text("e.g. 21500.00");
    private final DatePicker effectiveFrom = new DatePicker();
    private final TextField reason = Forms.text("e.g. Annual salary review, Promotion");

    CompensationRateDialog(Window owner, EmployeeService service, UUID employeeId, RateType currentType) {
        super(owner, "Add pay rate", "Save rate");
        this.service = service;
        this.employeeId = employeeId;
        rateType.setValue(currentType == null ? RateType.MONTHLY : currentType);
        effectiveFrom.setPromptText("MM/DD/YYYY");
        GridPane grid = Forms.grid();
        Forms.add(grid, 0, 0, "Rate type", rateType);
        Forms.add(grid, 0, 1, "Amount (PHP)", amount);
        Forms.add(grid, 1, 0, "Effective from", effectiveFrom);
        Forms.wide(grid, 2, "Reason", reason);
        Label hint = new Label("The current rate ends the day before the new one starts. Saved rates cannot be "
                + "edited or deleted.");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        grid.add(hint, 0, 3, 4, 1);
        setForm(grid, false);
    }

    @Override
    protected FxAsync.Work<CompensationRateResponse> submit() {
        LocalDate from = Forms.required(PersonalInfoForm.readDate(effectiveFrom), "Enter the effective date.");
        CompensationRateRequest request = new CompensationRateRequest(
                Forms.required(rateType.getValue(), "Select the rate type."),
                CreateEmployeeDialog.parseAmount(Forms.required(Forms.read(amount), "Enter the amount.")),
                from, Forms.required(Forms.read(reason), "Enter the reason for the change."));
        return () -> service.addRate(employeeId, request);
    }
}
