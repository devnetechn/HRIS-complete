package com.company.hris.leave.infrastructure;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.company.hris.leave.domain.LeaveType;

public interface LeaveTypeRepository extends JpaRepository<LeaveType, UUID> {

    List<LeaveType> findAllByOrderByCodeAsc();

    boolean existsByCode(String code);

    @Query("select count(r) > 0 from LeaveRequest r where r.leaveType.id = :id")
    boolean hasRequests(@Param("id") UUID id);

    @Query("select count(e) > 0 from LeaveLedgerEntry e where e.leaveType.id = :id")
    boolean hasLedgerEntries(@Param("id") UUID id);

    @Query("select distinct r.leaveType.id from LeaveRequest r")
    List<UUID> findIdsWithRequests();

    @Query("select distinct e.leaveType.id from LeaveLedgerEntry e")
    List<UUID> findIdsWithLedgerEntries();
}
