package com.company.hris.desktop.views.payroll;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.company.hris.contracts.payroll.ContributionBracket;
import com.company.hris.contracts.payroll.TaxBracket;

class PayrollInputTest {

    @Test
    void readsContributionBracketsWithBlanksAndPercentages() {
        String csv = "\uFEFF# PhilHealth, verify against the current circular\n"
                + "lower_bound, upper_bound, employee_fixed, employer_fixed, ec_fixed, employee_rate, employer_rate, "
                + "base_floor, base_ceiling\n"
                + "0,,,,,2.5%,0.025,10000,100000\r\n\n";
        List<ContributionBracket> brackets = BracketCsv.contribution(csv);
        assertEquals(1, brackets.size());
        ContributionBracket b = brackets.getFirst();
        assertNull(b.upperBound());
        assertEquals(0, b.employeeFixed().signum());
        assertEquals(0, new BigDecimal("0.025").compareTo(b.employeeRate()));
        assertEquals(0, new BigDecimal("0.025").compareTo(b.employerRate()));
        assertEquals(0, new BigDecimal("100000").compareTo(b.baseCeiling()));
    }

    @Test
    void readsTaxBrackets() {
        List<TaxBracket> brackets = BracketCsv.tax(BracketCsv.TAX_HEADER + "\n0,10416.99,0,0,0\n"
                + "10417,16666.99,0,15%,10417\n16667,,937.50,0.20,16667\n");
        assertEquals(3, brackets.size());
        assertEquals(0, new BigDecimal("0.15").compareTo(brackets.get(1).rate()));
        assertNull(brackets.get(2).upperBound());
    }

    @Test
    void rejectsBadFiles() {
        assertTrue(assertThrows(IllegalArgumentException.class, () -> BracketCsv.tax("a,b\n1,2"))
                .getMessage().contains("header"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> BracketCsv.tax(BracketCsv.TAX_HEADER))
                .getMessage().contains("no brackets"));
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> BracketCsv.tax(BracketCsv.TAX_HEADER + "\n0,1,000,0\n")).getMessage().contains("columns"));
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> BracketCsv.tax(BracketCsv.TAX_HEADER + "\n0,\"10,416\",0,0,0\n")).getMessage()
                .contains("columns"));
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> BracketCsv.tax(BracketCsv.TAX_HEADER + "\n0,abc,0,0,0\n")).getMessage()
                .contains("Line 2"));
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> BracketCsv.tax(BracketCsv.TAX_HEADER + "\n,1,0,0,0\n")).getMessage().contains("empty"));
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> BracketCsv.tax(BracketCsv.TAX_HEADER + "\n0,-1,0,0,0\n")).getMessage()
                .contains("negative"));
    }

    @Test
    void parsesAmounts() {
        assertEquals(new BigDecimal("1500.50"), RunItemDialog.parseAmount("1,500.5"));
        assertEquals(new BigDecimal("2000.00"), RunItemDialog.parseAmount("2000"));
        assertThrows(IllegalArgumentException.class, () -> RunItemDialog.parseAmount("0"));
        assertThrows(IllegalArgumentException.class, () -> RunItemDialog.parseAmount("-5"));
        assertThrows(IllegalArgumentException.class, () -> RunItemDialog.parseAmount("1.005"));
        assertThrows(IllegalArgumentException.class, () -> RunItemDialog.parseAmount("ten"));
        assertThrows(IllegalArgumentException.class, () -> RunItemDialog.parseAmount(null));
    }
}
