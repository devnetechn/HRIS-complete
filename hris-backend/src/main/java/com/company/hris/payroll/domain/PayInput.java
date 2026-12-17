package com.company.hris.payroll.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.company.hris.contracts.attendance.DtrDayResponse;
import com.company.hris.contracts.employee.RateType;
import com.company.hris.contracts.payroll.ContributionPortion;
import com.company.hris.contracts.payroll.ContributionType;
import com.company.hris.contracts.payroll.PayFrequency;
import com.company.hris.contracts.payroll.PayItemKind;

/**
 * Everything one employee's pay depends on.
 *
 * @param contributions    the tables effective for the period; needed unless {@code portion} is NONE
 * @param alreadyDeducted  contribution line codes (e.g. SSS_EE) to the amounts that finalized payrolls of
 *                         the same contribution month already deducted
 */
public record PayInput(PayRules rules, PayFrequency frequency, ContributionPortion portion, RateType rateType,
                       BigDecimal rateAmount, List<DtrDayResponse> days, List<Item> items, List<LoanDue> loans,
                       Map<ContributionType, ContributionSchedule> contributions, TaxSchedule tax,
                       Map<String, BigDecimal> alreadyDeducted) {

    /**
     * A recurring or one-time earning or deduction.
     *
     * @param code ALLOWANCE or DEDUCTION for recurring items, ADJUSTMENT for one-time items
     */
    public record Item(PayItemKind kind, String code, String label, BigDecimal amount, boolean taxable) {
    }

    /** An active loan: {@code balance} is what is still unpaid after finalized payrolls. */
    public record LoanDue(UUID loanId, String label, BigDecimal amortization, BigDecimal balance) {
    }
}
