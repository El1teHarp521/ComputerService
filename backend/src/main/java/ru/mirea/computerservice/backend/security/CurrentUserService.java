package ru.mirea.computerservice.backend.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import ru.mirea.computerservice.backend.domain.UserAccount;
import ru.mirea.computerservice.backend.error.AuthenticationFailedException;
import ru.mirea.computerservice.backend.repository.UserAccountRepository;

/** Получает текущего пользователя в сервисном слое. */
@Component
public class CurrentUserService {
    private final UserAccountRepository users;

    public CurrentUserService(UserAccountRepository users) {
        this.users = users;
    }

    /**
     * Загружает актуальную сущность, а не доверяет устаревшим данным из access JWT.
     */
    public UserAccount requireEntity() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof UserPrincipal principal)) {
            throw new AuthenticationFailedException();
        }
        return users.findById(principal.id()).filter(UserAccount::isEnabled)
                .orElseThrow(AuthenticationFailedException::new);
    }

    public UserAccount requireLockedEntity() {
        UserPrincipal principal = requirePrincipal();
        return users.findForUpdateById(principal.id())
                .filter(user -> user.isEnabled() && user.getVersion() == principal.version())
                .orElseThrow(AuthenticationFailedException::new);
    }

    public UserPrincipal requirePrincipal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof UserPrincipal principal)) {
            throw new AuthenticationFailedException();
        }
        return principal;
    }
}
