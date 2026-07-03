package com.empresa.user.application.user.command;

import com.empresa.user.domain.model.UserStatus;

public record UserSearchCriteria(
        String search,
        UserStatus status,
        String roleName,
        int page,
        int size,
        String sort,
        String direction
) {
}
