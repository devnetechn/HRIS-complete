package com.company.hris.desktop.views.employee;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.employee.EmployeeDetailResponse;
import com.company.hris.contracts.employee.EmploymentChangeRequest;
import com.company.hris.contracts.employee.EmploymentChangeType;
import com.company.hris.contracts.employee.EmploymentStatus;
import com.company.hris.contracts.employee.EmploymentType;
import com.company.hris.contracts.org.DepartmentResponse;
import com.company.hris.contracts.org.PositionResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.EmployeeService;
import com.company.hris.desktop.util.FxAsync;

/** Records one dated employment change. Fields shown depend on the type of change. */
class EmploymentChangeDialog extends FormDialog<EmployeeDetailResponse> {

    private final EmployeeService service;
    private final EmployeeDetailResponse employee;
    private final ComboBox<EmploymentChangeType> changeType;
    private final DatePicker effectiveDate = new DatePicker(LocalDate.now());
    private final PositionPicker position;
    private final ComboBox<EmploymentType> employmentType = Forms.enumCombo(List.of(EmploymentType.values()));
    private final ComboBox<EmploymentStatus> separationType = Forms.enumCombo(
            Arrays.stream(EmploymentStatus.values()).filter(EmploymentStatus::isSeparated).toList());
    private final SupervisorField supervisor;
    private final TextArea remarks = Forms.area("Reason or reference (required for suspension and separation)");
    private final GridPane grid = Forms.grid();
    private final Label hint = new Label();

    EmploymentChangeDialog(Window owner, EmployeeService service, EmployeeDetailResponse employee,
                           List<DepartmentResponse> departments, List<PositionResponse> positions) {
        super(owner, "Record employment change", "Record change");
        this.service = service;
        this.employee = employee;
        this.position = new PositionPicker(departments, positions);
        this.supervisor = new SupervisorField(service, employee.id());
        boolean separated = employee.employment().employmentStatus().isSeparated();
        List<EmploymentChangeType> types = separated ? List.of(EmploymentChangeType.REHIRE)
                : Arrays.stream(EmploymentChangeType.values())
                        .filter(t -> t != EmploymentChangeType.HIRED && t != EmploymentChangeType.REHIRE).toList();
        changeType = Forms.enumCombo(types);
        changeType.valueProperty().addListener((obs, old, type) -> layout(type));
        effectiveDate.setPromptText("MM/DD/YYYY");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        if (employee.employment().supervisorId() != null) {
            supervisor.set(employee.employment().supervisorId(), employee.employment().supervisorName());
        }
        changeType.setValue(types.getFirst());
        setForm(grid, false);
    }

    private void layout(EmploymentChangeType type) {
        grid.getChildren().clear();
        int row = 0;
        Forms.add(grid, row, 0, "Change", changeType);
        Forms.add(grid, row++, 1, "Effective date", effectiveDate);
        switch (type) {
            case TRANSFER, PROMOTION -> {
                Forms.add(grid, row, 0, "Department", position.department());
                Forms.add(grid, row++, 1, "New position", position.position());
                hint.setText(type == EmploymentChangeType.PROMOTION
                        ? "Record the new pay rate separately in the Compensation tab."
                        : "Moves the employee to another position.");
            }
            case EMPLOYMENT_TYPE_CHANGE -> {
                Forms.add(grid, row++, 0, "New type", employmentType);
                hint.setText("Use Regularization when a probationary employee becomes regular.");
            }
            case REGULARIZATION -> hint.setText("Sets the employment type to Regular from the effective date.");
            case SUSPENSION -> hint.setText("The employee stays on record with status Suspended until reinstated.");
            case REINSTATEMENT -> hint.setText("Returns a suspended or inactive employee to Active.");
            case SEPARATION -> {
                Forms.add(grid, row++, 0, "Separation type", separationType);
                hint.setText("The effective date is the last day of employment. The record is kept; it is never "
                        + "deleted.");
            }
            case REHIRE -> {
                Forms.add(grid, row, 0, "Employment type", employmentType);
                row++;
                Forms.add(grid, row, 0, "Department", position.department());
                Forms.add(grid, row++, 1, "Position", position.position());
                hint.setText("The position is optional; leave it empty to keep the previous one.");
            }
            case SUPERVISOR_CHANGE -> {
                Forms.wide(grid, row++, "Supervisor", supervisor);
                hint.setText("Clear the supervisor to record that the employee has none.");
            }
            case HIRED -> hint.setText("");
        }
        Forms.wide(grid, row++, "Remarks", remarks);
        grid.add(hint, 1, row, 3, 1);
        if (getDialogPane().getScene() != null) {
            getDialogPane().getScene().getWindow().sizeToScene();
        }
    }

    @Override
    protected FxAsync.Work<EmployeeDetailResponse> submit() {
        EmploymentChangeType type = Forms.required(changeType.getValue(), "Select the change.");
        LocalDate date = Forms.required(PersonalInfoForm.readDate(effectiveDate), "Enter the effective date.");
        PositionResponse newPosition = null;
        EmploymentType newType = null;
        EmploymentStatus status = null;
        java.util.UUID supervisorId = null;
        switch (type) {
            case TRANSFER, PROMOTION -> newPosition = Forms.required(position.selected(), "Select the new position.");
            case EMPLOYMENT_TYPE_CHANGE -> newType = Forms.required(employmentType.getValue(),
                    "Select the new employment type.");
            case SEPARATION -> status = Forms.required(separationType.getValue(), "Select the separation type.");
            case REHIRE -> {
                newType = Forms.required(employmentType.getValue(), "Select the employment type.");
                newPosition = position.selected();
            }
            case SUPERVISOR_CHANGE -> supervisorId = supervisor.supervisorId();
            default -> {
            }
        }
        EmploymentChangeRequest request = new EmploymentChangeRequest(type, date,
                newPosition == null ? null : newPosition.departmentId(), newPosition == null ? null : newPosition.id(),
                newType, status, supervisorId, Forms.read(remarks), employee.version());
        return () -> service.changeEmployment(employee.id(), request);
    }
}
