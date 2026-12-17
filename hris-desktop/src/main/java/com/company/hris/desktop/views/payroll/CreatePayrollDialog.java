package com.company.hris.desktop.views.payroll;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;

import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.payroll.ContributionPortion;
import com.company.hris.contracts.payroll.CreatePayrollRequest;
import com.company.hris.contracts.payroll.PayFrequency;
import com.company.hris.contracts.payroll.PayrollRunResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.PayrollService;
import com.company.hris.desktop.util.FxAsync;

/** Creates a payroll period and its draft run. Picking the start fills in the usual end, pay date and portion. */
class CreatePayrollDialog extends FormDialog<PayrollRunResponse> {

    private final PayrollService service;
    private final ComboBox<PayFrequency> frequency = Forms.combo(List.of(PayFrequency.values()), PayrollText::frequency);
    private final DatePicker start = new DatePicker();
    private final DatePicker end = new DatePicker();
    private final DatePicker payDate = new DatePicker();
    private final ComboBox<ContributionPortion> portion = Forms.combo(List.of(ContributionPortion.values()),
            PayrollText::portion);

    CreatePayrollDialog(Window owner, PayrollService service) {
        super(owner, "New payroll", "Create payroll");
        this.service = service;
        frequency.setValue(PayFrequency.SEMI_MONTHLY);
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Manila"));
        start.setValue(today.getDayOfMonth() <= 15 ? today.withDayOfMonth(1) : today.withDayOfMonth(16));
        fillFromStart();
        frequency.valueProperty().addListener((obs, old, value) -> fillFromStart());
        start.valueProperty().addListener((obs, old, value) -> fillFromStart());
        frequency.setMaxWidth(Double.MAX_VALUE);
        portion.setMaxWidth(Double.MAX_VALUE);

        GridPane grid = Forms.grid();
        Forms.add(grid, 0, 0, "Pay frequency", frequency);
        Forms.add(grid, 0, 1, "Pay date", payDate);
        Forms.add(grid, 1, 0, "First day", start);
        Forms.add(grid, 1, 1, "Last day", end);
        Forms.wide(grid, 2, "Contributions", portion);
        Label hint = new Label("SSS, PhilHealth and Pag-IBIG are monthly. Semi-monthly payrolls usually deduct half "
                + "on the first cutoff and the rest on the second; the rest is what the month still lacks after "
                + "the month's finalized payrolls. The payroll is computed from the time records of these dates.");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        grid.add(hint, 0, 3, 4, 1);
        setForm(grid, false);
    }

    private void fillFromStart() {
        LocalDate first = start.getValue();
        if (first == null || frequency.getValue() == null) {
            return;
        }
        LocalDate last = switch (frequency.getValue()) {
            case WEEKLY -> first.plusDays(6);
            case SEMI_MONTHLY -> first.getDayOfMonth() <= 15 ? first.plusDays(14)
                    : YearMonth.from(first).atEndOfMonth();
            case MONTHLY -> first.plusMonths(1).minusDays(1);
        };
        end.setValue(last);
        payDate.setValue(last);
        portion.setValue(switch (frequency.getValue()) {
            case WEEKLY -> ContributionPortion.NONE;
            case SEMI_MONTHLY -> first.getDayOfMonth() <= 15 ? ContributionPortion.HALF : ContributionPortion.REMAINDER;
            case MONTHLY -> ContributionPortion.REMAINDER;
        });
    }

    @Override
    protected FxAsync.Work<PayrollRunResponse> submit() {
        CreatePayrollRequest request = new CreatePayrollRequest(
                Forms.required(frequency.getValue(), "Choose the pay frequency."),
                Forms.required(Forms.date(start), "Enter the first day."),
                Forms.required(Forms.date(end), "Enter the last day."),
                Forms.required(Forms.date(payDate), "Enter the pay date."),
                Forms.required(portion.getValue(), "Choose the contributions to deduct."));
        return () -> service.create(request);
    }
}
