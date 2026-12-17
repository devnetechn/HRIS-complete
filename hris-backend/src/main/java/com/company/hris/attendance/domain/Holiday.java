package com.company.hris.attendance.domain;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.hibernate.annotations.UuidGenerator;

import com.company.hris.contracts.attendance.HolidayType;

@Entity
@Table(name = "holidays")
public class Holiday {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "holiday_date", nullable = false)
    private LocalDate date;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "holiday_type", nullable = false)
    private HolidayType type;

    @Version
    private Long version;

    protected Holiday() {
    }

    public Holiday(LocalDate date, String name, HolidayType type) {
        update(date, name, type);
    }

    public void update(LocalDate date, String name, HolidayType type) {
        this.date = date;
        this.name = name.trim();
        this.type = type;
    }

    public UUID getId() {
        return id;
    }

    public LocalDate getDate() {
        return date;
    }

    public String getName() {
        return name;
    }

    public HolidayType getType() {
        return type;
    }

    public Long getVersion() {
        return version;
    }
}
