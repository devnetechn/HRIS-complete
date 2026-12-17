package com.company.hris.attendance.infrastructure;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.company.hris.attendance.domain.EmployeeSchedule;

public interface EmployeeScheduleRepository extends JpaRepository<EmployeeSchedule, UUID> {

    @Query("""
            select s from EmployeeSchedule s join fetch s.shift
            where s.employeeId = :employeeId
            order by s.effectiveFrom desc
            """)
    List<EmployeeSchedule> findForEmployee(@Param("employeeId") UUID employeeId);

    @Query("""
            select s from EmployeeSchedule s join fetch s.shift
            where s.employeeId = :employeeId
              and s.effectiveFrom <= :to
              and (s.effectiveTo is null or s.effectiveTo >= :from)
            """)
    List<EmployeeSchedule> findOverlapping(@Param("employeeId") UUID employeeId, @Param("from") LocalDate from,
                                           @Param("to") LocalDate to);
}
