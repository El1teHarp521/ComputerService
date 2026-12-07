package ru.mirea.computerservice.backend.service;

import java.util.Set;
import ru.mirea.computerservice.backend.error.BadRequestException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import ru.mirea.computerservice.backend.domain.RefreshSession;
import ru.mirea.computerservice.backend.domain.UserAccount;
import ru.mirea.computerservice.backend.dto.AuthDtos.AuthResponse;
import ru.mirea.computerservice.backend.dto.AuthDtos.ChangePasswordRequest;
import ru.mirea.computerservice.backend.dto.AuthDtos.InitialPasswordChangeRequest;
import ru.mirea.computerservice.backend.dto.AuthDtos.CurrentUser;
import ru.mirea.computerservice.backend.dto.AuthDtos.LoginRequest;
import ru.mirea.computerservice.backend.error.AuthenticationFailedException;
import ru.mirea.computerservice.backend.repository.RefreshSessionRepository;
import ru.mirea.computerservice.backend.repository.UserAccountRepository;
import ru.mirea.computerservice.backend.security.CurrentUserService;
import ru.mirea.computerservice.backend.security.JwtService;
import ru.mirea.computerservice.backend.security.PasswordPolicy;
import ru.mirea.computerservice.backend.web.RequestMetadata;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Выполняет вход, ротацию refresh-токена, выход и смену пароля.
 */
@Service
public class AuthService {
    private final UserAccountRepository users;
    private final RefreshSessionRepository sessions;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final LoginAttemptService attempts;
    private final JwtService jwtService;
    private final CurrentUserService currentUser;
    private final RequestMetadata metadata;
    private final AuditService audit;

    private final TransactionTemplate transactions;

    public AuthService(UserAccountRepository users, RefreshSessionRepository sessions,
                       PasswordEncoder passwordEncoder, PasswordPolicy passwordPolicy,
                       LoginAttemptService attempts, JwtService jwtService,
                       CurrentUserService currentUser, TransactionTemplate transactions,
                       RequestMetadata metadata, AuditService audit) {
        this.users = users;
        this.sessions = sessions;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.attempts = attempts;
        this.jwtService = jwtService;
        this.currentUser = currentUser;
        this.transactions = transactions;
        this.metadata = metadata;
        this.audit = audit;

    }

    /** Проверяет пароль и создаёт новую серверную сессию. */
    public AuthResponse login(LoginRequest request) {
        String email = normalizeEmail(request.email());
        LoginAttemptService.Verified verified = attempts.verify(email, request.password());
        return transactions.execute(status -> loginVerified(verified, request));
    }

    private AuthResponse loginVerified(LoginAttemptService.Verified verified, LoginRequest request) {
        UserAccount user = users.findForUpdateById(verified.id()).orElseThrow(AuthenticationFailedException::new);
        if (!user.isEnabled() || user.getVersion() != verified.version()) throw new AuthenticationFailedException();
        AuthResponse response = issueSession(user);
        audit.recordActor("LOGIN_SUCCESS", "USER", user.getId(), "Успешный вход", Map.of("clientType", request.effectiveClientType().name()), user.getId(), user.getEmail());
        return response;
    }

    /**
     * Одноразово использует refresh-токен и немедленно заменяет его новым.
     */
    @Transactional(noRollbackFor = AuthenticationFailedException.class)
    public AuthResponse refresh(String rawToken) {
        if (rawToken == null || rawToken.isBlank() || rawToken.length() > 512) {
            throw new AuthenticationFailedException();
        }
        String digest = jwtService.hashRefresh(rawToken);
        UUID owner = sessions.findUserIdByTokenHash(digest).orElseThrow(AuthenticationFailedException::new);
        users.findForUpdateById(owner).orElseThrow(AuthenticationFailedException::new);
        RefreshSession old = sessions.findByTokenHash(digest).orElseThrow(AuthenticationFailedException::new);
        Instant now = Instant.now();
        if (old.getRevokedAt() != null) {
            // Повторное предъявление уже заменённого токена считается подозрительным; активные refresh-сессии отзываются.
            if (old.getReplacedBy() != null) {
                sessions.revokeAllForUser(old.getUser().getId(), now);
                audit.record("REFRESH_REUSE_DETECTED", "USER", old.getUser().getId(),
                        "Обнаружено повторное использование refresh-токена", Map.of());
            }
            throw new AuthenticationFailedException();
        }
        if (!old.getExpiresAt().isAfter(now) || !old.getUser().isEnabled()) {
            old.setRevokedAt(now);
            throw new AuthenticationFailedException();
        }

        var next = jwtService.issueRefresh();
        RefreshSession replacement = saveSession(old.getUser(), next);
        old.setRevokedAt(now);
        old.setLastUsedAt(now);
        old.setReplacedBy(replacement.getId());
        return response(old.getUser(), next);
    }

    /** Отзывает предъявленный refresh-токен; операция идемпотентна. */
    @Transactional
    public void logout(String rawToken) {
        if (rawToken == null || rawToken.isBlank() || rawToken.length() > 512) return;
        sessions.findByTokenHash(jwtService.hashRefresh(rawToken)).ifPresent(session -> {
            if (session.getRevokedAt() == null) session.setRevokedAt(Instant.now());
        });
    }

    /** Возвращает актуальные права текущего пользователя. */
    @Transactional(readOnly = true)
    public CurrentUser me() {
        return toCurrentUser(currentUser.requireEntity());
    }

    /**
     * Меняет постоянный пароль по явному подтверждению текущего пароля.
     *
     * <p>Пользователь сохраняется через {@code saveAndFlush} до отзыва refresh-сессий.
     * Такой порядок явно фиксирует изменение пароля перед инвалидированием сессий.</p>
     */
    @Transactional
    public void changePassword(ChangePasswordRequest request) {
        UserAccount user = currentUser.requireLockedEntity();
        if (request.currentPassword().getBytes(StandardCharsets.UTF_8).length > 72 || !passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new AuthenticationFailedException();
        }

        applyNewPassword(user, request.newPassword());

        // После смены пароля сбрасываются прежние признаки блокировки.
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        users.saveAndFlush(user);

        // После смены постоянного пароля все прежние refresh-сессии отзываются.
        sessions.revokeAllForUser(user.getId(), Instant.now());
        audit.record("PASSWORD_CHANGED", "USER", user.getId(), "Пользователь изменил пароль", Map.of());
    }

    /**
     * Заменяет одноразовый bootstrap-пароль сразу после успешного первого входа.
     *
     * <p>Повторно спрашивать текущий временный пароль здесь не нужно: пользователь уже
     * аутентифицирован им. Сессии отзываются, поэтому после первичной смены
     * пароля требуется повторный вход.</p>
     */
    @Transactional
    public void changeInitialPassword(InitialPasswordChangeRequest request) {
        UserAccount user = currentUser.requireLockedEntity();

        if (!user.isPasswordChangeRequired()) {
            throw new BadRequestException(
                    "Первичная смена пароля для этой учётной записи уже выполнена");
        }

        applyNewPassword(user, request.newPassword());
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);

        // Новый BCrypt-хеш и флаг сохраняются до возврата HTTP 204.
        users.saveAndFlush(user);

        sessions.revokeAllForUser(user.getId(), Instant.now());
        audit.record("INITIAL_PASSWORD_CHANGED", "USER", user.getId(),
                "Пользователь заменил временный пароль", Map.of());
    }

    /** Общая проверка и установка нового BCrypt-пароля. */
    private void applyNewPassword(UserAccount user, String newPassword) {
        passwordPolicy.validate(newPassword, user.getEmail());
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new BadRequestException(
                    "Новый пароль должен отличаться от текущего");
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setPasswordChangeRequired(false);
    }

    private AuthResponse issueSession(UserAccount user) {
        var refresh = jwtService.issueRefresh();
        saveSession(user, refresh);
        return response(user, refresh);
    }

    private RefreshSession saveSession(UserAccount user, JwtService.IssuedRefreshToken refresh) {
        return sessions.save(new RefreshSession(UUID.randomUUID(), user, refresh.hash(), refresh.expiresAt(),
                metadata.userAgent(), metadata.ipAddress()));
    }

    private AuthResponse response(UserAccount user, JwtService.IssuedRefreshToken refresh) {
        var access = jwtService.issue(user);
        return new AuthResponse(access.token(), access.expiresAt(), refresh.token(), refresh.expiresAt(), toCurrentUser(user));
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public static CurrentUser toCurrentUser(UserAccount user) {
        return new CurrentUser(user.getId(), user.getEmail(), user.getDisplayName(), Set.copyOf(user.getRoles()),
                user.isPasswordChangeRequired());
    }

}
