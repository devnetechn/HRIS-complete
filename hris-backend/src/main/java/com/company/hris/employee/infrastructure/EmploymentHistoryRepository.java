package com.company.hris.employee.infrastructure;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.company.hris.employee.domain.EmploymentHistoryEntry;

public interface EmploymentHistoryRepository extends JpaRepository<EmploymentHistoryEntry, UUID> {

    @Query("""
            select h from EmploymentHistoryEntry h
            join fetch h.department join fetch h.position left join fetch h.supervisor
            where h.employee.id = :employeeId
            order by h.effectiveDate desc, h.recordedAt desc
            """)
    List<EmploymentHistoryEntry> findForEmployee(@Param("employeeId") UUID employeeId);

    @Query("select max(h.effectiveDate) from EmploymentHistoryEntry h where h.employee.id = :employeeId")
    LocalDate findLatestEffectiveDate(@Param("employeeId") UUID employeeId);

    /** Rows of [changeType, effectiveDate] for hire, rehire and separation events, oldest first. */
    @Query("""
            select h.changeType, h.effectiveDate from EmploymentHistoryEntry h
            where h.employee.id = :employeeId
              and h.changeType in (com.company.hris.contracts.employee.EmploymentChangeType.HIRED,
                                   com.company.hris.contracts.employee.EmploymentChangeType.REHIRE,
                                   com.company.hris.contracts.employee.EmploymentChangeType.SEPARATION)
            order by h.effectiveDate asc, h.recordedAt asc
            """)
    List<Object[]> findEmploymentEvents(@Param("employeeId") UUID employeeId);
}
