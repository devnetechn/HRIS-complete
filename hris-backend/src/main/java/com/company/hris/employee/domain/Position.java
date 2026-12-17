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
@Table(name = "positions")
public class Position {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    /** Fixed once created: employment records reference the (position, department) pair. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "department_id", nullable = false, updatable = false)
    private Department department;

    @Column(nullable = false)
    private String title;

    private String description;

    @Column(nullable = false)
    private boolean active = true;

    @Version
    private Long version;

    protected Position() {
    }

    public Position(Department department, String title, String description) {
        this.department = department;
        update(title, description, true);
    }

    public void update(String title, String description, boolean active) {
        this.title = title.trim();
        this.description = description == null || description.isBlank() ? null : description.trim();
        this.active = active;
    }

    public UUID getId() {
        return id;
    }

    public Department getDepartment() {
        return department;
    }

    public String getTitle() {
        return title;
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
