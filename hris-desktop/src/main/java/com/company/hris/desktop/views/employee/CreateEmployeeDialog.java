package com.company.hris.desktop.views.employee;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.employee.CompensationRateRequest;
import com.company.hris.contracts.employee.CreateEmployeeRequest;
import com.company.hris.contracts.employee.EmployeeDetailResponse;
import com.company.hris.contracts.employee.EmploymentInfoRequest;
import com.company.hris.contracts.employee.EmploymentType;
import com.company.hris.contracts.employee.GovernmentIdsRequest;
import com.company.hris.contracts.employee.RateType;
import com.company.hris.contracts.org.DepartmentResponse;
import com.company.hris.contracts.org.PositionResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.EmployeeService;
import com.company.hris.desktop.util.FxAsync;

class CreateEmployeeDialog extends FormDialog<EmployeeDetailResponse> {

    private final EmployeeService service;
    private final boolean withSalary;
    private final TextField employeeNumber = Forms.text("Auto-assigned if blank");
    private final PersonalInfoForm personal = new PersonalInfoForm();
    private final DatePicker hireDate = new DatePicker();
    private final PositionPicker position;
    private final ComboBox<EmploymentType> employmentType = Forms.enumCombo(List.of(EmploymentType.values()));
    private final SupervisorField supervisor;
    private final TextField tin = Forms.text("9, 12 or 14 digits");
    private final TextField sss = Forms.text("10 digits");
    private final TextField philhealth = Forms.text("12 digits");
    private final TextField pagibig = Forms.text("12 digits");
    private final ComboBox<RateType> rateType = Forms.enumCombo(List.of(RateType.values()));
    private final TextField amount = Forms.text("e.g. 18000.00");

    CreateEmployeeDialog(Window owner, EmployeeService service, List<DepartmentResponse> departments,
                         List<PositionResponse> positions, boolean withSalary) {
        super(owner, "New employee", "Create employee");
        this.service = service;
        this.withSalary = withSalary;
        this.position = new PositionPicker(departments, positions);
        this.supervisor = new SupervisorField(service, null);
        hireDate.setPromptText("MM/DD/YYYY");
        employmentType.setValue(EmploymentType.PROBATIONARY);
        rateType.setValue(RateType.MONTHLY);

        GridPane grid = Forms.grid();
        int row = 0;
        Forms.add(grid, row++, 0, "Employee no.", employeeNumber);
        grid.add(Forms.section("Personal information"), 0, row++, 4, 1);
        row = personal.addTo(grid, row);
        grid.add(Forms.section("Employment"), 0, row++, 4, 1);
        Forms.add(grid, row, 0, "Department", position.department());
        Forms.add(grid, row++, 1, "Position", position.position());
        Forms.add(grid, row, 0, "Hire date", hireDate);
        Forms.add(grid, row++, 1, "Employment type", employmentType);
        Forms.wide(grid, row++, "Supervisor", supervisor);
        grid.add(Forms.section("Government IDs (optional)"), 0, row++, 4, 1);
        Forms.add(grid, row, 0, "TIN", tin);
        Forms.add(grid, row++, 1, "SSS", sss);
        Forms.add(grid, row, 0, "PhilHealth", philhealth);
        Forms.add(grid, row++, 1, "Pag-IBIG MID", pagibig);
        if (withSalary) {
            grid.add(Forms.section("Starting pay (optional)"), 0, row++, 4, 1);
            Forms.add(grid, row, 0, "Rate type", rateType);
            Forms.add(grid, row++, 1, "Amount (PHP)", amount);
            Label hint = new Label("The starting rate takes effect on the hire date. Later changes are recorded in the "
                    + "employee's Compensation tab.");
            hint.getStyleClass().add("hint");
            hint.setWrapText(true);
            grid.add(hint, 0, row++, 4, 1);
        }
        setForm(grid, true);
    }

    @Override
    protected FxAsync.Work<EmployeeDetailResponse> submit() {
        var personalInfo = personal.read(null);
        LocalDate hired = Forms.required(PersonalInfoForm.readDate(hireDate), "Enter the hire date.");
        PositionResponse selected = Forms.required(position.selected(), "Select the department and position.");
        EmploymentInfoRequest employment = new EmploymentInfoRequest(hired, selected.departmentId(), selected.id(),
                Forms.required(employmentType.getValue(), "Select the employment type."), supervisor.supervisorId());
        GovernmentIdsRequest ids = new GovernmentIdsRequest(Forms.read(tin), Forms.read(sss), Forms.read(philhealth),
                Forms.read(pagibig));
        CompensationRateRequest rate = null;
        if (withSalary && Forms.read(amount) != null) {
            rate = new CompensationRateRequest(rateType.getValue(), parseAmount(Forms.read(amount)), hired,
                    "Starting rate");
        }
        CreateEmployeeRequest request = new CreateEmployeeRequest(Forms.read(employeeNumber), personalInfo, employment,
                ids, rate);
        return () -> service.create(request);
    }

    static BigDecimal parseAmount(String text) {
        try {
            BigDecimal value = new BigDecimal(text.replace(",", "").replace("PHP", "").trim());
            if (value.signum() <= 0 || value.scale() > 2) {
                throw new NumberFormatException();
            }
            return value;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Enter the amount as a positive number with at most 2 decimals.");
        }
    }
}
