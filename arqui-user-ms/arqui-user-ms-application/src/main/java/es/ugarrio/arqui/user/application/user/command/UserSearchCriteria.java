package es.ugarrio.arqui.user.application.user.command;

import es.ugarrio.arqui.user.domain.model.UserStatus;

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
