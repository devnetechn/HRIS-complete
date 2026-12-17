package com.company.hris.attendance.infrastructure;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.company.hris.attendance.domain.OvertimeApproval;

public interface OvertimeApprovalRepository extends JpaRepository<OvertimeApproval, UUID> {

    List<OvertimeApproval> findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAsc(UUID employeeId, LocalDate from,
                                                                                LocalDate to);

    Optional<OvertimeApproval> findByEmployeeIdAndWorkDate(UUID employeeId, LocalDate workDate);
}
