package com.company.hris.desktop.views.leave;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.leave.BulkLeaveCreditRequest;
import com.company.hris.contracts.leave.LeaveCreditRequest;
import com.company.hris.contracts.leave.LeaveTypeResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.LeaveService;
import com.company.hris.desktop.util.FxAsync;

/**
 * Either an adjustment of one employee's credits (positive or negative), or the yearly credit for
 * every current employee. Returns a short summary of what was saved.
 */
class CreditDialog extends FormDialog<String> {

    private final LeaveService service;
    private final UUID employeeId;
    private final ComboBox<LeaveTypeResponse> type;
    private final ComboBox<Integer> year;
    private final TextField days = Forms.text("");
    private final TextField reason;

    /** @param employeeId null for the yearly credit of all current employees */
    CreditDialog(Window owner, LeaveService service, UUID employeeId, String employeeName,
                 List<LeaveTypeResponse> types, List<Integer> years, int selectedYear) {
        super(owner, employeeId == null ? "Give yearly credits" : "Adjust leave credits",
                employeeId == null ? "Give credits" : "Save adjustment");
        this.service = service;
        this.employeeId = employeeId;
        type = Forms.combo(types, t -> t.code() + "  " + t.name());
        if (types.size() == 1) {
            type.setValue(types.getFirst());
        }
        year = Forms.combo(years, String::valueOf);
        year.setValue(selectedYear);
        days.setPromptText(employeeId == null ? "e.g. 5" : "e.g. 5 to add, -1 to remove");
        reason = Forms.text(employeeId == null ? "e.g. 2026 service incentive leave" : "e.g. Opening balance");

        GridPane grid = Forms.grid();
        int row = 0;
        if (employeeId != null) {
            Forms.wide(grid, row++, "Employee", Forms.value(employeeName));
        }
        Forms.wide(grid, row++, "Leave type", type);
        Forms.add(grid, row, 0, "Year", year);
        Forms.add(grid, row++, 1, "Days", days);
        Forms.wide(grid, row++, "Reason", reason);
        Label hint = new Label(employeeId == null
                ? "Every active or suspended employee who has not received this year's credit for the type gets "
                + "it now; employees who already have it are skipped. Use an adjustment to change one employee."
                : "Adjustments are kept in the credit history and cannot be edited or deleted. To correct one, "
                + "add an opposite adjustment.");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        grid.add(hint, 0, row, 4, 1);
        setForm(grid, false);
    }

    @Override
    protected FxAsync.Work<String> submit() {
        LeaveTypeResponse selected = Forms.required(type.getValue(), "Choose the leave type.");
        int chosenYear = Forms.required(year.getValue(), "Choose the year.");
        String text = Forms.required(Forms.read(reason), "Enter the reason.");
        BigDecimal amount = parseDays(Forms.required(Forms.read(days), "Enter the number of days."));
        if (employeeId == null) {
            if (amount.signum() <= 0) {
                throw new IllegalArgumentException("Enter a positive number of days.");
            }
            BulkLeaveCreditRequest request = new BulkLeaveCreditRequest(selected.id(), chosenYear, amount, text);
            return () -> {
                var result = service.creditAll(request);
                return result.credited() + " employee(s) received " + selected.code() + " credits for " + chosenYear
                        + (result.skipped() == 0 ? "." : "; " + result.skipped() + " already had them.");
            };
        }
        if (amount.signum() == 0) {
            throw new IllegalArgumentException("Enter the days to add or remove.");
        }
        LeaveCreditRequest request = new LeaveCreditRequest(selected.id(), chosenYear, amount, text);
        return () -> {
            service.adjust(employeeId, request);
            return selected.code() + " credits adjusted by " + amount.stripTrailingZeros().toPlainString() + ".";
        };
    }

    static BigDecimal parseDays(String text) {
        try {
            BigDecimal value = new BigDecimal(text.trim());
            if (value.remainder(new BigDecimal("0.5")).signum() != 0) {
                throw new IllegalArgumentException("Use whole or half days, such as 5 or 2.5.");
            }
            if (value.abs().compareTo(new BigDecimal("999")) > 0) {
                throw new IllegalArgumentException("Enter 999 days or fewer.");
            }
            return value.setScale(1, java.math.RoundingMode.UNNECESSARY);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("\"" + text.trim() + "\" is not a number of days.");
        }
    }
}
