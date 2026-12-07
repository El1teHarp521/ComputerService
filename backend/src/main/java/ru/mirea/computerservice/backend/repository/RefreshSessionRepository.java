package ru.mirea.computerservice.backend.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import ru.mirea.computerservice.backend.domain.RefreshSession;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Persistence gateway for rotating refresh sessions. */
public interface RefreshSessionRepository extends JpaRepository<RefreshSession, UUID> {
    @Query("select s.user.id from RefreshSession s where s.tokenHash = :tokenHash")
    Optional<UUID> findUserIdByTokenHash(String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<RefreshSession> findByTokenHash(String tokenHash);

    @Modifying
    @Query("update RefreshSession s set s.revokedAt = :now where s.user.id = :userId and s.revokedAt is null")
    int revokeAllForUser(UUID userId, Instant now);

    long deleteByExpiresAtBefore(Instant threshold);
}
