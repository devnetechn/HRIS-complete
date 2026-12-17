package com.company.hris.desktop.views.leave;

import java.util.List;

import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.stage.Window;

import com.company.hris.contracts.leave.LeaveCountBasis;
import com.company.hris.contracts.leave.LeaveTypeRequest;
import com.company.hris.contracts.leave.LeaveTypeResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.LeaveService;
import com.company.hris.desktop.util.FxAsync;

class LeaveTypeDialog extends FormDialog<LeaveTypeResponse> {

    private final LeaveService service;
    private final LeaveTypeResponse existing;
    private final TextField code = Forms.text("e.g. VL");
    private final TextField name = Forms.text("e.g. Vacation leave");
    private final ComboBox<LeaveCountBasis> basis = Forms.combo(List.of(LeaveCountBasis.values()),
            b -> b == LeaveCountBasis.WORK_DAYS ? "Work days only" : "Every calendar day");
    private final CheckBox paid = new CheckBox("Paid leave");
    private final CheckBox tracksBalance = new CheckBox("Uses credits (has a yearly balance)");
    private final CheckBox halfDay = new CheckBox("Can be filed as a half day");
    private final CheckBox active = new CheckBox("Active");

    LeaveTypeDialog(Window owner, LeaveService service, LeaveTypeResponse existing) {
        super(owner, existing == null ? "New leave type" : "Edit leave type", "Save leave type");
        this.service = service;
        this.existing = existing;
        basis.setValue(LeaveCountBasis.WORK_DAYS);
        paid.setSelected(true);
        tracksBalance.setSelected(true);
        active.setSelected(true);
        if (existing != null) {
            code.setText(existing.code());
            name.setText(existing.name());
            basis.setValue(existing.countBasis());
            paid.setSelected(existing.paid());
            tracksBalance.setSelected(existing.tracksBalance());
            halfDay.setSelected(existing.allowHalfDay());
            active.setSelected(existing.active());
        }
        boolean locked = existing != null && existing.inUse();
        code.setDisable(locked);
        basis.setDisable(locked);
        paid.setDisable(locked);
        tracksBalance.setDisable(locked);

        GridPane grid = Forms.grid();
        Forms.add(grid, 0, 0, "Code", code);
        Forms.add(grid, 0, 1, "Count", basis);
        Forms.wide(grid, 1, "Name", name);
        HBox flags = new HBox(18, paid, tracksBalance);
        Forms.wide(grid, 2, "Rules", flags);
        HBox options = new HBox(18, halfDay, active);
        Forms.wide(grid, 3, "Options", options);
        Label hint = new Label(locked
                ? "Leave has been filed or credited under this type, so its code, pay and counting rules are "
                + "fixed. To change them, create a new type and make this one inactive."
                : "Work-day types skip rest days and non-working holidays (vacation, sick, service incentive "
                + "leave). Calendar-day types count every day (maternity leave). A type without credits, such "
                + "as leave without pay, can be filed without a balance.");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        grid.add(hint, 0, 4, 4, 1);
        setForm(grid, false);
    }

    @Override
    protected FxAsync.Work<LeaveTypeResponse> submit() {
        LeaveTypeRequest request = new LeaveTypeRequest(
                Forms.required(Forms.read(code), "Enter the code."),
                Forms.required(Forms.read(name), "Enter the name."),
                paid.isSelected(), tracksBalance.isSelected(),
                Forms.required(basis.getValue(), "Choose how days are counted."),
                halfDay.isSelected(), active.isSelected(),
                existing == null ? null : existing.version());
        return () -> service.saveType(existing == null ? null : existing.id(), request);
    }
}
