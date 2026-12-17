package com.company.hris.employee.domain;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "employee_contacts")
public class EmergencyContact {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false, updatable = false)
    private Employee employee;

    @Column(nullable = false)
    private String name;
    @Column(nullable = false)
    private String relationship;
    @Column(name = "phone_number", nullable = false)
    private String phoneNumber;
    @Column(name = "alternate_phone_number")
    private String alternatePhoneNumber;
    private String address;
    @Column(name = "is_primary", nullable = false)
    private boolean primary;

    @Version
    private Long version;

    protected EmergencyContact() {
    }

    public EmergencyContact(Employee employee) {
        this.employee = employee;
    }

    public void update(String name, String relationship, String phoneNumber, String alternatePhoneNumber,
                       String address, boolean primary) {
        this.name = name;
        this.relationship = relationship;
        this.phoneNumber = phoneNumber;
        this.alternatePhoneNumber = alternatePhoneNumber;
        this.address = address;
        this.primary = primary;
    }

    public void clearPrimary() {
        this.primary = false;
    }

    public UUID getId() {
        return id;
    }

    public Employee getEmployee() {
        return employee;
    }

    public String getName() {
        return name;
    }

    public String getRelationship() {
        return relationship;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public String getAlternatePhoneNumber() {
        return alternatePhoneNumber;
    }

    public String getAddress() {
        return address;
    }

    public boolean isPrimary() {
        return primary;
    }
}
