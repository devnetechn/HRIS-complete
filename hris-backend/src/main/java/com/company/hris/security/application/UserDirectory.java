package com.company.hris.security.application;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.security.infrastructure.UserAccountRepository;

/** Resolves user ids to usernames for "recorded by" columns in other modules. */
@Service
public class UserDirectory {

    private final UserAccountRepository users;

    public UserDirectory(UserAccountRepository users) {
        this.users = users;
    }

    @Transactional(readOnly = true)
    public Map<UUID, String> usernames(Collection<UUID> ids) {
        Map<UUID, String> result = new HashMap<>();
        Collection<UUID> wanted = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (!wanted.isEmpty()) {
            users.findAllById(wanted).forEach(user -> result.put(user.getId(), user.getUsername()));
        }
        return result;
    }
}
