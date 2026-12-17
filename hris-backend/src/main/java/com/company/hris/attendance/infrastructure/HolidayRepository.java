package com.company.hris.attendance.infrastructure;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.company.hris.attendance.domain.Holiday;

public interface HolidayRepository extends JpaRepository<Holiday, UUID> {

    List<Holiday> findByDateBetweenOrderByDateAsc(LocalDate from, LocalDate to);

    Optional<Holiday> findByDate(LocalDate date);
}
