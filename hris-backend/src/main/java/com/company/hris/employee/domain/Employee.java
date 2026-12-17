package com.company.hris.employee.domain;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import com.company.hris.contracts.employee.CivilStatus;
import com.company.hris.contracts.employee.Sex;

/**
 * Employee master record. Employees are never deleted; separation is an employment status so
 * attendance and payroll history keep a valid reference.
 */
@Entity
@Table(name = "employees")
public class Employee {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "employee_number", nullable = false, updatable = false)
    private String employeeNumber;

    @Column(name = "first_name", nullable = false)
    private String firstName;
    @Column(name = "middle_name")
    private String middleName;
    @Column(name = "last_name", nullable = false)
    private String lastName;
    private String suffix;

    @Column(name = "birth_date", nullable = false)
    private LocalDate birthDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Sex sex;

    @Enumerated(EnumType.STRING)
    @Column(name = "civil_status", nullable = false)
    private CivilStatus civilStatus;

    private String nationality;
    private String email;
    @Column(name = "mobile_number")
    private String mobileNumber;
    @Column(name = "phone_number")
    private String phoneNumber;
    @Column(name = "address_line")
    private String addressLine;
    private String city;
    private String province;
    @Column(name = "postal_code")
    private String postalCode;

    @Column(name = "tin_encrypted")
    private String tinEncrypted;
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "tin_index", length = 64)
    private String tinIndex;
    @Column(name = "sss_encrypted")
    private String sssEncrypted;
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "sss_index", length = 64)
    private String sssIndex;
    @Column(name = "philhealth_encrypted")
    private String philhealthEncrypted;
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "philhealth_index", length = 64)
    private String philhealthIndex;
    @Column(name = "pagibig_encrypted")
    private String pagibigEncrypted;
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "pagibig_index", length = 64)
    private String pagibigIndex;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Version
    private Long version;

    @OneToOne(mappedBy = "employee", cascade = CascadeType.PERSIST, optional = false)
    private EmploymentDetails employment;

    protected Employee() {
    }

    public Employee(String employeeNumber, PersonalInfo personal, UUID createdBy) {
        this.employeeNumber = employeeNumber;
        this.createdBy = createdBy;
        updatePersonalInfo(personal);
    }

    public void attachEmployment(EmploymentDetails details) {
        this.employment = details;
    }

    public void updatePersonalInfo(PersonalInfo info) {
        this.firstName = info.firstName();
        this.middleName = info.middleName();
        this.lastName = info.lastName();
        this.suffix = info.suffix();
        this.birthDate = info.birthDate();
        this.sex = info.sex();
        this.civilStatus = info.civilStatus();
        this.nationality = info.nationality();
        this.email = info.email();
        this.mobileNumber = info.mobileNumber();
        this.phoneNumber = info.phoneNumber();
        this.addressLine = info.addressLine();
        this.city = info.city();
        this.province = info.province();
        this.postalCode = info.postalCode();
    }

    public PersonalInfo personalInfo() {
        return new PersonalInfo(firstName, middleName, lastName, suffix, birthDate, sex, civilStatus, nationality,
                email, mobileNumber, phoneNumber, addressLine, city, province, postalCode);
    }

    public void setGovernmentId(GovernmentIdType type, String encrypted, String blindIndex) {
        switch (type) {
            case TIN -> { tinEncrypted = encrypted; tinIndex = blindIndex; }
            case SSS -> { sssEncrypted = encrypted; sssIndex = blindIndex; }
            case PHILHEALTH -> { philhealthEncrypted = encrypted; philhealthIndex = blindIndex; }
            case PAGIBIG -> { pagibigEncrypted = encrypted; pagibigIndex = blindIndex; }
        }
    }

    public String encryptedGovernmentId(GovernmentIdType type) {
        return switch (type) {
            case TIN -> tinEncrypted;
            case SSS -> sssEncrypted;
            case PHILHEALTH -> philhealthEncrypted;
            case PAGIBIG -> pagibigEncrypted;
        };
    }

    public String governmentIdIndex(GovernmentIdType type) {
        return switch (type) {
            case TIN -> tinIndex;
            case SSS -> sssIndex;
            case PHILHEALTH -> philhealthIndex;
            case PAGIBIG -> pagibigIndex;
        };
    }

    /** "Dela Cruz, Juan P. Jr." — the sort-friendly form used in lists and reports. */
    public String listName() {
        StringBuilder name = new StringBuilder(lastName).append(", ").append(firstName);
        if (middleName != null && !middleName.isBlank()) {
            name.append(' ').append(Character.toUpperCase(middleName.charAt(0))).append('.');
        }
        if (suffix != null && !suffix.isBlank()) {
            name.append(' ').append(suffix);
        }
        return name.toString();
    }

    public UUID getId() {
        return id;
    }

    public String getEmployeeNumber() {
        return employeeNumber;
    }

    public String getFirstName() {
        return firstName;
    }

    public String getMiddleName() {
        return middleName;
    }

    public String getLastName() {
        return lastName;
    }

    public String getSuffix() {
        return suffix;
    }

    public LocalDate getBirthDate() {
        return birthDate;
    }

    public EmploymentDetails getEmployment() {
        return employment;
    }

    /** Null until first saved; Spring Data uses this to tell new entities from existing ones. */
    public Long getVersion() {
        return version;
    }
}
