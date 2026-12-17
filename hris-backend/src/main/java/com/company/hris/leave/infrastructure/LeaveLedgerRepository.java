package com.company.hris.leave.infrastructure;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.company.hris.leave.domain.LeaveLedgerEntry;

public interface LeaveLedgerRepository extends JpaRepository<LeaveLedgerEntry, UUID> {

    @Query("""
            select e from LeaveLedgerEntry e join fetch e.leaveType
            where e.employeeId = :employeeId and e.year = :year
            order by e.recordedAt desc
            """)
    List<LeaveLedgerEntry> findForEmployee(@Param("employeeId") UUID employeeId, @Param("year") short year);

    @Query("""
            select coalesce(sum(e.days), 0) from LeaveLedgerEntry e
            where e.employeeId = :employeeId and e.leaveType.id = :typeId and e.year = :year
            """)
    BigDecimal balance(@Param("employeeId") UUID employeeId, @Param("typeId") UUID typeId,
                       @Param("year") short year);

    @Query("""
            select e.employeeId from LeaveLedgerEntry e
            where e.leaveType.id = :typeId and e.year = :year
              and e.entryType = com.company.hris.contracts.leave.LeaveEntryType.CREDIT
              and e.employeeId in :employeeIds
            """)
    List<UUID> findCredited(@Param("typeId") UUID typeId, @Param("year") short year,
                            @Param("employeeIds") Collection<UUID> employeeIds);
}
