package com.company.hris.leave.infrastructure;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.company.hris.contracts.leave.LeaveStatus;
import com.company.hris.leave.domain.LeaveRequest;

public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, UUID> {

    @Query("select r from LeaveRequest r join fetch r.leaveType where r.id = :id")
    Optional<LeaveRequest> findWithType(@Param("id") UUID id);

    /** Status and employee are optional (null means any). A leave matches when it touches [from, to]. */
    @Query("""
            select r from LeaveRequest r join fetch r.leaveType
            where (:status is null or r.status = :status)
              and (:employeeId is null or r.employeeId = :employeeId)
              and r.endDate >= :from
              and r.startDate <= :to
            order by r.startDate desc, r.filedAt desc
            """)
    List<LeaveRequest> search(@Param("status") LeaveStatus status, @Param("employeeId") UUID employeeId,
                              @Param("from") LocalDate from, @Param("to") LocalDate to, Limit limit);

    @Query("""
            select count(r) > 0 from LeaveRequest r
            where r.employeeId = :employeeId
              and r.status in (com.company.hris.contracts.leave.LeaveStatus.PENDING,
                               com.company.hris.contracts.leave.LeaveStatus.APPROVED)
              and r.startDate <= :to and r.endDate >= :from
            """)
    boolean existsLiveOverlap(@Param("employeeId") UUID employeeId, @Param("from") LocalDate from,
                              @Param("to") LocalDate to);

    /** Days of pending leave of a balance-tracked type that falls in the year. */
    @Query("""
            select coalesce(sum(r.days), 0) from LeaveRequest r
            where r.employeeId = :employeeId and r.leaveType.id = :typeId
              and r.status = com.company.hris.contracts.leave.LeaveStatus.PENDING
              and r.startDate >= :yearStart and r.startDate <= :yearEnd
            """)
    BigDecimal pendingDays(@Param("employeeId") UUID employeeId, @Param("typeId") UUID typeId,
                           @Param("yearStart") LocalDate yearStart, @Param("yearEnd") LocalDate yearEnd);
}
