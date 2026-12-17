package com.company.hris.employee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.employee.domain.GovernmentIdType;

class GovernmentIdTypeTest {

    @Test
    void normalizesAndFormatsEachType() {
        assertThat(GovernmentIdType.SSS.normalize(" 34-1234567-8 ")).isEqualTo("3412345678");
        assertThat(GovernmentIdType.SSS.format("3412345678")).isEqualTo("34-1234567-8");
        assertThat(GovernmentIdType.PHILHEALTH.format("123456789012")).isEqualTo("12-345678901-2");
        assertThat(GovernmentIdType.PAGIBIG.format("123456789012")).isEqualTo("1234-5678-9012");
        assertThat(GovernmentIdType.TIN.format("123456789")).isEqualTo("123-456-789");
        assertThat(GovernmentIdType.TIN.format("123456789000")).isEqualTo("123-456-789-000");
        assertThat(GovernmentIdType.TIN.format("12345678900000")).isEqualTo("123-456-789-00000");
    }

    @Test
    void masksAllButLastFourDigits() {
        assertThat(GovernmentIdType.SSS.mask("3412345678")).isEqualTo("••-••••567-8");
        assertThat(GovernmentIdType.PAGIBIG.mask("123456789012")).isEqualTo("••••-••••-9012");
        assertThat(GovernmentIdType.TIN.mask(null)).isNull();
    }

    @Test
    void blankMeansNoValue() {
        assertThat(GovernmentIdType.TIN.normalize("  ")).isNull();
        assertThat(GovernmentIdType.TIN.normalize(null)).isNull();
    }

    @Test
    void rejectsWrongLengthLettersAndRepeatedDigits() {
        assertThatThrownBy(() -> GovernmentIdType.SSS.normalize("12345")).isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("10 digits");
        assertThatThrownBy(() -> GovernmentIdType.TIN.normalize("1234567890")).hasMessageContaining("9, 12 or 14");
        assertThatThrownBy(() -> GovernmentIdType.PHILHEALTH.normalize("12-ABC")).hasMessageContaining("only digits");
        assertThatThrownBy(() -> GovernmentIdType.PAGIBIG.normalize("0000-0000-0000")).hasMessageContaining("not a valid");
    }
}
