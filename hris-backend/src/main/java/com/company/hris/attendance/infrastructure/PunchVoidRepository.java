package com.company.hris.attendance.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.company.hris.attendance.domain.PunchVoid;

public interface PunchVoidRepository extends JpaRepository<PunchVoid, UUID> {

    List<PunchVoid> findByPunchIdIn(Collection<UUID> punchIds);
}
