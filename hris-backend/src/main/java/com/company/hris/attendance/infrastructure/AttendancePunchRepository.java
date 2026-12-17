package com.company.hris.attendance.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.company.hris.attendance.domain.AttendancePunch;
import com.company.hris.contracts.attendance.PunchSource;
import com.company.hris.contracts.attendance.PunchType;

public interface AttendancePunchRepository extends JpaRepository<AttendancePunch, UUID> {

    @Query("""
            select p from AttendancePunch p
            where p.employeeId = :employeeId and p.punchTime >= :from and p.punchTime < :to
            order by p.punchTime asc
            """)
    List<AttendancePunch> findInRange(@Param("employeeId") UUID employeeId, @Param("from") Instant from,
                                      @Param("to") Instant to);

    boolean existsByEmployeeIdAndPunchTimeAndTypeAndSource(UUID employeeId, Instant punchTime, PunchType type,
                                                           PunchSource source);
}
