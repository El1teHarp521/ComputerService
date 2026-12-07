package ru.mirea.computerservice.backend.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.mirea.computerservice.backend.domain.RequestNote;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RequestNoteRepository extends JpaRepository<RequestNote, UUID> {
    List<RequestNote> findByRequestIdOrderByPinnedDescCreatedAtDescIdAsc(UUID requestId);
    Optional<RequestNote> findByIdAndRequestId(UUID id, UUID requestId);
}
