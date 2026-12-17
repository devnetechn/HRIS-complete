package com.company.hris.desktop.components;

import javafx.scene.control.Label;

import com.company.hris.contracts.employee.EmploymentStatus;
import com.company.hris.desktop.util.Format;

/** Small coloured label for employment status. */
public class StatusBadge extends Label {

    public StatusBadge() {
        getStyleClass().add("badge");
    }

    public void setStatus(EmploymentStatus status) {
        getStyleClass().removeIf(style -> style.startsWith("badge-"));
        setText(Format.label(status));
        if (status == null) {
            return;
        }
        getStyleClass().add(switch (status) {
            case ACTIVE -> "badge-success";
            case SUSPENDED, INACTIVE -> "badge-warning";
            default -> "badge-neutral";
        });
    }

    public void setPayrollStatus(com.company.hris.contracts.payroll.PayrollStatus status) {
        getStyleClass().removeIf(style -> style.startsWith("badge-"));
        setText(Format.label(status));
        if (status == null) {
            return;
        }
        getStyleClass().add(switch (status) {
            case FINALIZED -> "badge-success";
            case SUBMITTED, APPROVED -> "badge-info";
            case DRAFT -> "badge-warning";
            case CANCELLED -> "badge-neutral";
        });
    }
}
