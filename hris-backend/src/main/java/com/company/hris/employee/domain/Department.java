package com.company.hris.employee.domain;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "departments")
public class Department {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false)
    private String code;

    @Column(nullable = false)
    private String name;

    private String description;

    @Column(nullable = false)
    private boolean active = true;

    @Version
    private Long version;

    protected Department() {
    }

    public Department(String code, String name, String description) {
        update(code, name, description, true);
    }

    public void update(String code, String name, String description, boolean active) {
        this.code = code.trim().toUpperCase();
        this.name = name.trim();
        this.description = description == null || description.isBlank() ? null : description.trim();
        this.active = active;
    }

    public UUID getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public boolean isActive() {
        return active;
    }

    /** Null until first saved; Spring Data uses this to tell new entities from existing ones. */
    public Long getVersion() {
        return version;
    }
}
