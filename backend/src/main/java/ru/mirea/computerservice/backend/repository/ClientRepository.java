package ru.mirea.computerservice.backend.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import ru.mirea.computerservice.backend.domain.Client;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ClientRepository extends JpaRepository<Client, UUID> {
    List<Client> findAllByOrderByFullNameAscIdAsc();
    List<Client> findByActiveTrueOrderByFullNameAscIdAsc();

    Optional<Client> findByPhone(String phone);
    Optional<Client> findByEmail(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Client> findForUpdateById(UUID id);
}
