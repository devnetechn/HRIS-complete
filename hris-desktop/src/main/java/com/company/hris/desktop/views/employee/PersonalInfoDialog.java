package com.company.hris.desktop.views.employee;

import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.employee.EmployeeDetailResponse;
import com.company.hris.contracts.employee.PersonalInfoRequest;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.EmployeeService;
import com.company.hris.desktop.util.FxAsync;

class PersonalInfoDialog extends FormDialog<EmployeeDetailResponse> {

    private final EmployeeService service;
    private final EmployeeDetailResponse employee;
    private final PersonalInfoForm form = new PersonalInfoForm();

    PersonalInfoDialog(Window owner, EmployeeService service, EmployeeDetailResponse employee) {
        super(owner, "Edit personal information", "Save");
        this.service = service;
        this.employee = employee;
        form.fill(employee);
        GridPane grid = Forms.grid();
        form.addTo(grid, 0);
        setForm(grid, false);
    }

    @Override
    protected FxAsync.Work<EmployeeDetailResponse> submit() {
        PersonalInfoRequest request = form.read(employee.version());
        return () -> service.updatePersonal(employee.id(), request);
    }
}
