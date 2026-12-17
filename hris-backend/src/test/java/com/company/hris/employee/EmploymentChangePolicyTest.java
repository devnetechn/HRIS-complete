package com.company.hris.employee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Field;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.contracts.employee.CivilStatus;
import com.company.hris.contracts.employee.EmploymentChangeType;
import com.company.hris.contracts.employee.EmploymentStatus;
import com.company.hris.contracts.employee.EmploymentType;
import com.company.hris.contracts.employee.Sex;
import com.company.hris.employee.domain.Department;
import com.company.hris.employee.domain.Employee;
import com.company.hris.employee.domain.EmploymentChangePolicy;
import com.company.hris.employee.domain.EmploymentChangePolicy.Change;
import com.company.hris.employee.domain.EmploymentDetails;
import com.company.hris.employee.domain.PersonalInfo;
import com.company.hris.employee.domain.Position;

class EmploymentChangePolicyTest {

    private static final LocalDate HIRED = LocalDate.of(2025, 1, 6);
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 16);

    private Department operations;
    private Position clerk;
    private Position supervisorPosition;
    private Employee employee;

    @BeforeEach
    void setUp() {
        operations = withId(new Department("OPS", "Operations", null));
        clerk = withId(new Position(operations, "Clerk", null));
        supervisorPosition = withId(new Position(operations, "Supervisor", null));
        employee = newEmployee("EMP-00001", EmploymentType.PROBATIONARY);
    }

    @Test
    void promotionMovesToNewPosition() {
        apply(change(EmploymentChangeType.PROMOTION, LocalDate.of(2026, 6, 1)).position(supervisorPosition).build());
        assertThat(details().getPosition()).isSameAs(supervisorPosition);
    }

    @Test
    void promotionToSamePositionIsRejected() {
        assertRule(change(EmploymentChangeType.PROMOTION, TODAY).position(clerk).build(), "already holds");
    }

    @Test
    void regularizationSetsTypeAndDate() {
        apply(change(EmploymentChangeType.REGULARIZATION, LocalDate.of(2025, 7, 6)).build());
        assertThat(details().getEmploymentType()).isEqualTo(EmploymentType.REGULAR);
        assertThat(details().getRegularizationDate()).isEqualTo(LocalDate.of(2025, 7, 6));
        assertRule(change(EmploymentChangeType.REGULARIZATION, TODAY).build(), "already regular");
    }

    @Test
    void separationRequiresSeparationStatusAndReason() {
        assertRule(change(EmploymentChangeType.SEPARATION, TODAY).status(EmploymentStatus.RESIGNED).build(), "reason");
        assertRule(change(EmploymentChangeType.SEPARATION, TODAY).status(EmploymentStatus.SUSPENDED).remarks("x").build(),
                "not a separation status");

        apply(change(EmploymentChangeType.SEPARATION, TODAY).status(EmploymentStatus.RESIGNED).remarks("Personal").build());
        assertThat(details().getEmploymentStatus()).isEqualTo(EmploymentStatus.RESIGNED);
        assertThat(details().getSeparationDate()).isEqualTo(TODAY);
    }

    @Test
    void separatedEmployeeCanOnlyBeRehiredAfterSeparationDate() {
        LocalDate separated = LocalDate.of(2026, 3, 31);
        apply(change(EmploymentChangeType.SEPARATION, separated).status(EmploymentStatus.RESIGNED).remarks("Moved").build());

        assertRule(change(EmploymentChangeType.PROMOTION, TODAY).position(supervisorPosition).build(), "separated");
        assertRule(change(EmploymentChangeType.REHIRE, separated).employmentType(EmploymentType.PROBATIONARY).build(),
                "after the separation date");

        apply(change(EmploymentChangeType.REHIRE, TODAY).employmentType(EmploymentType.PROBATIONARY).build(), separated);
        assertThat(details().getEmploymentStatus()).isEqualTo(EmploymentStatus.ACTIVE);
        assertThat(details().getHireDate()).isEqualTo(TODAY);
        assertThat(details().getSeparationDate()).isNull();
    }

    @Test
    void suspensionAndReinstatement() {
        assertRule(change(EmploymentChangeType.REINSTATEMENT, TODAY).build(), "suspended or inactive");
        apply(change(EmploymentChangeType.SUSPENSION, TODAY).remarks("Investigation").build());
        assertThat(details().getEmploymentStatus()).isEqualTo(EmploymentStatus.SUSPENDED);
        apply(change(EmploymentChangeType.REINSTATEMENT, TODAY).build());
        assertThat(details().getEmploymentStatus()).isEqualTo(EmploymentStatus.ACTIVE);
    }

    @Test
    void datesMustBeWithinEmploymentAndInOrder() {
        assertRule(change(EmploymentChangeType.SUSPENSION, TODAY.plusDays(1)).remarks("x").build(), "future");
        assertRule(change(EmploymentChangeType.SUSPENSION, HIRED.minusDays(1)).remarks("x").build(), "before the hire date");
        assertThatThrownBy(() -> EmploymentChangePolicy.apply(details(),
                change(EmploymentChangeType.SUSPENSION, LocalDate.of(2026, 1, 1)).remarks("x").build(), TODAY,
                LocalDate.of(2026, 2, 1)))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("latest recorded change");
    }

    @Test
    void inactivePositionCannotBeAssigned() {
        supervisorPosition.update("Supervisor", null, false);
        assertRule(change(EmploymentChangeType.TRANSFER, TODAY).position(supervisorPosition).build(), "inactive");
    }

    @Test
    void supervisorRulesPreventSelfLoopsAndSeparatedSupervisors() {
        Employee manager = newEmployee("EMP-00002", EmploymentType.REGULAR);
        assertRule(change(EmploymentChangeType.SUPERVISOR_CHANGE, TODAY).supervisor(employee).build(), "own supervisor");

        apply(change(EmploymentChangeType.SUPERVISOR_CHANGE, TODAY).supervisor(manager).build());
        assertThat(details().getSupervisor()).isSameAs(manager);

        // manager reporting to employee would close a loop
        assertThatThrownBy(() -> EmploymentChangePolicy.validateSupervisor(manager, employee))
                .hasMessageContaining("reporting loop");

        EmploymentChangePolicy.apply(manager.getEmployment(),
                change(EmploymentChangeType.SEPARATION, TODAY).status(EmploymentStatus.TERMINATED).remarks("x").build(),
                TODAY, null);
        assertThatThrownBy(() -> EmploymentChangePolicy.validateSupervisor(newEmployee("EMP-3", EmploymentType.REGULAR), manager))
                .hasMessageContaining("no longer employed");
    }

    private void apply(Change change) {
        apply(change, null);
    }

    private void apply(Change change, LocalDate latest) {
        EmploymentChangePolicy.apply(details(), change, TODAY, latest);
    }

    private void assertRule(Change change, String message) {
        assertThatThrownBy(() -> apply(change)).isInstanceOf(BusinessRuleException.class).hasMessageContaining(message);
    }

    private EmploymentDetails details() {
        return employee.getEmployment();
    }

    private Employee newEmployee(String number, EmploymentType type) {
        Employee e = withId(new Employee(number, new PersonalInfo("Juan", null, "Dela Cruz", null,
                LocalDate.of(1990, 5, 1), Sex.MALE, CivilStatus.SINGLE, null, null, null, null, null, null, null, null),
                null));
        e.attachEmployment(new EmploymentDetails(e, operations, clerk, null, type, HIRED));
        return e;
    }

    private static <T> T withId(T entity) {
        try {
            Field id = entity.getClass().getDeclaredField("id");
            id.setAccessible(true);
            id.set(entity, UUID.randomUUID());
            return entity;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ChangeBuilder change(EmploymentChangeType type, LocalDate date) {
        return new ChangeBuilder(type, date);
    }

    private static final class ChangeBuilder {
        private final EmploymentChangeType type;
        private final LocalDate date;
        private Position position;
        private EmploymentType employmentType;
        private EmploymentStatus status;
        private Employee supervisor;
        private boolean supervisorChanged;
        private String remarks;

        ChangeBuilder(EmploymentChangeType type, LocalDate date) {
            this.type = type;
            this.date = date;
        }

        ChangeBuilder position(Position value) { position = value; return this; }
        ChangeBuilder employmentType(EmploymentType value) { employmentType = value; return this; }
        ChangeBuilder status(EmploymentStatus value) { status = value; return this; }
        ChangeBuilder remarks(String value) { remarks = value; return this; }
        ChangeBuilder supervisor(Employee value) { supervisor = value; supervisorChanged = true; return this; }

        Change build() {
            return new Change(type, date, position, employmentType, status, supervisor, supervisorChanged, remarks);
        }
    }
}
