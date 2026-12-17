package com.company.hris.security.infrastructure;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.company.hris.security.domain.Permission;

public interface PermissionRepository extends JpaRepository<Permission, UUID> {
}
