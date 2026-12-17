package com.company.hris.attendance.domain;

import java.time.LocalTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "shifts")
public class Shift {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @Column(name = "break_start")
    private LocalTime breakStart;

    @Column(name = "break_minutes", nullable = false)
    private int breakMinutes;

    @Column(name = "grace_minutes", nullable = false)
    private int graceMinutes;

    @Column(nullable = false)
    private boolean active = true;

    @Version
    private Long version;

    protected Shift() {
    }

    public Shift(String code, String name, ShiftTimes times) {
        this.code = code.trim().toUpperCase();
        rename(name, true);
        applyTimes(times);
    }

    public void rename(String name, boolean active) {
        this.name = name.trim();
        this.active = active;
    }

    public void applyTimes(ShiftTimes times) {
        this.startTime = times.start();
        this.endTime = times.end();
        this.breakStart = times.breakStart();
        this.breakMinutes = times.breakMinutes();
        this.graceMinutes = times.graceMinutes();
    }

    public void changeCode(String code) {
        this.code = code.trim().toUpperCase();
    }

    public ShiftTimes times() {
        return new ShiftTimes(startTime, endTime, breakStart, breakMinutes, graceMinutes);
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

    public boolean isActive() {
        return active;
    }

    /** Null until first saved; Spring Data uses this to tell new entities from existing ones. */
    public Long getVersion() {
        return version;
    }
}
