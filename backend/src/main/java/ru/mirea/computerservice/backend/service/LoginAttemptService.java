package ru.mirea.computerservice.backend.service;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.mirea.computerservice.backend.error.AuthenticationFailedException;
import ru.mirea.computerservice.backend.repository.UserAccountRepository;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

@Service
public class LoginAttemptService {
    private final UserAccountRepository users;
    private final PasswordEncoder passwords;
    private final AuditService audit;
    private final String dummyHash;

    public LoginAttemptService(UserAccountRepository users, PasswordEncoder passwords, AuditService audit) {
        this.users = users;
        this.passwords = passwords;
        this.audit = audit;
        dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    public record Verified(UUID id, long version) {}

    @Transactional(propagation = Propagation.REQUIRES_NEW, noRollbackFor = AuthenticationFailedException.class)
    public Verified verify(String email, String password) {
        var user = users.findForUpdateByEmailIgnoreCase(email).orElse(null);
        Instant now = Instant.now();
        boolean locked = user != null && user.getLockedUntil() != null && user.getLockedUntil().isAfter(now);
        boolean matches = password.getBytes(StandardCharsets.UTF_8).length <= 72 &&
                passwords.matches(password, user == null ? dummyHash : user.getPasswordHash());
        if (user == null || !user.isEnabled() || locked || !matches) {
            if (user != null && user.isEnabled() && !matches) {
                int failures = user.getFailedLoginAttempts() + 1;
                user.setFailedLoginAttempts(failures);
                if (failures >= 5) user.setLockedUntil(now.plus(5L * Math.min(8, failures - 4), ChronoUnit.MINUTES));
            }
            UUID id = user == null ? null : user.getId();
            audit.recordActor("LOGIN_FAILED", "USER", id, "Вход отклонён", Map.of(), id, email);
            throw new AuthenticationFailedException();
        }
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        users.flush();
        return new Verified(user.getId(), user.getVersion());
    }
}
