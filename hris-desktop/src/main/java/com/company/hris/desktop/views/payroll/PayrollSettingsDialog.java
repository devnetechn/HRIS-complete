package com.company.hris.desktop.views.payroll;

import java.math.BigDecimal;

import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.payroll.PayrollSettingsRequest;
import com.company.hris.contracts.payroll.PayrollSettingsResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.PayrollService;
import com.company.hris.desktop.util.FxAsync;

/** Edits the company's payroll rules. Rates are multipliers of the hourly rate. */
class PayrollSettingsDialog extends FormDialog<PayrollSettingsResponse> {

    private final PayrollService service;
    private final PayrollSettingsResponse current;
    private final TextField workDays = Forms.text("e.g. 261, 313 or 365");
    private final TextField hours = Forms.text("8");
    private final TextField restDay = Forms.text("1.30");
    private final TextField special = Forms.text("1.30");
    private final TextField specialRest = Forms.text("1.50");
    private final TextField regular = Forms.text("2.00");
    private final TextField regularRest = Forms.text("2.60");
    private final TextField overtime = Forms.text("1.25");
    private final TextField overtimePremium = Forms.text("1.30");
    private final TextField night = Forms.text("0.10");
    private final CheckBox separateApprover = new CheckBox("Another user must approve a payroll its submitter sent");

    PayrollSettingsDialog(Window owner, PayrollService service, PayrollSettingsResponse current) {
        super(owner, "Payroll settings", "Save settings");
        this.service = service;
        this.current = current;
        workDays.setText(current.workDaysPerYear() == null ? "" : current.workDaysPerYear().toString());
        hours.setText(plain(current.hoursPerDay()));
        restDay.setText(plain(current.restDayRate()));
        special.setText(plain(current.specialHolidayRate()));
        specialRest.setText(plain(current.specialHolidayRestRate()));
        regular.setText(plain(current.regularHolidayRate()));
        regularRest.setText(plain(current.regularHolidayRestRate()));
        overtime.setText(plain(current.overtimeRate()));
        overtimePremium.setText(plain(current.overtimePremiumRate()));
        night.setText(plain(current.nightDifferentialRate()));
        separateApprover.setSelected(current.requireSeparateApprover());

        GridPane grid = Forms.grid();
        Forms.add(grid, 0, 0, "Work days per year", workDays);
        Forms.add(grid, 0, 1, "Hours per day", hours);
        Label factor = new Label("Daily rate = monthly rate x 12 / work days per year. Use the factor your company "
                + "applies: 261 (5 days a week), 313 (6 days a week) or 365 (paid every day of the year).");
        factor.getStyleClass().add("hint");
        factor.setWrapText(true);
        grid.add(factor, 0, 1, 4, 1);
        grid.add(Forms.section("Premium multipliers"), 0, 2, 4, 1);
        Forms.add(grid, 3, 0, "Rest day", restDay);
        Forms.add(grid, 3, 1, "Overtime", overtime);
        Forms.add(grid, 4, 0, "Special day", special);
        Forms.add(grid, 4, 1, "Special day on rest day", specialRest);
        Forms.add(grid, 5, 0, "Regular holiday", regular);
        Forms.add(grid, 5, 1, "Regular holiday on rest day", regularRest);
        Forms.add(grid, 6, 0, "Rest day or holiday OT", overtimePremium);
        Forms.add(grid, 6, 1, "Night differential", night);
        Label hint = new Label("The starting values are the Labor Code premiums. Overtime on a rest day or holiday "
                + "(rest day or holiday OT) is the day's multiplier times this premium. Night differential is a fraction (0.10 is 10%).");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        grid.add(hint, 0, 7, 4, 1);
        grid.add(separateApprover, 0, 8, 4, 1);
        setForm(grid, false);
        getDialogPane().setPrefWidth(800);
    }

    private static String plain(BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }

    private static BigDecimal number(TextField field, String name) {
        String text = Forms.required(Forms.read(field), "Enter the " + name + ".");
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("The " + name + " must be a number.");
        }
    }

    @Override
    protected FxAsync.Work<PayrollSettingsResponse> submit() {
        int days;
        try {
            days = Integer.parseInt(Forms.required(Forms.read(workDays), "Enter the work days per year."));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("The work days per year must be a whole number.");
        }
        PayrollSettingsRequest request = new PayrollSettingsRequest(days, number(hours, "hours per day"),
                number(restDay, "rest day rate"), number(special, "special day rate"),
                number(specialRest, "special day on rest day rate"), number(regular, "regular holiday rate"),
                number(regularRest, "regular holiday on rest day rate"), number(overtime, "overtime rate"),
                number(overtimePremium, "overtime premium"), number(night, "night differential"),
                separateApprover.isSelected(), current.version());
        return () -> service.saveSettings(request);
    }
}
