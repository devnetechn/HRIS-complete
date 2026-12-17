package com.company.hris.attendance.infrastructure;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.company.hris.attendance.domain.Shift;

public interface ShiftRepository extends JpaRepository<Shift, UUID> {

    List<Shift> findAllByOrderByCodeAsc();

    boolean existsByCode(String code);

    @Query("select count(s) > 0 from EmployeeSchedule s where s.shift.id = :shiftId")
    boolean isAssigned(@Param("shiftId") UUID shiftId);
}
