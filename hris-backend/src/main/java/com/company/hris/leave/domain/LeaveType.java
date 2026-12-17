package com.company.hris.leave.domain;

import java.util.Locale;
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

import com.company.hris.contracts.leave.LeaveCountBasis;

@Entity
@Table(name = "leave_types")
public class LeaveType {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private boolean paid;

    @Column(name = "tracks_balance", nullable = false)
    private boolean tracksBalance;

    @Enumerated(EnumType.STRING)
    @Column(name = "count_basis", nullable = false)
    private LeaveCountBasis countBasis;

    @Column(name = "allow_half_day", nullable = false)
    private boolean allowHalfDay;

    @Column(nullable = false)
    private boolean active = true;

    @Version
    private Long version;

    protected LeaveType() {
    }

    public LeaveType(String code, String name, boolean paid, boolean tracksBalance, LeaveCountBasis countBasis,
                     boolean allowHalfDay, boolean active) {
        changeRules(code, paid, tracksBalance, countBasis);
        update(name, allowHalfDay, active);
    }

    /** Fields that past leaves and balances depend on; the service blocks changes once the type is used. */
    public void changeRules(String code, boolean paid, boolean tracksBalance, LeaveCountBasis countBasis) {
        this.code = normalizeCode(code);
        this.paid = paid;
        this.tracksBalance = tracksBalance;
        this.countBasis = countBasis;
    }

    public void update(String name, boolean allowHalfDay, boolean active) {
        this.name = name.trim();
        this.allowHalfDay = allowHalfDay;
        this.active = active;
    }

    public boolean sameRules(String code, boolean paid, boolean tracksBalance, LeaveCountBasis countBasis) {
        return this.code.equals(normalizeCode(code)) && this.paid == paid && this.tracksBalance == tracksBalance
                && this.countBasis == countBasis;
    }

    public static String normalizeCode(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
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

    public boolean isPaid() {
        return paid;
    }

    public boolean isTracksBalance() {
        return tracksBalance;
    }

    public LeaveCountBasis getCountBasis() {
        return countBasis;
    }

    public boolean isAllowHalfDay() {
        return allowHalfDay;
    }

    public boolean isActive() {
        return active;
    }

    public Long getVersion() {
        return version;
    }
}
