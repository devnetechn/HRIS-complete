package com.company.hris.desktop.views.employee;

import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.employee.EmployeeDetailResponse;
import com.company.hris.contracts.employee.GovernmentIdsRequest;
import com.company.hris.contracts.employee.GovernmentIdsResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.EmployeeService;
import com.company.hris.desktop.util.FxAsync;

/** Blank fields keep the stored number; "Remove" clears it. Stored numbers are never sent to this form. */
class GovernmentIdsDialog extends FormDialog<EmployeeDetailResponse> {

    private final EmployeeService service;
    private final EmployeeDetailResponse employee;
    private final Row tin;
    private final Row sss;
    private final Row philhealth;
    private final Row pagibig;

    GovernmentIdsDialog(Window owner, EmployeeService service, EmployeeDetailResponse employee) {
        super(owner, "Update government IDs", "Save");
        this.service = service;
        this.employee = employee;
        GovernmentIdsResponse current = employee.governmentIds();
        GridPane grid = Forms.grid();
        Label hint = new Label("Leave a field blank to keep the current number.");
        hint.getStyleClass().add("hint");
        grid.add(hint, 0, 0, 4, 1);
        tin = new Row(grid, 1, "TIN", current.tin(), "9, 12 or 14 digits");
        sss = new Row(grid, 2, "SSS", current.sss(), "10 digits");
        philhealth = new Row(grid, 3, "PhilHealth", current.philhealth(), "12 digits");
        pagibig = new Row(grid, 4, "Pag-IBIG MID", current.pagibig(), "12 digits");
        setForm(grid, false);
    }

    @Override
    protected FxAsync.Work<EmployeeDetailResponse> submit() {
        GovernmentIdsRequest request = new GovernmentIdsRequest(tin.value(), sss.value(), philhealth.value(),
                pagibig.value());
        return () -> service.updateGovernmentIds(employee.id(), request);
    }

    private static final class Row {
        private final TextField field;
        private final CheckBox remove = new CheckBox("Remove");

        Row(GridPane grid, int row, String label, String masked, String prompt) {
            field = Forms.text(masked == null ? prompt : "Current: " + masked);
            Forms.add(grid, row, 0, label, field);
            if (masked != null) {
                grid.add(remove, 2, row);
                remove.selectedProperty().addListener((obs, old, selected) -> {
                    field.setDisable(selected);
                    if (selected) {
                        field.clear();
                    }
                });
            }
        }

        /** null = keep, "" = remove, otherwise the new number. */
        String value() {
            if (remove.isSelected()) {
                return "";
            }
            return Forms.read(field);
        }
    }
}
