package com.company.hris.security.infrastructure;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.company.hris.security.domain.UserAccount;

public interface UserAccountRepository extends JpaRepository<UserAccount, UUID> {

    Optional<UserAccount> findByUsername(String username);

    @Query("select r.code from UserAccount u join u.roles r where u.id = :userId")
    Set<String> findRoleCodes(@Param("userId") UUID userId);

    @Query("select distinct p.code from UserAccount u join u.roles r join r.permissions p where u.id = :userId")
    Set<String> findPermissionCodes(@Param("userId") UUID userId);
}
